package org.gabbromc.gabbro.harness.differential;

/**
 * Horizontal and vertical limits checked before a loaded-chunk answer.
 * The inequalities match {@code TilePos.inBounds}: x and z are inside
 * {@code [-32000000, 32000000]}, and y is inside {@code [0, heightBlocks)}.
 * {@code World.getHeightBlocks} for this server is 256. Callers pass that height in
 * rather than reading it from a live world.
 */
public final class WorldBounds {
    public static final int HORIZONTAL_LIMIT = 32_000_000;
    public static final int OVERWORLD_HEIGHT = 256;

    private WorldBounds() {
    }

    public static boolean inside(int x, int y, int z, int heightBlocks) {
        if (heightBlocks <= 0) {
            throw new IllegalArgumentException("world height is required");
        }
        return x >= -HORIZONTAL_LIMIT
                && x <= HORIZONTAL_LIMIT
                && z >= -HORIZONTAL_LIMIT
                && z <= HORIZONTAL_LIMIT
                && y >= 0
                && y < heightBlocks;
    }
}
