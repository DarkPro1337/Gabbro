package org.gabbromc.gabbro.harness.differential;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.gabbromc.gabbro.ChunkKeys;

/**
 * The first differential cases. Coordinate and bounds cases are pure.
 * The consistency case records the existing startup probe. It does not reimplement that probe.
 * The block case compares one saved block. It does not hash region files.
 */
public final class LoadedChunkCases {
    public static final String FIXTURE = "20261212T145620273Z-3e99910e-prep";
    public static final String SEED = "gabbro-m2";
    public static final int BLOCK_X = -9;
    public static final int BLOCK_Y = 140;
    public static final int BLOCK_Z = 48;
    public static final String BLOCK_ID = "51";
    public static final String BLOCK_METADATA = "0";
    public static final String SETBLOCK =
            "setblock -9 140 48 minecraft:block/planks_oak_painted[0]";
    public static final String SETBLOCK_MARKER = "Changed the block at -9, 140, 48";
    public static final String LOOKUP_PROPERTY = "gabbro.optimization.loaded-chunk-lookup";
    public static final String DIAGNOSTIC_PROPERTY = "gabbro.diagnostic.loaded-chunk-consistency";
    public static final String LOOKUP_ON = LOOKUP_PROPERTY + "=true";
    public static final String LOOKUP_OFF = LOOKUP_PROPERTY + "=false";
    public static final String PROBE_PROPERTIES = LOOKUP_ON + "," + DIAGNOSTIC_PROPERTY + "=true";
    public static final String PROBE_LINE =
            "GABBRO_CHUNK_CONSISTENCY insert=true remove=true reload=true regenerate=true";
    public static final String PROBE_CLEAR = "GABBRO_CHUNK_CONSISTENCY clear=true";

    /**
     * A placement counts as a change only when the saved id or metadata differs.
     * The {@code setblock} success line is not this check: the command sends it after
     * {@code setBlockWithNotify} without reading that call's result.
     */
    public static boolean blockChanged(int beforeId, int beforeMetadata, int afterId, int afterMetadata) {
        return beforeId != afterId || beforeMetadata != afterMetadata;
    }

    private static final String BLOCK_KEY = "block.-9.140.48";

    private LoadedChunkCases() {
    }

    public static CaseDefinition coordinates() {
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("scenario block-to-chunk.-9.48", "-1,3");
        expected.put("scenario block-to-chunk.0.0", "0,0");
        expected.put("scenario block-to-chunk.-1.-1", "-1,-1");
        expected.put("scenario block-to-chunk.15.15", "0,0");
        expected.put("scenario block-to-chunk.16.-16", "1,-1");
        expected.put("scenario block-to-chunk.-2147483648.-2147483648", "-134217728,-134217728");
        List<String> compared = new ArrayList<>(expected.keySet());
        return CaseDefinition.create(
                "loaded-chunk-coordinates",
                "none",
                "none",
                List.of(
                        "Map block columns through the arithmetic shift of 4 used by ChunkPos(TilePos).",
                        "Include negative coordinates, the 16-block boundary, and Integer.MIN_VALUE."),
                List.of(portable("coordinate-rule")),
                compared,
                expected,
                List.of(new Exclusion(
                        "object-identity",
                        "Chunk coordinate mapping is a pair of integers. It is not a Java reference.")),
                2);
    }

    public static AttemptSource coordinateSource() {
        return (definition, configuration, repetition) -> Attempt.completed(
                configuration.id,
                repetition,
                ObservationSet.of(coordinateObservations()),
                "portable",
                "none",
                "not-applicable",
                "not-applicable",
                "ChunkKeys.blockToChunk");
    }

    public static CaseDefinition bounds() {
        Map<String, String> expected = new LinkedHashMap<>();
        List<String> compared = new ArrayList<>();
        for (int[] point : boundPoints()) {
            String key = "bounds pos." + point[0] + "." + point[1] + "." + point[2];
            compared.add(key);
            expected.put(key, point[3] == 1 ? "inside" : "outside");
        }
        return CaseDefinition.create(
                "loaded-chunk-bounds",
                "none",
                "none",
                List.of(
                        "Apply the world bounds check that runs before a loaded-chunk answer.",
                        "Height is World.getHeightBlocks, which is 256. Horizontal limits are 32000000."),
                List.of(portable("bounds-rule")),
                compared,
                expected,
                List.of(new Exclusion(
                        "chunk-membership",
                        "A position outside the world is rejected before any chunk membership answer.")),
                2);
    }

