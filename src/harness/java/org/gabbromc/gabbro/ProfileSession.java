package org.gabbromc.gabbro;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import org.gabbromc.gabbro.harness.GcLogSummary;

/**
 * One console-driven profile at a time. The server thread only publishes window boundaries.
 * Recording setup, JFR start and stop, and evidence writes run on {@code gabbro-profile}.
 */
public final class ProfileSession {
    public static final String DIRECTORY_PROPERTY = "gabbro.profile.directory";
    private static final long PROGRESS_NANOS = TimeUnit.SECONDS.toNanos(5);

    private final boolean enabled;
    private final Path root;
    private final Path gcLog;
    private final FlightRecorders recorders;
    private final ProfileClock clock;
    private final Consumer<String> log;
    private final Thread worker;
    private volatile boolean running = true;
    private volatile Run active;
    private int completed;

    private ProfileSession(
            boolean enabled,
            Path root,
            Path gcLog,
            FlightRecorders recorders,
            ProfileClock clock,
            Consumer<String> log,
            boolean startWorker) {
        this.enabled = enabled;
        this.root = root;
        this.gcLog = gcLog;
        this.recorders = recorders;
        this.clock = clock;
        this.log = log;
        if (startWorker) {
            worker = new Thread(this::loop, "gabbro-profile");
            worker.setDaemon(false);
            worker.start();
        } else {
            worker = null;
        }
    }

    public static ProfileSession fromSystemProperty(Consumer<String> log) {
        String raw = System.getProperty(DIRECTORY_PROPERTY);
        if (raw == null || raw.isBlank()) {
            return disabled(log);
        }
        Path path = Path.of(raw);
        if (!path.isAbsolute()) {
            log.accept("GABBRO_PROFILE_REJECTED reason=directory");
            return disabled(log);
        }
        return new ProfileSession(true, path, Path.of("gc.log"), new JdkFlightRecorders(), new SystemProfileClock(), log, true);
    }

    public static ProfileSession disabled(Consumer<String> log) {
        return new ProfileSession(false, null, null, null, null, log, false);
    }

