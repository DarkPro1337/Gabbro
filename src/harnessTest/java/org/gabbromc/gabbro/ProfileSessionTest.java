package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProfileSessionTest {
    @TempDir
    Path root;

    @BeforeEach
    void selectLookup() {
        LoadedChunkLookupFlag.resetForTests();
        System.clearProperty(LoadedChunkLookupFlag.PROPERTY);
        LoadedChunkLookupFlag.select();
        ObservabilityFlags.resetForTests();
        ObservabilityFlags.select();
    }

    @AfterEach
    void resetLookup() {
        LoadedChunkLookupFlag.resetForTests();
        System.clearProperty(LoadedChunkLookupFlag.PROPERTY);
        ObservabilityFlags.resetForTests();
    }

    @Test
    void oneCommandRecordsTheWindowAndLeavesTheServerReady() throws IOException {
        List<String> lines = new ArrayList<>();
        MutableClock clock = new MutableClock();
        ScriptedRecorder recorder = new ScriptedRecorder();
        Path gcLog = root.resolve("gc.log");
        Files.writeString(gcLog, """
                [1.000s][gc] GC(0) Pause Young (Normal) (G1 Evacuation Pause) 1M->1M(2M) 3.000ms
                [13.000s][gc] GC(1) Pause Young (Normal) (G1 Evacuation Pause) 1M->1M(2M) 4.000ms
                [20.000s][gc] GC(2) Pause Young (Normal) (G1 Evacuation Pause) 1M->1M(2M) 5.000ms
                """);
        ProfileSession session = ProfileSession.open(root, gcLog, workload -> recorder, clock, lines::add);
        BenchWindows windows = BenchWindows.interactive();

        assertTrue(session.submit(windows, "profile connected-idle 2 4").contains("workload=connected-idle"));
        assertTrue(session.submit(windows, "profile existing-chunks 2 4").contains("reason=profile-active"));
        assertTrue(session.blocksBenchCommands());
        session.pulse();
        assertTrue(joined(lines).contains("GABBRO_PROFILE_READY"));

        tick(session, windows, clock, 10_000_000_000L, 10_000L, false);
        session.pulse();
        int afterWarmup = lines.size();
        for (int i = 0; i < 30; i++) {
            session.afterTick(windows, clock.nanos, 0);
        }
        assertEquals(afterWarmup, lines.size());

        tick(session, windows, clock, 12_000_000_000L, 12_000L, true);
        clock.nanos += 2_000_000L;
        session.pulse();
        assertTrue(joined(lines).contains("GABBRO_PROFILE_MEASURING"));
        int whileMeasuring = lines.size();
        for (int i = 0; i < 30; i++) {
            session.afterTick(windows, clock.nanos, 0);
        }
        assertEquals(whileMeasuring, lines.size());

        tick(session, windows, clock, 14_000_000_000L, 14_000L, true);
        tick(session, windows, clock, 16_000_000_000L, 16_000L, false);
        clock.nanos += 3_000_000L;
        session.pulse();

        String log = joined(lines);
        assertTrue(log.contains("GABBRO_PROFILE_COMPLETED"));
        assertFalse(log.contains("GABBRO_PROFILE_INCOMPLETE"));
        assertFalse(log.contains("GABBRO_PROFILE_FAILED"));
        assertFalse(session.blocksBenchCommands());
        assertTrue(session.submit(windows, "profile status").contains("state=idle completed=1"));

        Path evidence = directory(lines);
        Map<String, String> workload = properties(evidence.resolve("workload.properties"));
        assertEquals("completed", workload.get("status"));
        assertEquals("connected-idle", workload.get("workload"));
        assertEquals("2", workload.get("startDiscrepancyMs"));
        assertEquals("3", workload.get("stopDiscrepancyMs"));
        assertEquals("4000", workload.get("windowWallMs"));
        System.setProperty(LoadedChunkLookupFlag.PROPERTY, "true");
        assertEquals("false", workload.get("loadedChunkLookup"));
        assertFalse(LoadedChunkLookupFlag.enabled());
        assertTrue(Files.size(evidence.resolve("recording.jfr")) > 0L);
        Map<String, String> metrics = properties(evidence.resolve("metrics.properties"));
        assertEquals("completed", metrics.get("status"));
        assertTrue(metrics.get("line").contains("count="));
        Map<String, String> gc = properties(evidence.resolve("gc.properties"));
        assertEquals("jvm-uptime", gc.get("clock"));
        assertEquals("12.000", gc.get("fromSeconds"));
        assertEquals("16.000", gc.get("toSeconds"));
        assertEquals("1", gc.get("pauses"));
        assertEquals("4.000", gc.get("pauseMs"));

        clock.nanos = 20_000_000_000L;
        assertTrue(session.submit(windows, "gabbro-bench profile connected-idle 0 1").startsWith("GABBRO_PROFILE_ACCEPTED"));
        session.pulse();
        assertTrue(directory(lines).getFileName().toString().equals("2"));
    }

    @Test
    void enabledFlagStaysInTheWorkloadAfterThePropertyChanges() throws IOException {
        LoadedChunkLookupFlag.resetForTests();
        System.setProperty(LoadedChunkLookupFlag.PROPERTY, "true");
        LoadedChunkLookupFlag.select();
        ObservabilityFlags.resetForTests();
        ObservabilityFlags.select();
        System.setProperty(LoadedChunkLookupFlag.PROPERTY, "false");
        List<String> lines = new ArrayList<>();
        MutableClock clock = new MutableClock();
        Path gcLog = root.resolve("gc-enabled.log");
        Files.writeString(gcLog, """
                [1.000s][gc] GC(0) Pause Young (Normal) (G1 Evacuation Pause) 1M->1M(2M) 3.000ms
                [13.000s][gc] GC(1) Pause Young (Normal) (G1 Evacuation Pause) 1M->1M(2M) 4.000ms
                [20.000s][gc] GC(2) Pause Young (Normal) (G1 Evacuation Pause) 1M->1M(2M) 5.000ms
                """);
        ProfileSession session = ProfileSession.open(root, gcLog, workload -> new ScriptedRecorder(), clock, lines::add);
        BenchWindows windows = BenchWindows.interactive();
        assertTrue(session.submit(windows, "profile connected-idle 2 4").contains("workload=connected-idle"));
        session.pulse();
        tick(session, windows, clock, 10_000_000_000L, 10_000L, false);
        session.pulse();
        tick(session, windows, clock, 12_000_000_000L, 12_000L, true);
        clock.nanos += 2_000_000L;
        session.pulse();
        tick(session, windows, clock, 14_000_000_000L, 14_000L, true);
        tick(session, windows, clock, 16_000_000_000L, 16_000L, false);
        clock.nanos += 3_000_000L;
        session.pulse();
        Map<String, String> workload = properties(directory(lines).resolve("workload.properties"));
        assertEquals("true", workload.get("loadedChunkLookup"));
        assertTrue(LoadedChunkLookupFlag.enabled());
    }

    @Test
    void malformedOverlapAndUnsafeNamesAreRejected() {
        AtomicInteger opened = new AtomicInteger();
        ProfileSession session = ProfileSession.open(
                root,
                root.resolve("missing-gc.log"),
                workload -> {
                    opened.incrementAndGet();
                    return new ScriptedRecorder();
                },
                new MutableClock(),
                line -> { });
        BenchWindows windows = BenchWindows.interactive();
        assertTrue(session.submit(windows, "profile").contains("reason=usage"));
        assertTrue(session.submit(windows, "profile connected-idle").contains("reason=usage"));
        assertTrue(session.submit(windows, "profile ../secret 1 2").contains("reason=workload"));
        assertTrue(session.submit(windows, "profile foo/bar 1 2").contains("reason=workload"));
        assertTrue(session.submit(windows, "profile con 1 2").contains("reason=workload"));
        assertTrue(session.submit(windows, "profile connected-idle 1").contains("reason=usage"));
        assertTrue(session.submit(windows, "profile connected-idle -1 2").contains("reason=malformed"));
        assertTrue(session.submit(windows, "profile status 1 2").contains("reason=workload"));
        assertEquals(0, opened.get());
        assertFalse(windows.busy());

        ProfileSession disabled = ProfileSession.disabled(line -> { });
        assertTrue(disabled.submit(windows, "profile connected-idle 1 2").contains("reason=profiling-disabled"));
        BenchWindows automatic = BenchWindows.automatic(0, 1);
        assertTrue(session.submit(automatic, "profile connected-idle 1 2").contains("reason=automatic-window"));
        assertEquals(0, opened.get());
    }

    @Test
    void prepareFailureDoesNotComplete() {
        List<String> lines = new ArrayList<>();
        ProfileSession session = ProfileSession.open(root, root.resolve("gc.log"), workload -> {
            throw new IOException("disk");
        }, new MutableClock(), lines::add);
        BenchWindows windows = BenchWindows.interactive();
        session.submit(windows, "profile connected-idle 1 2");
        session.pulse();
        String log = joined(lines);
        assertTrue(log.contains("GABBRO_PROFILE_FAILED"));
        assertFalse(log.contains("GABBRO_PROFILE_COMPLETED"));
        assertFalse(session.blocksBenchCommands());
        assertFalse(windows.busy());
    }

    @Test
    void shutdownBeforeCloseIsIncomplete() throws IOException {
        List<String> lines = new ArrayList<>();
        MutableClock clock = new MutableClock();
        ProfileSession session = ProfileSession.open(root, root.resolve("gc.log"), workload -> new ScriptedRecorder(), clock, lines::add);
        BenchWindows windows = BenchWindows.interactive();
        session.submit(windows, "profile connected-idle 0 4");
        session.pulse();
        clock.nanos = 5_000_000_000L;
        clock.uptime = 5_000L;
        tick(session, windows, clock, clock.nanos, clock.uptime, true);
        clock.nanos += 2_000_000L;
        session.pulse();
        assertTrue(joined(lines).contains("GABBRO_PROFILE_MEASURING"));
        session.shutdown();
        session.pulse();
        String log = joined(lines);
        assertTrue(log.contains("GABBRO_PROFILE_INCOMPLETE"));
        assertFalse(log.contains("GABBRO_PROFILE_COMPLETED"));
        Map<String, String> workload = properties(directory(lines).resolve("workload.properties"));
        assertEquals("incomplete", workload.get("status"));
    }

    @Test
    void completedStatusIsPublishedOnlyAfterAllEvidence() throws IOException {
        List<String> lines = new ArrayList<>();
        MutableClock clock = new MutableClock();
        ProfileSession session = ProfileSession.open(root, root.resolve("gc.log"), workload -> new ScriptedRecorder(), clock, lines::add);
        BenchWindows windows = BenchWindows.interactive();
        session.submit(windows, "profile connected-idle 2 4");
        session.pulse();
        Path evidence = directory(lines);
        Files.createDirectory(evidence.resolve("gc.properties"));

        tick(session, windows, clock, 10_000_000_000L, 10_000L, false);
        session.pulse();
        tick(session, windows, clock, 12_000_000_000L, 12_000L, true);
        clock.nanos += 2_000_000L;
        session.pulse();
        tick(session, windows, clock, 14_000_000_000L, 14_000L, true);
        tick(session, windows, clock, 16_000_000_000L, 16_000L, false);
        clock.nanos += 3_000_000L;
        session.pulse();

        String log = joined(lines);
        assertTrue(log.contains("GABBRO_PROFILE_FAILED"));
        assertFalse(log.contains("GABBRO_PROFILE_COMPLETED"));
        assertTrue(Files.size(evidence.resolve("recording.jfr")) > 0L);
        Path workload = evidence.resolve("workload.properties");
        if (Files.isRegularFile(workload)) {
            assertFalse("completed".equals(properties(workload).get("status")));
        }
        Path metrics = evidence.resolve("metrics.properties");
        if (Files.isRegularFile(metrics)) {
            assertFalse("completed".equals(properties(metrics).get("status")));
        }
        assertFalse(Files.isRegularFile(evidence.resolve("gc.properties")));
    }

    @Test
    void recordingStartFailureIsNotCompleted() {
        List<String> lines = new ArrayList<>();
        MutableClock clock = new MutableClock();
        ProfileSession session = ProfileSession.open(root, root.resolve("gc.log"), workload -> new ScriptedRecorder() {
            @Override
            public void start() {
                throw new IllegalStateException("jfr");
            }
        }, clock, lines::add);
        BenchWindows windows = BenchWindows.interactive();
        session.submit(windows, "profile connected-idle 0 4");
        session.pulse();
        clock.nanos = 8_000_000_000L;
        tick(session, windows, clock, clock.nanos, 8_000L, false);
        session.pulse();
        session.pulse();
        String log = joined(lines);
        assertTrue(log.contains("GABBRO_PROFILE_FAILED"));
        assertFalse(log.contains("GABBRO_PROFILE_COMPLETED"));
    }

    private static void tick(
            ProfileSession session,
            BenchWindows windows,
            MutableClock clock,
            long nanos,
            long uptime,
            boolean end) {
        clock.nanos = nanos;
        clock.uptime = uptime;
        session.beforeTick(windows);
        int messages = windows.onBegin(nanos);
        session.afterTick(windows, nanos, messages);
        if (end) {
            windows.onEnd(nanos + 1_000_000L);
        }
    }

    private static Path directory(List<String> lines) {
        for (int index = lines.size() - 1; index >= 0; index--) {
            String line = lines.get(index);
            int marker = line.indexOf(" directory=");
            if (marker >= 0) {
                String path = line.substring(marker + " directory=".length()).trim();
                int space = path.indexOf(' ');
                if (space >= 0) {
                    path = path.substring(0, space);
                }
                return Path.of(path);
            }
        }
        throw new AssertionError(lines.toString());
    }

    private static Map<String, String> properties(Path file) throws IOException {
        Map<String, String> values = new java.util.LinkedHashMap<>();
        for (String line : Files.readString(file).split("\\R")) {
            int split = line.indexOf('=');
            if (split > 0) {
                values.put(line.substring(0, split), line.substring(split + 1));
            }
        }
        return values;
    }

    private static String joined(List<String> lines) {
        return String.join("\n", lines);
    }

    private static final class MutableClock implements ProfileClock {
        private long nanos = 1_000_000_000L;
        private long uptime = 1_000L;

        @Override
        public long nanoTime() {
            return nanos;
        }

        @Override
        public long uptimeMillis() {
            return uptime;
        }
    }

    private static class ScriptedRecorder implements FlightRecorder {
        private Path destination;

        @Override
        public void prepare(Path destination) {
            this.destination = destination;
        }

        @Override
        public void start() {
        }

        @Override
        public void stop() throws IOException {
            Files.write(destination, new byte[] {'F', 'L', 'R', 0, 1});
        }

        @Override
        public void close() {
        }
    }
}
