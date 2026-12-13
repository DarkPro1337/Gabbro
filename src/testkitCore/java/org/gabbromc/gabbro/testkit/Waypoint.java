package org.gabbromc.gabbro.testkit;

/** A horizontal block target. The controller walks to the block center. */
public final class Waypoint {
    public final int blockX;
    public final int blockZ;

    public Waypoint(int blockX, int blockZ) {
        this.blockX = blockX;
        this.blockZ = blockZ;
    }

    public double centerX() {
        return blockX + 0.5D;
    }

    public double centerZ() {
        return blockZ + 0.5D;
    }
}
