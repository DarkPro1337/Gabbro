package org.gabbromc.gabbro;

/**
 * Console lines that arm one profiled window. The console queue is the only caller.
 */
final class ProfileCommands {
    static final String USAGE = "profile_<workload>_<warmupSeconds>_<measureSeconds>";

    private ProfileCommands() {
    }

    static boolean matches(String normalized) {
        return normalized.equals("profile")
                || normalized.startsWith("profile ")
                || normalized.equals("gabbro-bench profile")
                || normalized.startsWith("gabbro-bench profile ");
    }

    static String body(String normalized) {
        if (normalized.startsWith("gabbro-bench profile")) {
            return normalized.substring("gabbro-bench profile".length()).trim();
        }
        if (normalized.startsWith("profile")) {
            return normalized.substring("profile".length()).trim();
        }
        return "";
    }
}
