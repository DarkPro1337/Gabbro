package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProcessLifecycleTest {
    @Test
    void aHungChildTimesOutWhileItsOutputIsStillOpen(@TempDir Path directory) {
        long started = System.nanoTime();
        String result = BenchmarkFiles.command(directory, 1, javaBinary(), "-cp", classpath(), ProcessProbe.class.getName(), "hang");
        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
        assertNull(result);
        assertTrue(elapsedMs < 12_000, "timeout waited " + elapsedMs + "ms");
    }

    @Test
    void aShortChildReturnsItsOutput(@TempDir Path directory) {
        String result = BenchmarkFiles.command(directory, 15, javaBinary(), "-cp", classpath(), ProcessProbe.class.getName(), "ok");
        assertEquals("probe-ok", result);
    }

    @Test
    void stoppingTheChildFinishesBeforeTheLockCanBeTakenAgain(@TempDir Path directory) throws Exception {
        Process child = new ProcessBuilder(javaBinary(), "-cp", classpath(), ProcessProbe.class.getName(), "hang")
                .start();
        ServerLaunch.bind(child);
        Path lock = directory.resolve("benchmark.lock");
        BenchmarkLock held = BenchmarkLock.acquire(lock);
        assertTrue(ServerLaunch.serverRunning());
        ServerLaunch.stopActive();
        assertFalse(child.isAlive());
        assertFalse(ServerLaunch.serverRunning());
        held.close();
        try (BenchmarkLock again = BenchmarkLock.acquire(lock)) {
            assertTrue(again != null);
        }
    }

    private static String javaBinary() {
        String name = System.getProperty("os.name", "").toLowerCase().contains("win") ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", name).toString();
    }

    private static String classpath() {
        return System.getProperty("java.class.path");
    }
}
