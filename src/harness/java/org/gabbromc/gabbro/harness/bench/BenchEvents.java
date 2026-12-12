package org.gabbromc.gabbro.harness.bench;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Benchmark lines emitted by the Gabbro logger. A chat line or any other logger can contain
 * the same words and is ignored.
 */
final class BenchEvents {
    static final String OPEN = "GABBRO_BENCH_OPEN";
    static final String BENCH = "GABBRO_BENCH";
    static final String REJECTED = "GABBRO_BENCH_REJECTED";
    static final String SHUTDOWN = "GABBRO_SHUTDOWN_BEGIN";

    private static final Pattern LOGGER_LINE = Pattern.compile(
            "^\\[\\d{2}:\\d{2}:\\d{2}\\] \\[Gabbro/INFO\\]: (.*)$");

    private BenchEvents() {
    }

    static int count(String log, String type) {
        return markers(log, type).size();
    }

    static String benchLine(String log, int occurrence) {
        List<Marker> found = markers(log, BENCH);
        if (occurrence < 1 || occurrence > found.size()) {
            throw new IllegalArgumentException("Benchmark line " + occurrence + " is missing");
        }
        return found.get(occurrence - 1).line;
    }

    static void requireOrder(String log, int expected, boolean indexed) {
        List<Marker> opens = markers(log, OPEN);
        List<Marker> benches = markers(log, BENCH);
        if (opens.size() != expected || benches.size() != expected) {
            throw new IllegalStateException("The benchmark window count does not match the request");
        }
        int previousClose = -1;
        for (int index = 0; index < expected; index++) {
            Marker open = opens.get(index);
            Marker bench = benches.get(index);
            int window = index + 1;
            if (indexed) {
                if (open.index != window || bench.index != window) {
                    throw new IllegalStateException("Benchmark window index is out of order");
                }
            } else if (open.index != 0 || bench.index != 0) {
                throw new IllegalStateException("A formal benchmark window must not carry an index");
            }
            if (open.position > bench.position || open.position < previousClose) {
                throw new IllegalStateException("Benchmark windows are out of order");
            }
            previousClose = bench.position;
        }
        if (expected > 0) {
            List<Marker> shutdowns = markers(log, SHUTDOWN);
            if (shutdowns.isEmpty() || shutdowns.get(0).position < previousClose) {
                throw new IllegalStateException("The benchmark window did not close before shutdown");
            }
        }
    }

    private static List<Marker> markers(String log, String type) {
        List<Marker> found = new ArrayList<>();
        if (log == null || log.isEmpty()) {
            return found;
        }
        int position = 0;
        int from = 0;
        while (from <= log.length()) {
            int end = log.indexOf('\n', from);
            String line = end < 0 ? log.substring(from) : log.substring(from, end);
            Marker marker = parse(line, position);
            if (marker != null && marker.type.equals(type)) {
                found.add(marker);
            }
            if (end < 0) {
                break;
            }
            position++;
            from = end + 1;
        }
        return found;
    }

    private static Marker parse(String raw, int position) {
        String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
        Matcher matcher = LOGGER_LINE.matcher(line.trim());
        if (!matcher.matches()) {
            return null;
        }
        String message = matcher.group(1);
        if (message.equals(SHUTDOWN)) {
            return new Marker(SHUTDOWN, 0, position, line.trim());
        }
        if (message.startsWith(REJECTED)) {
            return new Marker(REJECTED, 0, position, line.trim());
        }
        if (message.startsWith(OPEN + " ") || message.equals(OPEN)) {
            if (!message.contains(" warmupSeconds=") || !message.contains(" measureSeconds=")) {
                return null;
            }
            return new Marker(OPEN, index(message), position, line.trim());
        }
        if (message.startsWith(BENCH + " ")) {
            if (!message.contains(" elapsedMs=")
                    || !message.contains(" count=")
                    || !message.contains(" wallMs=")
                    || !message.contains(" nominalMs=")) {
                return null;
            }
            return new Marker(BENCH, index(message), position, line.trim());
        }
        return null;
    }

    private static int index(String message) {
        int at = message.indexOf(" index=");
        if (at < 0) {
            return 0;
        }
        int start = at + " index=".length();
        int end = start;
        while (end < message.length() && Character.isDigit(message.charAt(end))) {
            end++;
        }
        if (end == start) {
            return -1;
        }
        try {
            return Integer.parseInt(message.substring(start, end));
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    private static final class Marker {
        final String type;
        final int index;
        final int position;
        final String line;

        private Marker(String type, int index, int position, String line) {
            this.type = type;
            this.index = index;
            this.position = position;
            this.line = line;
        }
    }
}
