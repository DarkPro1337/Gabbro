package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BenchmarkLockTest {
    @Test
    void aSecondInvocationStopsInsteadOfWaiting(@TempDir Path directory) {
        Path lock = directory.resolve("benchmark.lock");
        try (BenchmarkLock first = BenchmarkLock.acquire(lock)) {
            IllegalStateException busy = assertThrows(IllegalStateException.class, () -> BenchmarkLock.acquire(lock));
            assertTrue(busy.getMessage().contains("stops instead of waiting"));
            assertTrue(busy.getMessage().contains("sequential"));
            assertTrue(first != null);
        }
        try (BenchmarkLock second = BenchmarkLock.acquire(lock)) {
            assertTrue(second != null);
        }
    }
}
