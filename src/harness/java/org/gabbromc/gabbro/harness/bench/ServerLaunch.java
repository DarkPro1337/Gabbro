package org.gabbromc.gabbro.harness.bench;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/**
 * Starts one server process, waits for the requested windows, then sends {@code stop}.
 * Calls are sequential. This type does not start a second process while one is running.
 */
final class ServerLaunch {
    private static volatile Process active;

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> destroy(active), "gabbro-benchmark-stop"));
    }

    private ServerLaunch() {
    }

    static Observation runPlain(Path workDir, List<String> command, long warmupSeconds, long measureSeconds)
            throws InterruptedException {
        return run(workDir, command, Kind.PLAIN, warmupSeconds, measureSeconds, List.of());
    }

    static Observation runGabbro(Path workDir, List<String> command, long warmupSeconds, long measureSeconds)
            throws InterruptedException {
        return run(workDir, command, Kind.GABBRO, warmupSeconds, measureSeconds, List.of());
    }

    static Observation runInteractive(Path workDir, List<String> command, List<long[]> windows)
            throws InterruptedException {
        return run(workDir, command, Kind.INTERACTIVE, 0, 0, windows);
    }

    static Observation runSettle(Path workDir, List<String> command, long settleSeconds) throws InterruptedException {
        return run(workDir, command, Kind.SETTLE, 0, settleSeconds, List.of());
    }

    private static Observation run(
            Path workDir,
            List<String> command,
            Kind kind,
            long warmupSeconds,
            long measureSeconds,
            List<long[]> windows) throws InterruptedException {
        Path logFile = workDir.resolve("logs/latest.log");
        Path stdout = workDir.resolve("logs/stdout.log");
        Path stderr = workDir.resolve("logs/stderr.log");
        resetLogs(logFile, stdout, stderr);
        Process process = null;
        BufferedWriter stdin = null;
        long startedAt = System.nanoTime();
        try {
            process = new ProcessBuilder(command)
                    .directory(workDir.toFile())
                    .redirectOutput(stdout.toFile())
                    .redirectError(stderr.toFile())
                    .start();
            active = process;
            stdin = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
            long readyAt = awaitReady(process, logFile, startedAt);
            long startupMs = millis(readyAt - startedAt);
            List<Span> spans = switch (kind) {
                case PLAIN -> List.of(plainSpan(process, logFile, readyAt, warmupSeconds, measureSeconds));
                case SETTLE -> List.of(settleSpan(process, logFile, readyAt, measureSeconds));
                case GABBRO -> List.of(gabbroSpan(process, logFile, readyAt, warmupSeconds, measureSeconds));
                case INTERACTIVE -> interactiveSpans(process, stdin, logFile, windows);
            };
            long stopSent = System.nanoTime();
            writeLine(stdin, "stop");
            if (!process.waitFor(120, TimeUnit.SECONDS)) {
                throw failed(logFile, "Server did not exit within 120s after stop");
            }
            long shutdownMs = millis(System.nanoTime() - stopSent);
            String logText = BenchmarkFiles.read(logFile);
            return new Observation(process.exitValue(), startupMs, shutdownMs, spans, logText, logFile);
        } catch (IOException exception) {
            throw failed(logFile, "Server process could not be controlled: " + exception.getMessage());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw failed(logFile, "Benchmark run was interrupted");
        } finally {
            closeQuietly(stdin);
            destroy(process);
            if (active == process) {
                active = null;
            }
        }
    }

    private static Span plainSpan(Process process, Path logFile, long readyAt, long warmupSeconds, long measureSeconds)
            throws InterruptedException {
        long warmupMillis = TimeUnit.SECONDS.toMillis(warmupSeconds);
        long totalMillis = TimeUnit.SECONDS.toMillis(Math.addExact(warmupSeconds, measureSeconds));
        hold(process, logFile, readyAt, warmupMillis, "Server exited before the idle hold finished");
        long warmupMs = millis(System.nanoTime() - readyAt);
        hold(process, logFile, readyAt, totalMillis, "Server exited before the idle hold finished");
        long measurementMs = Math.max(0L, millis(System.nanoTime() - readyAt) - warmupMs);
        return new Span(1, warmupMs, measurementMs);
    }

    private static Span settleSpan(Process process, Path logFile, long readyAt, long settleSeconds)
            throws InterruptedException {
        long settleMillis = TimeUnit.SECONDS.toMillis(settleSeconds);
        hold(process, logFile, readyAt, settleMillis, "Server exited before the fixture settle finished");
        return new Span(1, 0, millis(System.nanoTime() - readyAt));
    }

    private static Span gabbroSpan(
            Process process,
            Path logFile,
            long readyAt,
            long warmupSeconds,
            long measureSeconds) throws InterruptedException {
        long deadlineNanos = TimeUnit.SECONDS.toNanos(Math.addExact(Math.addExact(warmupSeconds, measureSeconds), 60L));
        String readyLog = BenchmarkFiles.read(logFile);
        long measurementStart;
        long warmupMs;
        if (BenchmarkFiles.count(readyLog, "GABBRO_BENCH_OPEN") >= 1) {
            warmupMs = 0L;
            measurementStart = readyAt;
        } else {
            awaitMarker(
                    process,
                    logFile,
                    readyAt,
                    deadlineNanos,
                    text -> BenchmarkFiles.count(text, "GABBRO_BENCH_OPEN") >= 1,
                    "Server exited before the benchmark window opened",
                    "Benchmark window did not open");
            long openAt = System.nanoTime();
            warmupMs = millis(openAt - readyAt);
            measurementStart = openAt;
        }
        awaitMarker(
                process,
                logFile,
                readyAt,
                deadlineNanos,
                text -> BenchmarkFiles.count(text, "GABBRO_BENCH ") >= 1,
                "Server exited before the benchmark window closed",
                "Benchmark window did not close");
        long measurementMs = millis(System.nanoTime() - measurementStart);
        return new Span(1, warmupMs, measurementMs);
    }

    private static List<Span> interactiveSpans(
            Process process,
            BufferedWriter stdin,
            Path logFile,
            List<long[]> windows) throws InterruptedException, IOException {
        List<Span> spans = new ArrayList<>();
        for (int index = 0; index < windows.size(); index++) {
            long warmupSeconds = windows.get(index)[0];
            long measureSeconds = windows.get(index)[1];
            String before = BenchmarkFiles.read(logFile);
            int opens = BenchmarkFiles.count(before, "GABBRO_BENCH_OPEN");
            int closed = BenchmarkFiles.count(before, "GABBRO_BENCH ");
            int rejected = BenchmarkFiles.count(before, "GABBRO_BENCH_REJECTED");
            long commandAt = System.nanoTime();
            writeLine(stdin, "gabbro-bench window " + warmupSeconds + " " + measureSeconds);
            long limit = TimeUnit.SECONDS.toNanos(Math.addExact(Math.addExact(warmupSeconds, measureSeconds), 60L));
            awaitMarker(
                    process,
                    logFile,
                    commandAt,
                    limit,
                    text -> {
                        if (BenchmarkFiles.count(text, "GABBRO_BENCH_REJECTED") > rejected) {
                            throw failed(logFile, "Benchmark command was rejected");
                        }
                        return BenchmarkFiles.count(text, "GABBRO_BENCH_OPEN") > opens;
                    },
                    "Server exited before the benchmark window opened",
                    "Benchmark window did not open");
            long openAt = System.nanoTime();
            awaitMarker(
                    process,
                    logFile,
                    commandAt,
                    limit,
                    text -> BenchmarkFiles.count(text, "GABBRO_BENCH ") > closed,
                    "Server exited before the benchmark window closed",
                    "Benchmark window did not close");
            spans.add(new Span(index + 1, millis(openAt - commandAt), millis(System.nanoTime() - openAt)));
        }
        return spans;
    }

    private static long awaitReady(Process process, Path logFile, long startedAt) throws InterruptedException {
        long limit = TimeUnit.SECONDS.toNanos(180);
        while (elapsed(startedAt) < limit) {
            if (!process.isAlive()) {
                throw failed(logFile, "Server exited before it was ready");
            }
            String log = BenchmarkFiles.read(logFile);
            if (log.contains("FAILED TO BIND TO PORT")) {
                throw failed(logFile, "Server failed to bind its port");
            }
            if (log.contains("Done (")) {
                return System.nanoTime();
            }
            Thread.sleep(400);
        }
        throw failed(logFile, "Server did not report ready within 180s");
    }

    private static void hold(Process process, Path logFile, long readyAt, long targetMillis, String death)
            throws InterruptedException {
        while (millis(System.nanoTime() - readyAt) < targetMillis) {
            if (!process.isAlive()) {
                throw failed(logFile, death);
            }
            String log = BenchmarkFiles.read(logFile);
            if (log.contains("FAILED TO BIND TO PORT")) {
                throw failed(logFile, "Server failed to bind its port");
            }
            long remaining = targetMillis - millis(System.nanoTime() - readyAt);
            if (remaining <= 0) {
                return;
            }
            Thread.sleep(Math.min(400L, remaining));
        }
    }

    private static void awaitMarker(
            Process process,
            Path logFile,
            long start,
            long limitNanos,
            Predicate<String> done,
            String death,
            String timeout) throws InterruptedException {
        while (elapsed(start) < limitNanos) {
            if (!process.isAlive()) {
                throw failed(logFile, death);
            }
            String log = BenchmarkFiles.read(logFile);
            if (log.contains("FAILED TO BIND TO PORT")) {
                throw failed(logFile, "Server failed to bind its port");
            }
            if (done.test(log)) {
                return;
            }
            Thread.sleep(400);
        }
        throw failed(logFile, timeout);
    }

    private static void writeLine(BufferedWriter writer, String line) throws IOException {
        writer.write(line);
        writer.newLine();
        writer.flush();
    }

    private static void resetLogs(Path logFile, Path stdout, Path stderr) {
        try {
            Files.createDirectories(logFile.getParent());
            Files.deleteIfExists(logFile);
            Files.deleteIfExists(stdout);
            Files.deleteIfExists(stderr);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not reset logs under " + logFile.getParent());
        }
    }

    private static long elapsed(long start) {
        return System.nanoTime() - start;
    }

    private static long millis(long nanos) {
        return TimeUnit.NANOSECONDS.toMillis(nanos);
    }

    private static IllegalStateException failed(Path logFile, String message) {
        return new IllegalStateException(message + ". See " + logFile);
    }

    private static void closeQuietly(BufferedWriter writer) {
        if (writer == null) {
            return;
        }
        try {
            writer.close();
        } catch (IOException exception) {
            // The process is about to be destroyed.
        }
    }

    private static void destroy(Process process) {
        if (process == null || !process.isAlive()) {
            return;
        }
        process.destroy();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }

    private enum Kind {
        PLAIN,
        GABBRO,
        INTERACTIVE,
        SETTLE
    }

    static final class Span {
        final int index;
        final long warmupMs;
        final long measurementMs;

        Span(int index, long warmupMs, long measurementMs) {
            this.index = index;
            this.warmupMs = warmupMs;
            this.measurementMs = measurementMs;
        }
    }

    static final class Observation {
        final int exitCode;
        final long startupMs;
        final long shutdownMs;
        final List<Span> spans;
        final String logText;
        final Path logFile;

        Observation(int exitCode, long startupMs, long shutdownMs, List<Span> spans, String logText, Path logFile) {
            this.exitCode = exitCode;
            this.startupMs = startupMs;
            this.shutdownMs = shutdownMs;
            this.spans = spans;
            this.logText = logText;
            this.logFile = logFile;
        }
    }
}