    public static AttemptSource boundsSource() {
        return (definition, configuration, repetition) -> Attempt.completed(
                configuration.id,
                repetition,
                ObservationSet.of(boundsObservations()),
                "portable",
                "none",
                "not-applicable",
                "not-applicable",
                "WorldBounds.inside height=256");
    }

    public static CaseDefinition consistencyProbe() {
        return CaseDefinition.create(
                "loaded-chunk-consistency",
                FIXTURE,
                SEED,
                List.of(
                        "Launch Gabbro with loaded-chunk lookup and the existing consistency diagnostic.",
                        "Read GABBRO_CHUNK_CONSISTENCY. The probe already checks insert, remove, reload, regenerate, and clear.",
                        "same-reference means the index returned the map's chunk during those mutations.",
                        "different-reference means regenerateChunk replaced the chunk object.",
                        "Do not launch original BTA. It has no Gabbro probe."),
                List.of(new CaseDefinition.Configuration(
                        "gabbro-probe",
                        "gabbro",
                        "true",
                        PROBE_PROPERTIES,
                        Set.of(Observation.Kind.MEMBERSHIP, Observation.Kind.IDENTITY, Observation.Kind.SCENARIO))),
                List.of(
                        "membership probe.insert",
                        "membership probe.remove",
                        "membership probe.reload",
                        "membership probe.regenerate",
                        "membership probe.clear",
                        "identity probe.index",
                        "identity probe.regenerate",
                        "scenario probe.line",
                        "scenario probe.clear"),
                Map.of(
                        "membership probe.insert", "present",
                        "membership probe.remove", "absent",
                        "membership probe.reload", "present",
                        "membership probe.regenerate", "present",
                        "membership probe.clear", "absent",
                        "identity probe.index", "same-reference",
                        "identity probe.regenerate", "different-reference",
                        "scenario probe.line", "insert=true remove=true reload=true regenerate=true",
                        "scenario probe.clear", "true"),
                List.of(
                        new Exclusion(
                                "object-address",
                                "The probe reports whether two references matched. It does not export the reference."),
                        new Exclusion(
                                "region-file-bytes",
                                "The probe unloads chunks and is not a save comparison.")),
                2);
    }

    public static CaseDefinition blockState() {
        String id = "block-id " + BLOCK_KEY;
        String metadata = "block-metadata " + BLOCK_KEY;
        return CaseDefinition.create(
                "loaded-chunk-block-state",
                FIXTURE,
                SEED,
                List.of(
                        "Copy the prepared fixture. Read the block first and fail when it is already the placed id and metadata.",
                        "Place painted oak planks with the console setblock command. The success line does not prove the block changed.",
                        "Stop, which saves. Read block id and metadata from the saved chunk. Fail when they still match the fixture block.",
                        "Load that saved world again with lookup enabled, with lookup disabled, and with original BTA.",
                        "Compare the block. Do not compare object identity across those processes."),
                List.of(
                        gabbro("gabbro-on", "true", LOOKUP_ON),
                        gabbro("gabbro-on-restart", "true", LOOKUP_ON),
                        gabbro("gabbro-off", "false", LOOKUP_OFF),
                        new CaseDefinition.Configuration(
                                "original-bta",
                                "original-bta",
                                "unavailable",
                                "",
                                Set.of(Observation.Kind.BLOCK_ID, Observation.Kind.BLOCK_METADATA, Observation.Kind.PERSISTENCE))),
                List.of(id, metadata, "persistence " + BLOCK_KEY),
                Map.of(id, BLOCK_ID, metadata, BLOCK_METADATA, "persistence " + BLOCK_KEY, "saved"),
                List.of(
                        new Exclusion(
                                "region-file-bytes",
                                "A region file contains timestamps, light, and entity NBT that are not this block."),
                        new Exclusion(
                                "level.dat",
                                "level.dat stores LastPlayed and other run metadata."),
                        new Exclusion(
                                "light",
                                "Sky light and block light are not the declared block observation."),
                        new Exclusion(
                                "entities",
                                "Entity NBT is not an observation of this placed block."),
                        new Exclusion(
                                "object-identity",
                                "Chunk object identity cannot be compared across JVMs, including original BTA.")),
                2);
    }