    static ProfileSession open(
            Path root,
            Path gcLog,
            FlightRecorders recorders,
            ProfileClock clock,
            Consumer<String> log) {
        return new ProfileSession(true, root, gcLog, recorders, clock, log, false);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean blocksBenchCommands() {
        return active != null;
    }

    public String submit(BenchWindows windows, String normalized) {
        if (!enabled) {
            return rejected("profiling-disabled");
        }
        String body = ProfileCommands.body(normalized);
        if (body.isEmpty()) {
            return rejected("usage detail=" + ProfileCommands.USAGE);
        }
        if (body.equals("status")) {
            return status(windows);
        }
        if (windows.automatic()) {
            return rejected("automatic-window");
        }
        if (active != null || windows.busy()) {
            return rejected("profile-active");
        }
        String[] tokens = body.split("\\s+");
        if (tokens.length != 3) {
            return rejected("usage detail=" + ProfileCommands.USAGE);
        }
        if (!ProfileNames.isSafe(tokens[0])) {
            return rejected("workload");
        }
        long warmupSeconds;
        long measureSeconds;
        try {
            warmupSeconds = DurationLimits.parseSeconds(tokens[1], "warmupSeconds", 0, DurationLimits.MAX_SECONDS);
            measureSeconds = DurationLimits.parseSeconds(tokens[2], "measureSeconds", 1, DurationLimits.MAX_SECONDS);
            DurationLimits.requireNanosSum(warmupSeconds, measureSeconds);
        } catch (IllegalArgumentException exception) {
            return rejected("malformed");
        }
        Run run = new Run(tokens[0], warmupSeconds, measureSeconds);
        active = run;
        wake();
        return "GABBRO_PROFILE_ACCEPTED workload=" + tokens[0]
                + " warmupSeconds=" + warmupSeconds
                + " measureSeconds=" + measureSeconds;
    }

    /**
     * Arms a prepared window. Called on the server thread before {@code doTick} samples the window.
     */
    public void beforeTick(BenchWindows windows) {
        Run run = active;
        if (run == null || run.phase != Phase.READY) {
            return;
        }
        String armed = windows.arm(run.warmupSeconds, run.measureSeconds);
        if (armed.startsWith("GABBRO_BENCH_REJECTED")) {
            run.failure = "arm";
            run.phase = Phase.FAILED;
            wake();
            return;
        }
        run.phase = Phase.ARMED;
        wake();
    }

    /**
     * Publishes open and close timestamps. A quiet tick only reads two fields.
     */
    public void afterTick(BenchWindows windows, long now, int messages) {
        Run run = active;
        if (run == null) {
            return;
        }
        if (run.origin < 0 && run.phase == Phase.ARMED) {
            run.origin = now;
            wake();
        }
        if (messages == 0) {
            return;
        }
        if (windows.openMessage() != null && run.openedAt < 0) {
            run.openedAt = now;
            run.uptimeOpen = clock.uptimeMillis();
        }
        if (windows.benchMessage() != null && run.closedAt < 0) {
            run.benchLine = windows.benchMessage();
            run.closedAt = now;
            run.uptimeClose = clock.uptimeMillis();
            run.stopRequested = true;
            wake();
        }
    }

    /** One worker step. Tests call this directly. The profile thread calls it from {@link #loop()}. */
    void pulse() {
        Run run = active;
        if (run == null) {
            return;
        }
        try {
            run.turn();
        } catch (Exception exception) {
            run.failure = token(exception.getMessage());
            run.phase = Phase.FAILED;
            finishQuietly(run);
        }
    }

    public void shutdown() {
        running = false;
        Run run = active;
        if (run != null) {
            run.abandoned = true;
        }
        wake();
        Thread thread = worker;
        if (thread != null && Thread.currentThread() != thread) {
            try {
                thread.join(TimeUnit.SECONDS.toMillis(30));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void loop() {
        while (running) {
            Run run = active;
            if (run == null) {
                LockSupport.park();
                continue;
            }
            long wait;
            try {
                wait = run.turn();
            } catch (Exception exception) {
                run.failure = token(exception.getMessage());
                run.phase = Phase.FAILED;
                finishQuietly(run);
                wait = -1L;
            }
            if (!running && active == null) {
                return;
            }
            if (wait < 0L) {
                LockSupport.park();
            } else if (wait > 0L) {
                LockSupport.parkNanos(wait);
            }
        }
        Run leftover = active;
        if (leftover != null) {
            leftover.abandoned = true;
            finishQuietly(leftover);
        }
    }

    private void wake() {
        Thread thread = worker;
        if (thread != null) {
            LockSupport.unpark(thread);
        }
    }

    private String status(BenchWindows windows) {
        Run run = active;
        if (run == null) {
            String window = windows.busy() ? " state=window-active" : "";
            return "GABBRO_PROFILE_STATUS state=idle completed=" + completed + window;
        }
        String phase = switch (run.phase) {
            case PREPARE -> "preparing";
            case READY -> "ready";
            case ARMED -> "warmup";
            case MEASURING -> "measuring";
            case FAILED -> "failed";
            default -> "finalizing";
        };
        String remaining = "";
        if (run.origin >= 0 && (run.phase == Phase.ARMED || run.phase == Phase.MEASURING)) {
            long deadline = run.phase == Phase.MEASURING
                    ? run.openedAt + DurationLimits.secondsToNanos(run.measureSeconds)
                    : run.origin + DurationLimits.secondsToNanos(run.warmupSeconds);
            long seconds = Math.max(0L, TimeUnit.NANOSECONDS.toSeconds(deadline - clock.nanoTime()));
            remaining = " remainingSeconds=" + seconds;
        }
        return "GABBRO_PROFILE_STATUS state=" + phase
                + " workload=" + run.workload
                + " completed=" + completed
                + remaining;
    }

    private void finishQuietly(Run run) {
        try {
            run.finish();
        } catch (IOException exception) {
            log.accept("GABBRO_PROFILE_FAILED workload=" + run.workload + " reason=evidence");
        } finally {
            if (active == run) {
                active = null;
            }
        }
    }

    private static String rejected(String reason) {
        return "GABBRO_PROFILE_REJECTED reason=" + reason;
    }

    private static String token(String value) {
        if (value == null || value.isBlank()) {
            return "unknown";
        }
        String cleaned = value.replaceAll("[\\s=]", "_");
        return cleaned.length() > 120 ? cleaned.substring(0, 120) : cleaned;
    }

    private enum Phase {
        PREPARE,
        READY,
        ARMED,
        MEASURING,
        FAILED,
        DONE
    }

    private final class Run {
        private final String workload;
        private final long warmupSeconds;
        private final long measureSeconds;
        private volatile Phase phase = Phase.PREPARE;
        private volatile long origin = -1L;
        private volatile long openedAt = -1L;
        private volatile long closedAt = -1L;
        private volatile long uptimeOpen = -1L;
        private volatile long uptimeClose = -1L;
        private volatile String benchLine;
        private volatile boolean stopRequested;
        private volatile boolean abandoned;
        private volatile String failure;
        private Path directory;
        private FlightRecorder recorder;
        private long recordingStarted = -1L;
        private long recordingStopped = -1L;
        private long nextProgressAt;

        private Run(String workload, long warmupSeconds, long measureSeconds) {
            this.workload = workload;
            this.warmupSeconds = warmupSeconds;
            this.measureSeconds = measureSeconds;
        }

        private long turn() throws IOException {
            if (abandoned && !stopRequested) {
                phase = Phase.FAILED;
                failure = failure == null ? "shutdown" : failure;
                finish();
                return -1L;
            }
            if (phase == Phase.FAILED) {
                finish();
                return -1L;
            }
            if (phase == Phase.PREPARE) {
                prepare();
                return 0L;
            }
            if (phase == Phase.READY) {
                return -1L;
            }
            if (phase == Phase.ARMED) {
                if (origin < 0L) {
                    return -1L;
                }
                long now = clock.nanoTime();
                long due = origin + DurationLimits.secondsToNanos(warmupSeconds);
                progress(now, "warmup", due);
                if (now < due) {
                    return Math.min(due - now, PROGRESS_NANOS);
                }
                startRecording();
                return 0L;
            }
            if (phase == Phase.MEASURING) {
                if (stopRequested || failure != null) {
                    finish();
                    return -1L;
                }
                long now = clock.nanoTime();
                long due = openedAt < 0L
                        ? origin + DurationLimits.secondsToNanos(warmupSeconds + measureSeconds)
                        : openedAt + DurationLimits.secondsToNanos(measureSeconds);
                progress(now, "measure", due);
                return PROGRESS_NANOS;
            }
            return -1L;
        }

        private void prepare() throws IOException {
            directory = allocate(root, workload);
            try {
                recorder = recorders.open(workload);
                recorder.prepare(directory.resolve("recording.jfr"));
            } catch (IOException | RuntimeException exception) {
                failure = "prepare";
                phase = Phase.FAILED;
                finish();
                return;
            }
            phase = Phase.READY;
            log.accept("GABBRO_PROFILE_READY workload=" + workload + " directory=" + directory);
        }

        private void startRecording() {
            try {
                recorder.start();
                recordingStarted = clock.nanoTime();
                phase = Phase.MEASURING;
                nextProgressAt = 0L;
                log.accept("GABBRO_PROFILE_MEASURING workload=" + workload + " measureSeconds=" + measureSeconds);
            } catch (RuntimeException exception) {
                failure = "start";
                phase = Phase.FAILED;
            }
        }

        private void progress(long now, String name, long deadline) {
            if (nextProgressAt != 0L && now < nextProgressAt) {
                return;
            }
            long remaining = Math.max(0L, TimeUnit.NANOSECONDS.toSeconds(deadline - now));
            log.accept("GABBRO_PROFILE_PROGRESS workload=" + workload
                    + " phase=" + name
                    + " remainingSeconds=" + remaining);
            nextProgressAt = now + PROGRESS_NANOS;
        }

        private void finish() throws IOException {
            if (phase == Phase.DONE) {
                return;
            }
            phase = Phase.DONE;
            boolean started = recordingStarted >= 0L;
            try {
                if (recorder != null && started) {
                    try {
                        recorder.stop();
                        recordingStopped = clock.nanoTime();
                    } catch (IOException | RuntimeException exception) {
                        if (failure == null) {
                            failure = "stop";
                        }
                    }
                }
            } finally {
                if (recorder != null) {
                    recorder.close();
                }
            }
            String status = decide(started);
            if (directory != null) {
                writeEvidence(status);
            }
            if ("completed".equals(status)) {
                completed++;
                log.accept("GABBRO_PROFILE_COMPLETED workload=" + workload
                        + " directory=" + directory
                        + " windowMs=" + windowMs()
                        + " recordingMs=" + recordingMs()
                        + " startDiscrepancyMs=" + startGapMs()
                        + " stopDiscrepancyMs=" + stopGapMs());
            } else if (abandoned && !stopRequested) {
                log.accept("GABBRO_PROFILE_INCOMPLETE workload=" + workload
                        + (directory == null ? "" : " directory=" + directory));
            } else {
                log.accept("GABBRO_PROFILE_FAILED workload=" + workload
                        + " reason=" + (failure == null ? "incomplete" : failure)
                        + (directory == null ? "" : " directory=" + directory));
            }
            if (active == this) {
                active = null;
            }
        }

        private String decide(boolean started) {
            if (abandoned && !stopRequested) {
                return "incomplete";
            }
            Path recording = directory == null ? null : directory.resolve("recording.jfr");
            boolean fileReady = recording != null && Files.isRegularFile(recording);
            long size = 0L;
            if (fileReady) {
                try {
                    size = Files.size(recording);
                } catch (IOException exception) {
                    fileReady = false;
                }
            }
            boolean covered = started
                    && recordingStopped >= 0L
                    && openedAt >= 0L
                    && closedAt >= openedAt
                    && recordingStarted <= closedAt
                    && recordingStopped >= openedAt
                    && benchLine != null
                    && failure == null
                    && fileReady
                    && size > 0L;
            if (covered) {
                return "completed";
            }
            if (abandoned) {
                return "incomplete";
            }
            if (failure == null) {
                failure = "incomplete";
            }
            return "failed";
        }

        private void writeEvidence(String status) throws IOException {
            Map<String, String> workloadFile = new LinkedHashMap<>();
            workloadFile.put("workload", workload);
            workloadFile.put("warmupSeconds", Long.toString(warmupSeconds));
            workloadFile.put("measureSeconds", Long.toString(measureSeconds));
            workloadFile.put("status", status);
            workloadFile.put("directory", directory.toString());
            workloadFile.put("windowOpenedNanos", Long.toString(openedAt));
            workloadFile.put("windowClosedNanos", Long.toString(closedAt));
            workloadFile.put("recordingStartedNanos", Long.toString(recordingStarted));
            workloadFile.put("recordingStoppedNanos", Long.toString(recordingStopped));
            workloadFile.put("windowWallMs", Long.toString(windowMs()));
            workloadFile.put("recordingWallMs", Long.toString(recordingMs()));
            workloadFile.put("startDiscrepancyMs", Long.toString(startGapMs()));
            workloadFile.put("stopDiscrepancyMs", Long.toString(stopGapMs()));
            workloadFile.put("loadedChunkLookup", Boolean.toString(LoadedChunkLookupFlag.enabled()));
            ObservabilityFlags.Snapshot observability = ObservabilityFlags.current();
            workloadFile.put("observabilityLoop", Boolean.toString(observability.loop()));
            workloadFile.put("observabilityPhases", Boolean.toString(observability.phases()));
            workloadFile.put("observabilityPeriodic", Boolean.toString(observability.periodic()));
            workloadFile.put("observabilityReportSeconds", Long.toString(observability.reportSeconds()));
            if (failure != null && !"completed".equals(status)) {
                workloadFile.put("reason", failure);
            }

            Map<String, String> metrics = new LinkedHashMap<>();
            metrics.put("status", status);
            metrics.put("line", benchLine == null ? "" : benchLine);

            Map<String, String> gc = new LinkedHashMap<>();
            gc.put("clock", "jvm-uptime");
            gc.put("fromSeconds", uptimeSeconds(uptimeOpen));
            gc.put("toSeconds", uptimeSeconds(uptimeClose));
            gc.put("note", "RuntimeMXBean uptime at the tick-window boundaries. This matches the GC log clock and is not the JFR interval.");
            fillGc(gc);

            Path workloadPath = directory.resolve("workload.properties");
            Path metricsPath = directory.resolve("metrics.properties");
            Path gcPath = directory.resolve("gc.properties");
            if (!"completed".equals(status)) {
                writeMap(workloadPath, workloadFile);
                writeMap(metricsPath, metrics);
                writeMap(gcPath, gc);
                return;
            }
            publishCompleted(workloadPath, workloadFile, metricsPath, metrics, gcPath, gc);
        }

        /**
         * {@code status=completed} is the last file moved into place. A failure removes any
         * file from this attempt that already says completed.
         */
        private void publishCompleted(
                Path workloadPath,
                Map<String, String> workloadFile,
                Path metricsPath,
                Map<String, String> metrics,
                Path gcPath,
                Map<String, String> gc) throws IOException {
            Path staging = Files.createTempDirectory(directory, ".evidence-");
            try {
                Path metricsTemp = staging.resolve("metrics.properties");
                Path gcTemp = staging.resolve("gc.properties");
                Path workloadTemp = staging.resolve("workload.properties");
                writeMap(metricsTemp, metrics);
                writeMap(gcTemp, gc);
                writeMap(workloadTemp, workloadFile);
                if (Files.size(metricsTemp) == 0L || Files.size(gcTemp) == 0L || Files.size(workloadTemp) == 0L) {
                    throw new IOException("evidence file is empty");
                }
                movePublished(metricsTemp, metricsPath);
                movePublished(gcTemp, gcPath);
                movePublished(workloadTemp, workloadPath);
            } catch (IOException exception) {
                deleteRegular(metricsPath);
                deleteRegular(gcPath);
                deleteRegular(workloadPath);
                throw exception;
            } finally {
                deleteTree(staging);
            }
        }

        private void fillGc(Map<String, String> gc) {
            if (uptimeOpen < 0L || uptimeClose < uptimeOpen) {
                gc.put("availability", "unavailable");
                gc.put("pauses", "unavailable");
                gc.put("pauseMs", "unavailable");
                gc.put("maxPauseMs", "unavailable");
                return;
            }
            if (!Files.isRegularFile(gcLog)) {
                gc.put("availability", "missing");
                gc.put("pauses", "unavailable");
                gc.put("pauseMs", "unavailable");
                gc.put("maxPauseMs", "unavailable");
                return;
            }
            String text;
            try {
                text = Files.readString(gcLog);
            } catch (IOException exception) {
                gc.put("availability", "unreadable");
                gc.put("pauses", "unavailable");
                gc.put("pauseMs", "unavailable");
                gc.put("maxPauseMs", "unavailable");
                return;
            }
            String from = uptimeSeconds(uptimeOpen);
            String to = uptimeSeconds(uptimeClose);
            String report = GcLogSummary.report("present", text, from, to);
            String[] parts = report.split(" ");
            gc.put("availability", "present");
            gc.put("pauses", parts.length == 3 ? parts[0] : "unavailable");
            gc.put("pauseMs", parts.length == 3 ? parts[1] : "unavailable");
            gc.put("maxPauseMs", parts.length == 3 ? parts[2] : "unavailable");
        }

        private long windowMs() {
            if (openedAt < 0L || closedAt < openedAt) {
                return -1L;
            }
            return TimeUnit.NANOSECONDS.toMillis(closedAt - openedAt);
        }

        private long recordingMs() {
            if (recordingStarted < 0L || recordingStopped < recordingStarted) {
                return -1L;
            }
            return TimeUnit.NANOSECONDS.toMillis(recordingStopped - recordingStarted);
        }

        private long startGapMs() {
            if (openedAt < 0L || recordingStarted < 0L) {
                return -1L;
            }
            return TimeUnit.NANOSECONDS.toMillis(recordingStarted - openedAt);
        }

        private long stopGapMs() {
            if (closedAt < 0L || recordingStopped < 0L) {
                return -1L;
            }
            return TimeUnit.NANOSECONDS.toMillis(recordingStopped - closedAt);
        }
    }

    private static Path allocate(Path root, String workload) throws IOException {
        Path base = root.resolve(workload).normalize();
        if (!base.startsWith(root.normalize())) {
            throw new IOException("workload directory escapes the profile root");
        }
        Files.createDirectories(base);
        int next = 1;
        try (DirectoryStream<Path> children = Files.newDirectoryStream(base)) {
            for (Path child : children) {
                String name = child.getFileName().toString();
                if (name.matches("[0-9]{1,9}")) {
                    int parsed = Integer.parseInt(name);
                    if (parsed >= next) {
                        next = parsed + 1;
                    }
                }
            }
        }
        Path directory = base.resolve(Integer.toString(next)).normalize();
        if (!directory.startsWith(root.normalize()) || Files.exists(directory)) {
            throw new IOException("workload directory is not unique");
        }
        Files.createDirectory(directory);
        return directory;
    }

    private static String uptimeSeconds(long uptimeMillis) {
        if (uptimeMillis < 0L) {
            return "unavailable";
        }
        return Long.toString(uptimeMillis / 1000L) + "."
                + String.format(Locale.ROOT, "%03d", uptimeMillis % 1000L);
    }

    private static void movePublished(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteRegular(Path file) {
        try {
            if (Files.isRegularFile(file)) {
                Files.deleteIfExists(file);
            }
        } catch (IOException exception) {
            // The original write failure is the one the caller reports.
        }
    }

    private static void deleteTree(Path root) {
        if (!Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException exception) {
                    // Staging cleanup must not replace the evidence error.
                }
            }
        } catch (IOException exception) {
            // Staging cleanup must not replace the evidence error.
        }
    }

    private static void writeMap(Path file, Map<String, String> values) throws IOException {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String value = entry.getValue() == null ? "" : entry.getValue().replace('\r', ' ').replace('\n', ' ');
            text.append(entry.getKey()).append('=').append(value).append('\n');
        }
        Files.writeString(file, text.toString());
    }
}
