package org.gabbromc.gabbro.testkit;

/** Inclusive block bounds. A player is inside when the floored block is inside. */
public final class RouteBounds {
    public final int minX;
    public final int maxX;
    public final int minZ;
    public final int maxZ;

    public RouteBounds(int minX, int maxX, int minZ, int maxZ) {
        if (minX > maxX || minZ > maxZ) {
            throw new IllegalArgumentException("route bounds are reversed");
        }
        this.minX = minX;
        this.maxX = maxX;
        this.minZ = minZ;
        this.maxZ = maxZ;
    }

    public boolean contains(double x, double z) {
        int blockX = block(x);
        int blockZ = block(z);
        return blockX >= minX && blockX <= maxX && blockZ >= minZ && blockZ <= maxZ;
    }

    public static int block(double coordinate) {
        if (!Double.isFinite(coordinate)) {
            throw new IllegalArgumentException("coordinate is not finite");
        }
        return (int) Math.floor(coordinate);
    }
}
