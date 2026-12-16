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
                case PLAIN -> List.of(plainSpan(process, logFile, startedAt, readyAt, warmupSeconds, measureSeconds));
                case SETTLE -> List.of(settleSpan(process, logFile, startedAt, readyAt, measureSeconds));
                case GABBRO -> List.of(gabbroSpan(process, logFile, startedAt, readyAt, warmupSeconds, measureSeconds));
                case INTERACTIVE -> interactiveSpans(process, stdin, logFile, windows, startedAt);
                case PROFILE_PROBE -> profileProbe(process, stdin, logFile);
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

    static Observation runProfileProbe(Path workDir, List<String> command) throws InterruptedException {
        return run(workDir, command, Kind.PROFILE_PROBE, 0, 0, List.of());
    }

    /**
     * Starts one server, writes console lines after {@code Done (}, waits for every marker, then sends {@code stop}.
     * Process ownership, the ready timeout, and the stop timeout are the same as the other launches in this class.
     */
    static Observation runConsole(Path workDir, List<String> command, List<String> lines, List<String> markers)
            throws InterruptedException {
        if (lines == null || markers == null) {
            throw new IllegalArgumentException("console lines are required");
        }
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
            for (String line : lines) {
                writeLine(stdin, line);
            }
            if (!markers.isEmpty()) {
                awaitMarker(
                        process,
                        logFile,
                        readyAt,
                        TimeUnit.SECONDS.toNanos(30),
                        text -> {
                            for (String marker : markers) {
                                if (!text.contains(marker)) {
                                    return false;
                                }
                            }
                            return true;
                        },
                        "Server exited before the console command finished",
                        "Console command did not finish");
            }
            long stopSent = System.nanoTime();
            writeLine(stdin, "stop");
            if (!process.waitFor(120, TimeUnit.SECONDS)) {
                throw failed(logFile, "Server did not exit within 120s after stop");
            }
            long shutdownMs = millis(System.nanoTime() - stopSent);
            String logText = BenchmarkFiles.read(logFile);
            return new Observation(
                    process.exitValue(), millis(readyAt - startedAt), shutdownMs, List.of(), logText, logFile);
        } catch (IOException exception) {
            throw failed(logFile, "Server process could not be controlled: " + exception.getMessage());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw failed(logFile, "Server run was interrupted");
        } finally {
            closeQuietly(stdin);
            destroy(process);
            if (active == process) {
                active = null;
            }
        }
    }

    static Observation runManual(Path workDir, List<String> command) throws InterruptedException {
        Path logFile = workDir.resolve("logs/latest.log");
        resetLogs(logFile, workDir.resolve("logs/stdout.log"), workDir.resolve("logs/stderr.log"));
        Process process = null;
        long startedAt = System.nanoTime();
        try {
            process = new ProcessBuilder(command)
                    .directory(workDir.toFile())
                    .inheritIO()
                    .start();
            active = process;
            System.out.println("GABBRO_PROFILE pid=" + process.pid() + " address=127.0.0.1 directory=" + workDir);
            System.out.flush();
            int exit = process.waitFor();
            long shutdownMs = millis(System.nanoTime() - startedAt);
            String logText = BenchmarkFiles.read(logFile);
            return new Observation(exit, 0, shutdownMs, List.of(), logText, logFile);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw failed(logFile, "Benchmark run was interrupted");
        } catch (IOException exception) {
            throw failed(logFile, "Server process could not be controlled: " + exception.getMessage());
        } finally {
            destroy(process);
            if (active == process) {
                active = null;
            }
        }
    }

    private static Span plainSpan(
            Process process,
            Path logFile,
            long startedAt,
            long readyAt,
            long warmupSeconds,
            long measureSeconds) throws InterruptedException {
        long warmupMillis = TimeUnit.SECONDS.toMillis(warmupSeconds);
        long totalMillis = TimeUnit.SECONDS.toMillis(Math.addExact(warmupSeconds, measureSeconds));
        hold(process, logFile, readyAt, warmupMillis, "Server exited before the idle hold finished");
        long warmupMs = millis(System.nanoTime() - readyAt);
        hold(process, logFile, readyAt, totalMillis, "Server exited before the idle hold finished");
        long measurementMs = Math.max(0L, millis(System.nanoTime() - readyAt) - warmupMs);
        long openOffsetMs = millis(readyAt - startedAt) + warmupMs;
        return new Span(1, warmupMs, measurementMs, openOffsetMs, openOffsetMs + measurementMs);
    }

    private static Span settleSpan(Process process, Path logFile, long startedAt, long readyAt, long settleSeconds)
            throws InterruptedException {
        long settleMillis = TimeUnit.SECONDS.toMillis(settleSeconds);
        hold(process, logFile, readyAt, settleMillis, "Server exited before the fixture settle finished");
        long measurementMs = millis(System.nanoTime() - readyAt);
        long openOffsetMs = millis(readyAt - startedAt);
        return new Span(1, 0, measurementMs, openOffsetMs, openOffsetMs + measurementMs);
    }

    private static Span gabbroSpan(
            Process process,
            Path logFile,
            long startedAt,
            long readyAt,
            long warmupSeconds,
            long measureSeconds) throws InterruptedException {
        long deadlineNanos = TimeUnit.SECONDS.toNanos(Math.addExact(Math.addExact(warmupSeconds, measureSeconds), 60L));
        String readyLog = BenchmarkFiles.read(logFile);
        long measurementStart;
        long warmupMs;
        long openAt;
        if (BenchEvents.count(readyLog, BenchEvents.OPEN) >= 1) {
            warmupMs = 0L;
            measurementStart = readyAt;
            openAt = readyAt;
        } else {
            awaitMarker(
                    process,
                    logFile,
                    readyAt,
                    deadlineNanos,
                    text -> BenchEvents.count(text, BenchEvents.OPEN) >= 1,
                    "Server exited before the benchmark window opened",
                    "Benchmark window did not open");
            openAt = System.nanoTime();
            warmupMs = millis(openAt - readyAt);
            measurementStart = openAt;
        }
        awaitMarker(
                process,
                logFile,
                readyAt,
                deadlineNanos,
                text -> BenchEvents.count(text, BenchEvents.BENCH) >= 1,
                "Server exited before the benchmark window closed",
                "Benchmark window did not close");
        long closeAt = System.nanoTime();
        long measurementMs = millis(closeAt - measurementStart);
        return new Span(1, warmupMs, measurementMs, millis(openAt - startedAt), millis(closeAt - startedAt));
    }

    private static List<Span> profileProbe(
            Process process,
            BufferedWriter stdin,
            Path logFile) throws InterruptedException, IOException {
        long commandAt = System.nanoTime();
        writeLine(stdin, "profile diagnostic 1 5");
        long limit = TimeUnit.SECONDS.toNanos(90);
        awaitMarker(
                process,
                logFile,
                commandAt,
                limit,
                text -> {
                    if (text.contains("GABBRO_PROFILE_FAILED") || text.contains("GABBRO_PROFILE_INCOMPLETE")) {
                        throw failed(logFile, "Profile probe did not complete");
                    }
                    return text.contains("GABBRO_PROFILE_COMPLETED ");
                },
                "Server exited before the profile probe finished",
                "Profile probe did not finish");
        return List.of();
    }

    private static List<Span> interactiveSpans(
            Process process,
            BufferedWriter stdin,
            Path logFile,
            List<long[]> windows,
            long startedAt) throws InterruptedException, IOException {
        List<Span> spans = new ArrayList<>();
        for (int index = 0; index < windows.size(); index++) {
            long warmupSeconds = windows.get(index)[0];
            long measureSeconds = windows.get(index)[1];
            String before = BenchmarkFiles.read(logFile);
            int opens = BenchEvents.count(before, BenchEvents.OPEN);
            int closed = BenchEvents.count(before, BenchEvents.BENCH);
            int rejected = BenchEvents.count(before, BenchEvents.REJECTED);
            long commandAt = System.nanoTime();
            writeLine(stdin, "gabbro-bench window " + warmupSeconds + " " + measureSeconds);
            long limit = TimeUnit.SECONDS.toNanos(Math.addExact(Math.addExact(warmupSeconds, measureSeconds), 60L));
            awaitMarker(
                    process,
                    logFile,
                    commandAt,
                    limit,
                    text -> {
                        if (BenchEvents.count(text, BenchEvents.REJECTED) > rejected) {
                            throw failed(logFile, "Benchmark command was rejected");
                        }
                        return BenchEvents.count(text, BenchEvents.OPEN) > opens;
                    },
                    "Server exited before the benchmark window opened",
                    "Benchmark window did not open");
            long openAt = System.nanoTime();
            awaitMarker(
                    process,
                    logFile,
                    commandAt,
                    limit,
                    text -> BenchEvents.count(text, BenchEvents.BENCH) > closed,
                    "Server exited before the benchmark window closed",
                    "Benchmark window did not close");
            long closeAt = System.nanoTime();
            spans.add(new Span(
                    index + 1,
                    millis(openAt - commandAt),
                    millis(closeAt - openAt),
                    millis(openAt - startedAt),
                    millis(closeAt - startedAt)));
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

    static void bind(Process process) {
        active = process;
    }

    static void stopActive() {
        Process process = active;
        destroy(process);
        if (process != null && !process.isAlive()) {
            active = null;
        }
    }

    static boolean serverRunning() {
        Process process = active;
        return process != null && process.isAlive();
    }

    private static void destroy(Process process) {
        if (process == null || !process.isAlive()) {
            return;
        }
        process.destroy();
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                if (!process.waitFor(5, TimeUnit.SECONDS) && process.isAlive()) {
                    throw new IllegalStateException("Server process is still running");
                }
            }
        } catch (InterruptedException exception) {
            process.destroyForcibly();
            try {
                if (!process.waitFor(5, TimeUnit.SECONDS) && process.isAlive()) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Server process is still running");
                }
            } catch (InterruptedException again) {
                Thread.currentThread().interrupt();
                if (process.isAlive()) {
                    throw new IllegalStateException("Server process is still running");
                }
            }
            Thread.currentThread().interrupt();
        }
    }

    private enum Kind {
        PLAIN,
        GABBRO,
        INTERACTIVE,
        SETTLE,
        PROFILE_PROBE
    }

    static final class Span {
        final int index;
        final long warmupMs;
        final long measurementMs;
        final long openOffsetMs;
        final long closeOffsetMs;

        Span(int index, long warmupMs, long measurementMs, long openOffsetMs, long closeOffsetMs) {
            this.index = index;
            this.warmupMs = warmupMs;
            this.measurementMs = measurementMs;
            this.openOffsetMs = openOffsetMs;
            this.closeOffsetMs = closeOffsetMs;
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
