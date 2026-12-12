package org.gabbromc.gabbro;

/**
 * Idle-benchmark windows. A positive {@code gabbro.bench.measureSeconds} property arms one
 * automatic window for a formal run. When that property is absent, console commands can arm
 * later windows in the same process, one at a time. Lifetime {@link TickStats#SERVER}
 * recording stays separate and still covers the whole run.
 */
public final class GabbroBenchmark {
    private static final BenchWindows WINDOWS = BenchWindows.fromSystemProperties();
    private static final ProfileSession PROFILES = ProfileSession.fromSystemProperty(GabbroServer.LOGGER::info);

    private GabbroBenchmark() {
    }

    public static void onBegin(long now) {
        if (PROFILES.isEnabled()) {
            PROFILES.beforeTick(WINDOWS);
        }
        int messages = WINDOWS.onBegin(now);
        if (PROFILES.isEnabled()) {
            PROFILES.afterTick(WINDOWS, now, messages);
        }
        if (messages == 0) {
            return;
        }
        String open = WINDOWS.openMessage();
        if (open != null) {
            GabbroServer.LOGGER.info(open);
        }
        String bench = WINDOWS.benchMessage();
        if (bench != null) {
            GabbroServer.LOGGER.info(bench);
        }
    }

    public static void onEnd(long now) {
        WINDOWS.onEnd(now);
    }

    public static void onShutdown() {
        PROFILES.shutdown();
    }

    public static String handleCommand(String command) {
        String normalized = BenchCommands.normalize(command);
        if (ProfileCommands.matches(normalized)) {
            return PROFILES.submit(WINDOWS, normalized);
        }
        if (PROFILES.blocksBenchCommands()) {
            return "GABBRO_BENCH_REJECTED reason=profile-active";
        }
        return BenchCommands.apply(WINDOWS, command);
    }
}
