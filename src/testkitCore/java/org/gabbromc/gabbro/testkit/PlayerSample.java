package org.gabbromc.gabbro.testkit;

/** One client position. Dimension is the world id reported by the client. */
public final class PlayerSample {
    public final double x;
    public final double y;
    public final double z;
    public final int dimension;

    public PlayerSample(double x, double y, double z, int dimension) {
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            throw new IllegalArgumentException("player position is not finite");
        }
        this.x = x;
        this.y = y;
        this.z = z;
        this.dimension = dimension;
    }

    public static double horizontal(double x1, double z1, double x2, double z2) {
        return Math.hypot(x1 - x2, z1 - z2);
    }
}
