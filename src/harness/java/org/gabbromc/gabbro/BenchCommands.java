package org.gabbromc.gabbro;

import java.util.List;

/**
 * Console commands that arm a measurement window in an interactive server session.
 * Malformed input is rejected in the log. It does not stop the server.
 */
public final class BenchCommands {
    private BenchCommands() {
    }

    /**
     * Removes bench commands from {@code commands} into {@code claimed}. Returns how many were
     * removed. When none match, this allocates nothing. A full buffer stops early and leaves
     * the rest queued for the next call.
     */
    public static int drain(List<String> commands, String[] claimed) {
        if (claimed == null || claimed.length == 0) {
            throw new IllegalArgumentException("claim buffer is missing");
        }
        int taken = 0;
        int index = 0;
        while (index < commands.size()) {
            if (matches(commands.get(index))) {
                if (taken == claimed.length) {
                    return taken;
                }
                claimed[taken++] = commands.remove(index);
            } else {
                index++;
            }
        }
        return taken;
    }

    public static boolean matches(String command) {
        String trimmed = normalize(command);
        return trimmed.equals("gabbro-bench")
                || trimmed.startsWith("gabbro-bench ")
                || trimmed.equals("profile")
                || trimmed.startsWith("profile ");
    }

    public static String apply(BenchWindows windows, String command) {
        try {
            return dispatch(windows, normalize(command));
        } catch (IllegalArgumentException exception) {
            String detail = exception.getMessage() == null ? "invalid" : exception.getMessage().replaceAll("\\s+", " ").trim();
            return "GABBRO_BENCH_REJECTED reason=malformed detail=" + detail;
        }
    }

    private static String dispatch(BenchWindows windows, String command) {
        if (command.equals("gabbro-bench") || command.equals("gabbro-bench help")) {
            return "GABBRO_BENCH_REJECTED reason=usage detail=gabbro-bench_window_<warmupSeconds>_<measureSeconds>";
        }
        if (command.equals("gabbro-bench status")) {
            return windows.status();
        }
        if (!command.startsWith("gabbro-bench window")) {
            return "GABBRO_BENCH_REJECTED reason=usage detail=gabbro-bench_window_<warmupSeconds>_<measureSeconds>";
        }
        String[] tokens = command.split(" ");
        if (tokens.length != 4 || !tokens[1].equals("window")) {
            return "GABBRO_BENCH_REJECTED reason=usage detail=gabbro-bench_window_<warmupSeconds>_<measureSeconds>";
        }
        long warmupSeconds = DurationLimits.parseSeconds(tokens[2], "warmupSeconds", 0, DurationLimits.MAX_SECONDS);
        long measureSeconds = DurationLimits.parseSeconds(tokens[3], "measureSeconds", 1, DurationLimits.MAX_SECONDS);
        return windows.arm(warmupSeconds, measureSeconds);
    }

    public static String normalize(String command) {
        if (command == null) {
            return "";
        }
        String trimmed = command.trim();
        if (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        return trimmed;
    }
}
