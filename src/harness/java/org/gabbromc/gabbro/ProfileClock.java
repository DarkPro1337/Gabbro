package org.gabbromc.gabbro;

/** Clocks used to place a profile window on the JVM uptime timeline. */
interface ProfileClock {
    long nanoTime();

    long uptimeMillis();
}
