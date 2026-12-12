package org.gabbromc.gabbro;

import java.util.ArrayList;
import java.util.List;

/**
 * Console commands that arm a measurement window in an interactive server session.
 * Malformed input is rejected in the log. It does not stop the server.
 */
public final class BenchCommands {
    private BenchCommands() {
    }

    /**
     * Removes every bench command from {@code commands}, preserving order and leaving other lines.
     */
    public static List<String> drain(List<String> commands) {
        List<String> claimed = new ArrayList<>();
        int index = 0;
        while (index < commands.size()) {
            if (matches(commands.get(index))) {
                claimed.add(commands.remove(index));
            } else {
                index++;
            }
        }
        return claimed;
    }

    public static boolean matches(String command) {
        String trimmed = normalize(command);
        return trimmed.equals("gabbro-bench") || trimmed.startsWith("gabbro-bench ");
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

    private static String normalize(String command) {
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
