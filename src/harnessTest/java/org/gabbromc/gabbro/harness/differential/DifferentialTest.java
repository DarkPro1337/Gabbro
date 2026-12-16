package org.gabbromc.gabbro.harness.differential;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.gabbromc.gabbro.ChunkKeys;
import org.gabbromc.gabbro.testkit.ServerProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DifferentialTest {
    @Test
    void matchingObservationsPassAndHashIsStable(@TempDir Path directory) throws Exception {
        CaseDefinition definition = blockCase();
        Verdict verdict = DifferentialRunner.run(definition, (ignored, configuration, repetition) -> completed(configuration, repetition, "51", "0"), directory);
        assertEquals(Verdict.Status.PASSED, verdict.status);
        assertEquals(verdict.semanticSha256.get("gabbro-on"), verdict.semanticSha256.get("gabbro-off"));
        ObservationSet forward = ObservationSet.of(List.of(blockId("51"), metadata("0"), saved()));
        ObservationSet reversed = ObservationSet.of(List.of(saved(), metadata("0"), blockId("51")));
        assertEquals(forward.canonical(), reversed.canonical());
        assertEquals(forward.sha256(), reversed.sha256());
        assertFalse(forward.canonical().contains("region-file-bytes"));
        String exclusions = Files.readString(directory.resolve("exclusions.txt"));
        assertTrue(exclusions.contains("region-file-bytes"));
        assertTrue(exclusions.contains("not this block"));
        assertEquals("passed", Files.readString(directory.resolve("verdict.properties")).lines()
                .filter(line -> line.startsWith("status=")).findFirst().orElseThrow().substring("status=".length()));
        assertTrue(Files.readString(directory.resolve("attempt-gabbro-on-1.observations.txt")).contains("block-id block.-9.140.48 cross-process=51"));
        assertEquals("none\n", Files.readString(directory.resolve("mismatches.txt"), StandardCharsets.UTF_8));
    }

    @Test
    void changedBlockIdOrMetadataIsAMismatch(@TempDir Path directory) throws Exception {
        Verdict id = DifferentialRunner.run(blockCase(), (ignored, configuration, repetition) ->
                completed(configuration, repetition, "gabbro-off".equals(configuration.id) ? "1" : "51", "0"), directory.resolve("id"));
        assertEquals(Verdict.Status.SEMANTIC_MISMATCH, id.status);
        String idMismatches = String.join("\n", id.mismatches);
        assertTrue(idMismatches.contains("block-id"));
        assertTrue(idMismatches.contains("gabbro-off=1"));
        assertTrue(idMismatches.contains("expected 51 actual 1"));
        assertEquals(id.detail, Files.readString(directory.resolve("id/mismatches.txt")).trim().lines().findFirst().orElseThrow());

        Verdict metadata = DifferentialRunner.run(blockCase(), (ignored, configuration, repetition) ->
                completed(configuration, repetition, "51", "gabbro-on".equals(configuration.id) ? "2" : "0"), directory.resolve("metadata"));
        assertEquals(Verdict.Status.SEMANTIC_MISMATCH, metadata.status);
        assertTrue(metadata.detail.contains("block-metadata"));
        assertTrue(metadata.detail.contains("expected 0 actual 2"));
    }

    @Test
    void boundsAndMembershipDifferencesAreMismatches(@TempDir Path directory) {
        CaseDefinition definition = CaseDefinition.create(
                "bounds-membership",
                "fixture",
                "seed",
                List.of("compare one bounds answer and one membership answer"),
                List.of(support("left", Set.of(Observation.Kind.BOUNDS, Observation.Kind.MEMBERSHIP)),
                        support("right", Set.of(Observation.Kind.BOUNDS, Observation.Kind.MEMBERSHIP))),
                List.of("bounds pos.0.0.0", "membership chunk.0.0"),
                Map.of("bounds pos.0.0.0", "inside", "membership chunk.0.0", "present"),
                List.of(),
                2);
        Verdict verdict = DifferentialRunner.run(definition, (ignored, configuration, repetition) -> {
            boolean right = "right".equals(configuration.id);
            return Attempt.completed(
                    configuration.id,
                    repetition,
                    ObservationSet.of(List.of(
                            Observation.of(Observation.Kind.BOUNDS, Observation.Scope.CROSS_PROCESS, "pos.0.0.0", right ? "outside" : "inside"),
                            Observation.of(Observation.Kind.MEMBERSHIP, Observation.Scope.CROSS_PROCESS, "chunk.0.0", right ? "absent" : "present"))),
                    "portable",
                    "fixture",
                    "not-applicable",
                    "not-applicable",
                    "fixture copy");
        }, directory);
        assertEquals(Verdict.Status.SEMANTIC_MISMATCH, verdict.status);
        assertTrue(String.join("\n", verdict.mismatches).contains("bounds"));
        assertTrue(String.join("\n", verdict.mismatches).contains("membership"));
    }

    @Test
    void aNonRepeatingCaseIsNotASemanticMismatch(@TempDir Path directory) throws Exception {
        Verdict verdict = DifferentialRunner.run(blockCase(), (ignored, configuration, repetition) ->
                completed(configuration, repetition, repetition == 1 ? "51" : "50", "0"), directory);
        assertEquals(Verdict.Status.NON_REPEATING, verdict.status);
        assertTrue(verdict.mismatches.isEmpty());
        assertTrue(verdict.detail.contains("gabbro-on"));
        assertFalse(Files.readString(directory.resolve("verdict.properties")).contains("semantic-mismatch"));
        String first = Files.readString(directory.resolve("attempt-gabbro-on-1.observations.txt"));
        String second = Files.readString(directory.resolve("attempt-gabbro-on-2.observations.txt"));
        assertTrue(first.contains("=51"));
        assertTrue(second.contains("=50"));
    }

    @Test
    void missingMalformedUnsupportedAndFailedAttemptsStayDistinct(@TempDir Path directory) throws Exception {
        Verdict missing = DifferentialRunner.run(blockCase(), (ignored, configuration, repetition) -> Attempt.completed(
                configuration.id,
                repetition,
                ObservationSet.of(List.of(metadata("0"), saved())),
                "gabbro",
                "fixture",
                configuration.optimization,
                configuration.optimization,
                "partial"), directory.resolve("missing"));
        assertEquals(Verdict.Status.INCOMPLETE, missing.status);
        assertTrue(missing.detail.contains("missing"));

        Verdict failed = DifferentialRunner.run(blockCase(), (ignored, configuration, repetition) -> Attempt.stopped(
                Attempt.Execution.FAILED, configuration.id, repetition, "gabbro", "fixture", configuration.optimization, "setblock",
                "exit 1 log " + directory.resolve("failed.log")), directory.resolve("failed"));
        assertEquals(Verdict.Status.FAILED, failed.status);
        assertTrue(failed.detail.contains("exit 1"));
        assertTrue(Files.readString(directory.resolve("failed/attempt-gabbro-on-1.context.properties")).contains("exit 1"));

        Verdict incomplete = DifferentialRunner.run(blockCase(), (ignored, configuration, repetition) -> Attempt.stopped(
                Attempt.Execution.INCOMPLETE, configuration.id, repetition, "gabbro", "fixture", configuration.optimization, "setblock",
                "Saving chunks was not logged"), directory.resolve("incomplete"));
        assertEquals(Verdict.Status.INCOMPLETE, incomplete.status);
        assertTrue(incomplete.detail.contains("Saving chunks"));

        assertThrows(IllegalArgumentException.class, () -> Observation.of(
                Observation.Kind.IDENTITY, Observation.Scope.CROSS_PROCESS, "probe.index", "same-reference"));
        assertThrows(IllegalArgumentException.class, () -> Observation.of(
                Observation.Kind.IDENTITY, Observation.Scope.IN_PROCESS, "probe.index", "0x10"));
        assertThrows(IllegalArgumentException.class, () -> Observation.of(
                Observation.Kind.BLOCK_ID, Observation.Scope.CROSS_PROCESS, "block.-9.140.48", "51\n52"));
        Verdict malformed = DifferentialRunner.run(blockCase(), (ignored, configuration, repetition) -> {
            throw new IllegalArgumentException("identity observation is malformed");
        }, directory.resolve("malformed"));
        assertEquals(Verdict.Status.FAILED, malformed.status);
        assertTrue(malformed.detail.contains("malformed"));

        CaseDefinition unsupported = CaseDefinition.create(
                "identity-on-original",
                "fixture",
                "seed",
                List.of("original BTA cannot report chunk identity"),
                List.of(support("original-bta", Set.of(Observation.Kind.BLOCK_ID))),
                List.of("identity probe.index"),
                Map.of(),
                List.of(),
                2);
        Verdict unsupportedVerdict = DifferentialRunner.run(unsupported, (ignored, configuration, repetition) -> Attempt.completed(
                configuration.id,
                repetition,
                ObservationSet.of(List.of(blockId("51"))),
                "original",
                "fixture",
                "unavailable",
                "unavailable",
                "load"), directory.resolve("unsupported"));
        assertEquals(Verdict.Status.UNSUPPORTED, unsupportedVerdict.status);
        assertTrue(unsupportedVerdict.unsupported.get(0).contains("identity"));
        assertTrue(verdictFile(directory.resolve("unsupported")).contains("status=unsupported"));
    }

    @Test
    void declaredUnsupportedIdentityDoesNotFailAMatchingBlock(@TempDir Path directory) throws Exception {
        CaseDefinition definition = CaseDefinition.create(
                "block-with-identity-gap",
                "fixture",
                "seed",
                List.of("compare the block and record that original BTA has no identity hook"),
                List.of(
                        support("gabbro-on", Set.of(Observation.Kind.BLOCK_ID, Observation.Kind.IDENTITY)),
                        support("original-bta", Set.of(Observation.Kind.BLOCK_ID))),
                List.of("block-id block.-9.140.48", "identity probe.index"),
                Map.of("block-id block.-9.140.48", "51", "identity probe.index", "same-reference"),
                List.of(),
                2);
        Verdict verdict = DifferentialRunner.run(definition, (ignored, configuration, repetition) -> {
            List<Observation> observations = new java.util.ArrayList<>();
            observations.add(blockId("51"));
            if (configuration.supports(Observation.Kind.IDENTITY)) {
                observations.add(Observation.of(Observation.Kind.IDENTITY, Observation.Scope.IN_PROCESS, "probe.index", "same-reference"));
            }
            return Attempt.completed(
                    configuration.id, repetition, ObservationSet.of(observations), configuration.artifact, "fixture",
                    configuration.optimization, configuration.optimization, "load");
        }, directory);
        assertEquals(Verdict.Status.PASSED, verdict.status);
        assertTrue(verdict.unsupported.contains("original-bta identity probe.index"));
        assertTrue(Files.readString(directory.resolve("unsupported.txt")).contains("original-bta identity probe.index"));
    }

    @Test
    void oneUnevaluatedObservationDoesNotPassAMatchedObservation(@TempDir Path directory) throws Exception {
        CaseDefinition definition = CaseDefinition.create(
                "block-and-uncovered-membership",
                "fixture",
                "seed",
                List.of("compare a block and a membership fact that no configuration can produce"),
                List.of(
                        support("gabbro-on", Set.of(Observation.Kind.BLOCK_ID)),
                        support("gabbro-off", Set.of(Observation.Kind.BLOCK_ID))),
                List.of("block-id block.-9.140.48", "membership chunk.0.0"),
                Map.of("block-id block.-9.140.48", "51"),
                List.of(),
                2);
        Verdict verdict = DifferentialRunner.run(definition, (ignored, configuration, repetition) -> completed(
                configuration, repetition, "51", "0"), directory);
        assertEquals(Verdict.Status.UNSUPPORTED, verdict.status);
        assertTrue(verdict.detail.contains("membership chunk.0.0"));
        assertTrue(verdict.mismatches.isEmpty());
        assertTrue(verdict.unsupported.contains("gabbro-on membership chunk.0.0"));
        assertTrue(verdict.unsupported.contains("gabbro-off membership chunk.0.0"));
        assertTrue(verdictFile(directory).contains("status=unsupported"));
        assertFalse(verdictFile(directory).contains("status=passed"));
    }

    @Test
    void oneConfigurationWithoutAnExpectedValueIsNotACrossComparison(@TempDir Path directory) throws Exception {
        CaseDefinition sole = CaseDefinition.create(
                "solo-block",
                "fixture",
                "seed",
                List.of("one configuration produces a block id and no expected value is declared"),
                List.of(support("gabbro-on", Set.of(Observation.Kind.BLOCK_ID))),
                List.of("block-id block.-9.140.48"),
                Map.of(),
                List.of(),
                2);
        Verdict soleVerdict = DifferentialRunner.run(sole, (ignored, configuration, repetition) -> completed(
                configuration, repetition, "51", "0"), directory.resolve("sole"));
        assertEquals(Verdict.Status.INCOMPLETE, soleVerdict.status);
        assertTrue(soleVerdict.detail.contains("block-id block.-9.140.48"));
        assertTrue(soleVerdict.detail.contains("no expected value"));
        assertFalse(verdictFile(directory.resolve("sole")).contains("compared observations matched"));

        CaseDefinition pair = CaseDefinition.create(
                "paired-block",
                "fixture",
                "seed",
                List.of("two configurations produce the same block id"),
                List.of(
                        support("gabbro-on", Set.of(Observation.Kind.BLOCK_ID)),
                        support("gabbro-off", Set.of(Observation.Kind.BLOCK_ID))),
                List.of("block-id block.-9.140.48"),
                Map.of(),
                List.of(),
                2);
        Verdict pairVerdict = DifferentialRunner.run(pair, (ignored, configuration, repetition) -> completed(
                configuration, repetition, "51", "0"), directory.resolve("pair"));
        assertEquals(Verdict.Status.PASSED, pairVerdict.status);
        assertEquals("compared observations matched", pairVerdict.detail);
    }

    @Test
    void coordinateAndBoundsCasesMatchTheDeclaredRules(@TempDir Path directory) {
        Verdict coordinates = DifferentialRunner.run(
                LoadedChunkCases.coordinates(), LoadedChunkCases.coordinateSource(), directory.resolve("coordinates"));
        Verdict bounds = DifferentialRunner.run(
                LoadedChunkCases.bounds(), LoadedChunkCases.boundsSource(), directory.resolve("bounds"));
        assertEquals(Verdict.Status.PASSED, coordinates.status);
        assertEquals(Verdict.Status.PASSED, bounds.status);
        assertEquals(-1, ChunkKeys.blockToChunk(-9));
        assertEquals(3, ChunkKeys.blockToChunk(48));
        assertEquals(-1, ChunkKeys.blockToChunk(-1));
        assertEquals(0, ChunkKeys.blockToChunk(15));
        assertEquals(1, ChunkKeys.blockToChunk(16));
        assertEquals(-1, ChunkKeys.blockToChunk(-16));
        assertEquals(-134217728, ChunkKeys.blockToChunk(Integer.MIN_VALUE));
        assertTrue(WorldBounds.inside(-9, 140, 48, WorldBounds.OVERWORLD_HEIGHT));
        assertTrue(WorldBounds.inside(-WorldBounds.HORIZONTAL_LIMIT, 0, WorldBounds.HORIZONTAL_LIMIT, 256));
        assertTrue(WorldBounds.inside(0, 255, 0, 256));
        assertFalse(WorldBounds.inside(-WorldBounds.HORIZONTAL_LIMIT - 1, 0, 0, 256));
        assertFalse(WorldBounds.inside(WorldBounds.HORIZONTAL_LIMIT + 1, 0, 0, 256));
        assertFalse(WorldBounds.inside(0, -1, 0, 256));
        assertFalse(WorldBounds.inside(0, 256, 0, 256));
        assertFalse(LoadedChunkCases.coordinates().configurations.get(0).serverProperties.contains(LoadedChunkCases.DIAGNOSTIC_PROPERTY));
        assertFalse(LoadedChunkCases.blockState().configurations.stream()
                .anyMatch(configuration -> configuration.serverProperties.contains(LoadedChunkCases.DIAGNOSTIC_PROPERTY)));
        assertTrue(LoadedChunkCases.consistencyProbe().configurations.get(0).serverProperties.contains(LoadedChunkCases.DIAGNOSTIC_PROPERTY));
    }

    @Test
    void anUnchangedBlockIsNotAPlacement() {
        assertTrue(LoadedChunkCases.blockChanged(0, 0, 51, 0));
        assertTrue(LoadedChunkCases.blockChanged(51, 1, 51, 0));
        assertFalse(LoadedChunkCases.blockChanged(51, 0, 51, 0));
        assertFalse(LoadedChunkCases.blockChanged(0, 0, 0, 0));
    }

    @Test
    void performanceTasksRejectTheConsistencyDiagnostic() {
        assertEquals(LoadedChunkCases.DIAGNOSTIC_PROPERTY, ServerProperties.REJECTED);
        assertThrows(IllegalArgumentException.class, () -> ServerProperties.jvmArguments(LoadedChunkCases.PROBE_PROPERTIES));
        assertEquals(1, ServerProperties.jvmArguments(LoadedChunkCases.LOOKUP_ON).size());
        String probeReport = LoadedChunkCases.consistencyProbe().configurations.get(0).serverProperties;
        assertFalse(probeReport.contains("mspt"));
        assertTrue(probeReport.contains(LoadedChunkCases.LOOKUP_ON));
    }

    private static CaseDefinition blockCase() {
        return CaseDefinition.create(
                "painted-planks",
                "fixture",
                "gabbro-m2",
                List.of("place one block and compare the save"),
                List.of(
                        support("gabbro-on", Set.of(Observation.Kind.BLOCK_ID, Observation.Kind.BLOCK_METADATA, Observation.Kind.PERSISTENCE)),
                        support("gabbro-off", Set.of(Observation.Kind.BLOCK_ID, Observation.Kind.BLOCK_METADATA, Observation.Kind.PERSISTENCE))),
                List.of("block-id block.-9.140.48", "block-metadata block.-9.140.48", "persistence block.-9.140.48"),
                Map.of(
                        "block-id block.-9.140.48", "51",
                        "block-metadata block.-9.140.48", "0",
                        "persistence block.-9.140.48", "saved"),
                List.of(new Exclusion("region-file-bytes", "A region file contains timestamps and light that are not this block.")),
                2);
    }

    private static CaseDefinition.Configuration support(String id, Set<Observation.Kind> kinds) {
        return new CaseDefinition.Configuration(id, "gabbro", "false", "", kinds);
    }

    private static Attempt completed(CaseDefinition.Configuration configuration, int repetition, String id, String metadata) {
        return Attempt.completed(
                configuration.id,
                repetition,
                ObservationSet.of(List.of(blockId(id), metadata(metadata), saved())),
                "gabbro",
                "fixture",
                configuration.optimization,
                configuration.optimization,
                "setblock");
    }

    private static Observation blockId(String id) {
        return Observation.of(Observation.Kind.BLOCK_ID, Observation.Scope.CROSS_PROCESS, "block.-9.140.48", id);
    }

    private static Observation metadata(String value) {
        return Observation.of(Observation.Kind.BLOCK_METADATA, Observation.Scope.CROSS_PROCESS, "block.-9.140.48", value);
    }

    private static Observation saved() {
        return Observation.of(Observation.Kind.PERSISTENCE, Observation.Scope.CROSS_PROCESS, "block.-9.140.48", "saved");
    }

    private static String verdictFile(Path directory) throws Exception {
        return Files.readString(directory.resolve("verdict.properties"));
    }
}
