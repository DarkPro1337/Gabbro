package org.gabbromc.gabbro.harness.differential;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.gabbromc.gabbro.SectionBlockReadPoints;

/**
 * Compares chunk-local block ids with the section read off and on.
 * The loaded-chunk lookup stays off. This case does not measure MSPT.
 */
public final class SectionBlockReadCases {
    public static final String PROPERTY = "gabbro.optimization.section-block-read";
    public static final String DIAGNOSTIC = "gabbro.diagnostic.section-block-read";
    public static final String OFF = PROPERTY + "=false," + DIAGNOSTIC + "=true";
    public static final String ON = PROPERTY + "=true," + DIAGNOSTIC + "=true";

    private SectionBlockReadCases() {
    }

    public static CaseDefinition reads() {
        Map<String, String> expected = new LinkedHashMap<>();
        for (int[] point : SectionBlockReadPoints.LOCAL) {
            if (SectionBlockReadPoints.outOfBoundsY(point[1])) {
                expected.put("scenario " + SectionBlockReadPoints.key(point[0], point[1], point[2]), "0");
            }
        }
        return CaseDefinition.create(
                "section-block-read",
                LoadedChunkCases.FIXTURE,
                LoadedChunkCases.SEED,
                List.of(
                        "Copy the prepared fixture. Do not place blocks and do not run a benchmark window.",
                        "Read one spawn chunk through Chunk.getBlockId(ChunkTilePos) and one getBlockID delegate.",
                        "Run the same reads with section-block-read off and on. Loaded-chunk lookup stays off.",
                        "y outside [0, 256) is 0. Other ids must agree. Region bytes are not compared."),
                List.of(
                        new CaseDefinition.Configuration(
                                "section-off", "gabbro", "false", OFF, Set.of(Observation.Kind.SCENARIO)),
                        new CaseDefinition.Configuration(
                                "section-on", "gabbro", "true", ON, Set.of(Observation.Kind.SCENARIO))),
                SectionBlockReadPoints.compared(),
                expected,
                List.of(
                        new Exclusion(
                                "region-file-bytes",
                                "Loading the spawn chunk can change timestamps. The compared fact is the block id."),
                        new Exclusion(
                                "level.dat",
                                "level.dat stores LastPlayed and other run metadata."),
                        new Exclusion(
                                "random-tick-lcg",
                                "This case does not run updateBlocksAndPlayCaveSounds. The fixed LCG check is a unit test."),
                        new Exclusion(
                                "loaded-chunk-lookup",
                                "The lookup flag stays off so this case is not a lookup comparison.")),
                2);
    }
}
