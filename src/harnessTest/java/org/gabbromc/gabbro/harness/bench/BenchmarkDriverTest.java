package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BenchmarkDriverTest {
    @Test
    void argumentsMustBeTheKnownPairs() {
        assertThrows(IllegalArgumentException.class, () -> BenchmarkDriver.parseArguments(new String[] {"--project-dir"}));
        assertThrows(IllegalArgumentException.class, () -> BenchmarkDriver.parseArguments(sample("--extra", "1")));
        Map<String, String> parsed = BenchmarkDriver.parseArguments(sample());
        assertEquals("gabbro", parsed.get("--configs-raw"));
        assertEquals("yes", parsed.get("--configs-supplied"));
        assertEquals("no", parsed.get("--windows-supplied"));
        Map<String, String> enabled = BenchmarkDriver.parseArguments(sample(
                "--loaded-chunk-lookup-raw", "true",
                "--loaded-chunk-lookup-supplied", "yes"));
        assertEquals("true", enabled.get("--loaded-chunk-lookup-raw"));
    }

    @Test
    void summaryHeaderNamesThePhaseDurations() {
        assertTrue(RunResult.SUMMARY_HEADER.startsWith("config\tscenario\trun\twindowIndex\tsetupMs\tstartupMs\t"));
        assertTrue(RunResult.SUMMARY_HEADER.contains("\twarmupMs\tmeasurementMs\tshutdownMs\tprocessingMs\t"));
        assertTrue(RunResult.SUMMARY_HEADER.endsWith("\teffectiveTps\tjfr\n"));
    }

    private static String[] sample(String... extra) {
        List<String> args = new ArrayList<>(List.of(
                "--project-dir", "project",
                "--java", "java",
                "--upstream-jar", "upstream.jar",
                "--babric-zip", "babric.zip",
                "--gabbro-jar", "gabbro.jar",
                "--mod-version", "0.0.1-SNAPSHOT",
                "--game-version", "8.0.1",
                "--warmup-raw", "5",
                "--warmup-supplied", "yes",
                "--measure-raw", "15",
                "--measure-supplied", "yes",
                "--runs-raw", "1",
                "--runs-supplied", "yes",
                "--scenario-raw", "warm",
                "--scenario-supplied", "yes",
                "--jfr-raw", "false",
                "--jfr-supplied", "yes",
                "--configs-raw", "gabbro",
                "--configs-supplied", "yes",
                "--windows-raw", "0",
                "--windows-supplied", "no",
                "--manual-raw", "false",
                "--manual-supplied", "no"));
        args.addAll(List.of(extra));
        return args.toArray(String[]::new);
    }
}