    public static List<Observation> coordinateObservations() {
        List<Observation> observations = new ArrayList<>();
        for (int[] point : coordinatePoints()) {
            observations.add(Observation.of(
                    Observation.Kind.SCENARIO,
                    Observation.Scope.CROSS_PROCESS,
                    "block-to-chunk." + point[0] + "." + point[1],
                    ChunkKeys.blockToChunk(point[0]) + "," + ChunkKeys.blockToChunk(point[1])));
        }
        return observations;
    }

    public static List<Observation> boundsObservations() {
        List<Observation> observations = new ArrayList<>();
        for (int[] point : boundPoints()) {
            boolean inside = WorldBounds.inside(point[0], point[1], point[2], WorldBounds.OVERWORLD_HEIGHT);
            observations.add(Observation.of(
                    Observation.Kind.BOUNDS,
                    Observation.Scope.CROSS_PROCESS,
                    "pos." + point[0] + "." + point[1] + "." + point[2],
                    inside ? "inside" : "outside"));
        }
        return observations;
    }

    public static List<Observation> probeObservations() {
        return List.of(
                Observation.of(Observation.Kind.MEMBERSHIP, Observation.Scope.CROSS_PROCESS, "probe.insert", "present"),
                Observation.of(Observation.Kind.MEMBERSHIP, Observation.Scope.CROSS_PROCESS, "probe.remove", "absent"),
                Observation.of(Observation.Kind.MEMBERSHIP, Observation.Scope.CROSS_PROCESS, "probe.reload", "present"),
                Observation.of(Observation.Kind.MEMBERSHIP, Observation.Scope.CROSS_PROCESS, "probe.regenerate", "present"),
                Observation.of(Observation.Kind.MEMBERSHIP, Observation.Scope.CROSS_PROCESS, "probe.clear", "absent"),
                Observation.of(Observation.Kind.IDENTITY, Observation.Scope.IN_PROCESS, "probe.index", "same-reference"),
                Observation.of(Observation.Kind.IDENTITY, Observation.Scope.IN_PROCESS, "probe.regenerate", "different-reference"),
                Observation.of(
                        Observation.Kind.SCENARIO,
                        Observation.Scope.CROSS_PROCESS,
                        "probe.line",
                        "insert=true remove=true reload=true regenerate=true"),
                Observation.of(Observation.Kind.SCENARIO, Observation.Scope.CROSS_PROCESS, "probe.clear", "true"));
    }

    private static CaseDefinition.Configuration portable(String id) {
        return new CaseDefinition.Configuration(
                id,
                "portable",
                "not-applicable",
                "",
                Set.of(Observation.Kind.SCENARIO, Observation.Kind.BOUNDS));
    }

    private static CaseDefinition.Configuration gabbro(String id, String optimization, String properties) {
        return new CaseDefinition.Configuration(
                id,
                "gabbro",
                optimization,
                properties,
                Set.of(Observation.Kind.BLOCK_ID, Observation.Kind.BLOCK_METADATA, Observation.Kind.PERSISTENCE));
    }

    private static int[][] coordinatePoints() {
        return new int[][] {
            {-9, 48},
            {0, 0},
            {-1, -1},
            {15, 15},
            {16, -16},
            {Integer.MIN_VALUE, Integer.MIN_VALUE}
        };
    }

    private static int[][] boundPoints() {
        return new int[][] {
            {BLOCK_X, BLOCK_Y, BLOCK_Z, 1},
            {0, 0, 0, 1},
            {-WorldBounds.HORIZONTAL_LIMIT, 0, -WorldBounds.HORIZONTAL_LIMIT, 1},
            {WorldBounds.HORIZONTAL_LIMIT, 255, WorldBounds.HORIZONTAL_LIMIT, 1},
            {-WorldBounds.HORIZONTAL_LIMIT - 1, 0, 0, 0},
            {WorldBounds.HORIZONTAL_LIMIT + 1, 0, 0, 0},
            {0, -1, 0, 0},
            {0, WorldBounds.OVERWORLD_HEIGHT, 0, 0},
            {0, 0, -WorldBounds.HORIZONTAL_LIMIT - 1, 0},
            {0, 0, WorldBounds.HORIZONTAL_LIMIT + 1, 0}
        };
    }
}
