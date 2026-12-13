package org.gabbromc.gabbro.testkit;

/**
 * Camera yaw for BTA. Yaw 0 faces +Z and yaw -90 faces +X.
 * The value is applied to the client player. It is not a position change.
 */
public final class Heading {
    private Heading() {
    }

    public static float yawToward(double fromX, double fromZ, double toX, double toZ) {
        return (float) Math.toDegrees(Math.atan2(-(toX - fromX), toZ - fromZ));
    }
}
