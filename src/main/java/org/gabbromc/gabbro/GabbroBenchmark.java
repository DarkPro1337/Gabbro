package org.gabbromc.gabbro;

/**
 * Idle-benchmark windows. A positive {@code gabbro.bench.measureSeconds} property arms one
 * automatic window for a formal run. When that property is absent, console commands can arm
 * later windows in the same process, one at a time. Lifetime {@link TickStats#SERVER}
 * recording stays separate and still covers the whole run.
 */
public final class GabbroBenchmark {
    private static final BenchWindows WINDOWS = BenchWindows.fromSystemProperties();

    private GabbroBenchmark() {
    }

    public static void onBegin(long now) {
        for (String line : WINDOWS.onBegin(now)) {
            GabbroServer.LOGGER.info(line);
        }
    }

    public static void onEnd(long now) {
        WINDOWS.onEnd(now);
    }

    public static String handleCommand(String command) {
        return BenchCommands.apply(WINDOWS, command);
    }
}
