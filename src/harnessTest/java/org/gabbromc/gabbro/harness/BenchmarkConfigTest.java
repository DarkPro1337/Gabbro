package org.gabbromc.gabbro.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BenchmarkConfigTest {
    @Test
    void missingPropertiesUseTheDefaults() {
        String resolved = BenchmarkConfig.resolve("0", "no", "0", "no", "0", "no", "", "no", "", "no");
        assertTrue(resolved.contains("warmupSeconds=60\n"));
        assertTrue(resolved.contains("measureSeconds=120\n"));
        assertTrue(resolved.contains("runs=3\n"));
        assertTrue(resolved.contains("scenario=warm\n"));
        assertTrue(resolved.contains("jfr=false\n"));
    }

    @Test
    void explicitMalformedPropertiesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve("abc", "yes", "15", "yes", "1", "yes", "warm", "yes", "false", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve("", "yes", "15", "yes", "1", "yes", "warm", "yes", "false", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve("-5", "yes", "15", "yes", "1", "yes", "warm", "yes", "false", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve("60", "yes", "999999999999", "yes", "1", "yes", "warm", "yes", "false", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve("60", "yes", "15", "yes", "0", "yes", "warm", "yes", "false", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve("60", "yes", "15", "yes", "101", "yes", "warm", "yes", "false", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve("60", "yes", "15", "yes", "9999999999", "yes", "warm", "yes", "false", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve("60", "yes", "15", "yes", "1", "yes", "yes", "yes", "false", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve("60", "yes", "15", "yes", "1", "yes", "warm", "yes", "maybe", "yes"));
        assertEquals(100, BenchmarkConfig.parseRunCount("100"));
    }
}
