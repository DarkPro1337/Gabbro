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
        assertTrue(resolved.contains("configs=original,babric,gabbro\n"));
        assertTrue(resolved.contains("mode=formal\n"));
        assertTrue(resolved.contains("windows=none\n"));
    }

    @Test
    void explicitConfigSelectionPreservesOrder() {
        String resolved = BenchmarkConfig.resolve(
                "5", "yes", "15", "yes", "1", "yes", "warm", "yes", "false", "yes", "gabbro", "yes", "", "no");
        assertTrue(resolved.contains("configs=gabbro\n"));
        assertTrue(resolved.contains("mode=formal\n"));
        String reversed = BenchmarkConfig.resolve(
                "5", "yes", "15", "yes", "1", "yes", "cold", "yes", "false", "yes", "babric,original", "yes", "", "no");
        assertTrue(reversed.contains("configs=babric,original\n"));
    }

    @Test
    void interactiveWindowsStayOnOneGabbroJvm() {
        String resolved = BenchmarkConfig.resolve(
                "0", "no", "0", "no", "1", "yes", "warm", "yes", "false", "yes", "gabbro", "yes", "5:15, 0:15", "yes");
        assertTrue(resolved.contains("mode=interactive\n"));
        assertTrue(resolved.contains("windows=5:15,0:15\n"));
        assertTrue(resolved.contains("runs=1\n"));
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
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve(
                "5", "yes", "15", "yes", "1", "yes", "warm", "yes", "false", "yes", "gabbro,gabbro", "yes", "", "no"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve(
                "5", "yes", "15", "yes", "1", "yes", "warm", "yes", "false", "yes", "all", "yes", "", "no"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve(
                "5", "yes", "15", "yes", "1", "yes", "warm", "yes", "false", "yes", "", "yes", "", "no"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve(
                "0", "no", "0", "no", "3", "no", "warm", "no", "false", "no", "", "no", "5:15", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve(
                "0", "no", "0", "no", "3", "yes", "warm", "yes", "false", "yes", "gabbro", "yes", "5:15", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve(
                "5", "yes", "15", "yes", "1", "yes", "warm", "yes", "false", "yes", "gabbro", "yes", "5:15", "yes"));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkConfig.resolve(
                "0", "no", "0", "no", "1", "yes", "both", "yes", "false", "yes", "gabbro", "yes", "5:15", "yes"));
        assertEquals(100, BenchmarkConfig.parseRunCount("100"));
    }
}
