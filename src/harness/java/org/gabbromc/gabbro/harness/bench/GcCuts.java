package org.gabbromc.gabbro.harness.bench;

/**
 * GC log bounds. Formal cuts stay on the configured offset from ready. Interactive cuts use
 * the harness offsets from process start to the observed open and close. Both are still
 * approximate against JVM uptime, because the GC log clock does not start at {@code Process}
 * creation.
 */
final class GcCuts {
    private GcCuts() {
    }

    static double[] formal(long readyMs, long warmupSeconds, long measureSeconds) {
        double from = readyMs / 1000.0 + warmupSeconds;
        double to = from + measureSeconds;
        return new double[] {from, to};
    }

    static double[] interactive(long openOffsetMs, long closeOffsetMs) {
        if (openOffsetMs < 0 || closeOffsetMs < openOffsetMs) {
            throw new IllegalArgumentException("interactive GC window is out of order");
        }
        return new double[] {openOffsetMs / 1000.0, closeOffsetMs / 1000.0};
    }
}
