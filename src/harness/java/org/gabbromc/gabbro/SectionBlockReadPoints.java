package org.gabbromc.gabbro;

import java.util.ArrayList;
import java.util.List;

/**
 * Fixed chunk-local inputs for the section-block-read differential.
 * {@code ChunkTilePos(int, int, int)} normalizes x and z. y is stored as given.
 * y outside {@code [0, 256)} is out of bounds for that position type.
 * This class is packed with the server so the startup probe and the case use one list.
 */
public final class SectionBlockReadPoints {
    public static final int[][] LOCAL = {
            {0, 0, 0},
            {15, 0, 15},
            {0, 15, 0},
            {0, 16, 0},
            {15, 31, 15},
            {0, 64, 0},
            {7, 140, 0},
            {8, 128, 8},
            {0, 255, 15},
            {0, -1, 0},
            {0, 256, 0},
            {0, Integer.MIN_VALUE, 0},
            {Integer.MIN_VALUE, 64, 0},
            {-1, 64, -1},
            {16, 16, 16},
            {Integer.MAX_VALUE, 70, 15}
    };

    public static final String DELEGATE_KEY = "delegate.0.64.0";
    public static final String SPAWN_CHUNK_KEY = "spawn-chunk";

    private SectionBlockReadPoints() {
    }

    public static String key(int x, int y, int z) {
        return "local." + x + "." + y + "." + z;
    }

    public static boolean outOfBoundsY(int y) {
        return y < 0 || y >= 256;
    }

    public static List<String> compared() {
        List<String> compared = new ArrayList<>();
        for (int[] point : LOCAL) {
            compared.add("scenario " + key(point[0], point[1], point[2]));
        }
        compared.add("scenario " + DELEGATE_KEY);
        compared.add("scenario " + SPAWN_CHUNK_KEY);
        return List.copyOf(compared);
    }
}
