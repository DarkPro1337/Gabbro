package org.gabbromc.gabbro.harness.differential;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DifferentialShutdownTest {
    private static final String HOST = "127.0.0.1";
    private static final String PORT = "35590";
    private static final Path LOG = Path.of("logs/latest.log");

    @Test
    void successfulGabbroShutdownCompletes() {
        DifferentialShutdown.Result result = inspect(0, gabbroLog(), true);
        assertEquals(Attempt.Execution.COMPLETED, result.execution);
        assertTrue(result.completed());
    }

    @Test
    void successfulOriginalBtaShutdownDoesNotNeedGabbroMarkers() {
        DifferentialShutdown.Result result = inspect(0, originalLog(), false);
        assertEquals(Attempt.Execution.COMPLETED, result.execution);
        assertFalse(originalLog().contains("GABBRO_"));
    }

    @Test
    void exitZeroAfterAShutdownExceptionIsFailedAndCannotPass(@TempDir Path directory) {
        String log = gabbroLog() + "Caught throwable in shutdown sequence!\n";
        DifferentialShutdown.Result result = inspect(0, log, true);
        assertEquals(Attempt.Execution.FAILED, result.execution);
        assertTrue(result.detail.contains("Caught throwable in shutdown sequence!"));
        assertCannotPass(directory, result);

        DifferentialShutdown.Result original = inspect(0, originalLog() + "Caught throwable in shutdown sequence!\n", false);
        assertEquals(Attempt.Execution.FAILED, original.execution);
        assertCannotPass(directory.resolve("original"), original);
    }

    @Test
    void savingChunksWithoutSuccessfulShutdownCannotPass(@TempDir Path directory) {
        String gabbro = gabbroLog().replace("GABBRO_SHUTDOWN_COMPLETE\n", "");
        DifferentialShutdown.Result missingComplete = inspect(0, gabbro, true);
        assertEquals(Attempt.Execution.INCOMPLETE, missingComplete.execution);
        assertTrue(missingComplete.detail.contains("not in order"));
        assertCannotPass(directory, missingComplete);

        String original = originalLog().replace("Stopping server\n", "");
        DifferentialShutdown.Result missingStop = inspect(0, original, false);
        assertEquals(Attempt.Execution.INCOMPLETE, missingStop.execution);
        assertTrue(original.contains("Saving chunks"));
        assertCannotPass(directory.resolve("original"), missingStop);
    }

    @Test
    void missingOrMisorderedGabbroShutdownMarkersCannotPass(@TempDir Path directory) {
        String missingBegin = gabbroLog().replace("GABBRO_SHUTDOWN_BEGIN\n", "");
        DifferentialShutdown.Result noBegin = inspect(0, missingBegin, true);
        assertEquals(Attempt.Execution.INCOMPLETE, noBegin.execution);
        assertCannotPass(directory.resolve("missing-begin"), noBegin);

        String reversed = """
                Starting Minecraft server on 127.0.0.1:35590
                Done (10ns)!
                Stopping server
                Saving chunks
                GABBRO_SHUTDOWN_COMPLETE
                GABBRO_SHUTDOWN_BEGIN
                """;
        DifferentialShutdown.Result lateBegin = inspect(0, reversed, true);
        assertEquals(Attempt.Execution.INCOMPLETE, lateBegin.execution);
        assertCannotPass(directory.resolve("late-begin"), lateBegin);

        String completeBeforeSave = """
                Starting Minecraft server on 127.0.0.1:35590
                Done (10ns)!
                GABBRO_SHUTDOWN_BEGIN
                Stopping server
                GABBRO_SHUTDOWN_COMPLETE
                Saving chunks
                """;
        DifferentialShutdown.Result earlyComplete = inspect(0, completeBeforeSave, true);
        assertEquals(Attempt.Execution.INCOMPLETE, earlyComplete.execution);
        assertCannotPass(directory.resolve("early-complete"), earlyComplete);
    }

    @Test
    void saveFailuresAreRejectedAndCannotPass(@TempDir Path directory) {
        String gabbro = gabbroLog() + "Failed to save level data to disk!\n";
        DifferentialShutdown.Result result = inspect(0, gabbro, true);
        assertEquals(Attempt.Execution.FAILED, result.execution);
        assertTrue(result.detail.contains("Failed to save level data to disk!"));
        assertCannotPass(directory, result);

        DifferentialShutdown.Result original = inspect(0, originalLog() + "Failed to save level data to disk!\n", false);
        assertEquals(Attempt.Execution.FAILED, original.execution);
        assertCannotPass(directory.resolve("original"), original);
    }

    @Test
    void matchingObservationsStillPassAfterAHealthyShutdown(@TempDir Path directory) {
        DifferentialShutdown.Result shutdown = inspect(0, gabbroLog(), true);
        assertTrue(shutdown.completed());
        Verdict verdict = DifferentialRunner.run(blockCase(), (ignored, configuration, repetition) -> Attempt.completed(
                configuration.id,
                repetition,
                ObservationSet.of(List.of(blockId(), metadata(), saved())),
                "gabbro",
                "fixture",
                configuration.optimization,
                configuration.optimization,
                "setblock"), directory);
        assertEquals(Verdict.Status.PASSED, verdict.status);
    }

    private static DifferentialShutdown.Result inspect(int exitCode, String log, boolean gabbro) {
        return DifferentialShutdown.inspect(exitCode, log, gabbro, HOST, PORT, LOG);
    }

    private static void assertCannotPass(Path directory, DifferentialShutdown.Result shutdown) {
        assertFalse(shutdown.completed());
        assertNotEquals(Attempt.Execution.COMPLETED, shutdown.execution);
        Verdict verdict = DifferentialRunner.run(blockCase(), (ignored, configuration, repetition) -> Attempt.stopped(
                shutdown.execution,
                configuration.id,
                repetition,
                "gabbro",
                "fixture",
                configuration.optimization,
                "setblock",
                shutdown.detail), directory);
        assertNotEquals(Verdict.Status.PASSED, verdict.status);
        assertTrue(verdict.status == Verdict.Status.FAILED || verdict.status == Verdict.Status.INCOMPLETE);
    }

    private static String originalLog() {
        return """
                Starting Minecraft server on 127.0.0.1:35590
                Done (10ns)!
                Stopping server
                Saving chunks
                """;
    }

    private static String gabbroLog() {
        return """
                Starting Minecraft server on 127.0.0.1:35590
                Done (10ns)!
                GABBRO_SHUTDOWN_BEGIN
                Stopping server
                Saving chunks
                GABBRO_SHUTDOWN_COMPLETE
                """;
    }

    private static CaseDefinition blockCase() {
        return CaseDefinition.create(
                "painted-planks",
                "fixture",
                "gabbro-m2",
                List.of("place one block and compare the save"),
                List.of(
                        support("gabbro-on"),
                        support("gabbro-off")),
                List.of("block-id block.-9.140.48", "block-metadata block.-9.140.48", "persistence block.-9.140.48"),
                Map.of(
                        "block-id block.-9.140.48", "51",
                        "block-metadata block.-9.140.48", "0",
                        "persistence block.-9.140.48", "saved"),
                List.of(),
                2);
    }

    private static CaseDefinition.Configuration support(String id) {
        return new CaseDefinition.Configuration(
                id,
                "gabbro",
                "false",
                "",
                Set.of(Observation.Kind.BLOCK_ID, Observation.Kind.BLOCK_METADATA, Observation.Kind.PERSISTENCE));
    }

    private static Observation blockId() {
        return Observation.of(Observation.Kind.BLOCK_ID, Observation.Scope.CROSS_PROCESS, "block.-9.140.48", "51");
    }

    private static Observation metadata() {
        return Observation.of(Observation.Kind.BLOCK_METADATA, Observation.Scope.CROSS_PROCESS, "block.-9.140.48", "0");
    }

    private static Observation saved() {
        return Observation.of(Observation.Kind.PERSISTENCE, Observation.Scope.CROSS_PROCESS, "block.-9.140.48", "saved");
    }
}
