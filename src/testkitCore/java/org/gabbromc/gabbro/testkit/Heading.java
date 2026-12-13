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

    /** Wraps a yaw into {@code (-180, 180]}. */
    public static float wrap(float yaw) {
        float wrapped = yaw % 360F;
        if (wrapped <= -180F) {
            wrapped += 360F;
        } else if (wrapped > 180F) {
            wrapped -= 360F;
        }
        return wrapped;
    }

    /** Shortest signed turn from {@code from} to {@code to}, in {@code (-180, 180]}. */
    public static float shortest(float from, float to) {
        return wrap(to - from);
    }

    /** Moves {@code from} toward {@code to} by at most {@code maxStep} degrees. */
    public static float step(float from, float to, float maxStep) {
        float delta = shortest(from, to);
        if (delta > maxStep) {
            delta = maxStep;
        } else if (delta < -maxStep) {
            delta = -maxStep;
        }
        return wrap(from + delta);
    }
}
