package org.gabbromc.gabbro.testkit;

/**
 * One yaw decision per client tick. The first heading is applied as given.
 * Later changes follow the shortest arc and are limited to {@link #MAX_STEP} degrees.
 */
public final class Steering {
    public static final float MAX_STEP = 15F;
    /** Forward is released while the remaining turn is larger than this. */
    public static final float RELEASE_FORWARD = 45F;

    private boolean started;
    private float yaw;
    private float applied;

    public float yaw() {
        return yaw;
    }

    public float applied() {
        return applied;
    }

    public boolean releaseForward(float desired) {
        return started && Math.abs(Heading.shortest(yaw, desired)) > RELEASE_FORWARD;
    }

    public float advance(float desired) {
        float wrapped = Heading.wrap(desired);
        if (!started) {
            started = true;
            yaw = wrapped;
            applied = 0F;
            return yaw;
        }
        float next = Heading.step(yaw, wrapped, MAX_STEP);
        applied = Heading.shortest(yaw, next);
        yaw = next;
        return yaw;
    }
}
