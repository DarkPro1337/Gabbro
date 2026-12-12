package org.gabbromc.gabbro.harness;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Totals from JDK unified GC logs. Only a completed {@code [gc]} pause line counts.
 * {@code [gc,start]} and {@code [gc,phases]} lines are not added to the parent pause.
 */
public final class GcLogSummary {
    private static final Pattern COMPLETED_PAUSE = Pattern.compile(
            "\\[gc\\s*\\].*\\bGC\\(\\d+\\) Pause\\b.*?(\\d+(?:\\.\\d+)?)ms\\s*$");
    private static final Pattern UPTIME = Pattern.compile("\\[(\\d+(?:\\.\\d+)?)s\\]");

    private int pauses;
    private double totalPauseMs;
    private double maxPauseMs;

    private GcLogSummary() {
    }

    public static GcLogSummary parse(String log) {
        return parse(log, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
    }

    public static GcLogSummary parse(String log, double fromSeconds, double toSeconds) {
        GcLogSummary summary = new GcLogSummary();
        if (log == null || log.isEmpty()) {
            return summary;
        }
        for (String line : log.split("\\R")) {
            Matcher pause = COMPLETED_PAUSE.matcher(line);
            if (!pause.find()) {
                continue;
            }
            double uptime = uptimeSeconds(line);
            if (Double.isNaN(uptime) || uptime < fromSeconds || uptime > toSeconds) {
                continue;
            }
            double duration = Double.parseDouble(pause.group(1));
            summary.pauses++;
            summary.totalPauseMs += duration;
            if (duration > summary.maxPauseMs) {
                summary.maxPauseMs = duration;
            }
        }
        return summary;
    }

    private static double uptimeSeconds(String line) {
        Matcher matcher = UPTIME.matcher(line);
        if (!matcher.find()) {
            return Double.NaN;
        }
        return Double.parseDouble(matcher.group(1));
    }

    public int pauses() {
        return pauses;
    }

    public double totalPauseMs() {
        return totalPauseMs;
    }

    public double maxPauseMs() {
        return maxPauseMs;
    }

    /**
     * @param availability {@code present}, {@code missing}, or {@code unreadable}
     * @return three tokens: pause count, total milliseconds, max milliseconds.
     *         Missing and unreadable logs are {@code unavailable}, not zero pauses.
     */
    public static String report(String availability, String log, String fromSeconds, String toSeconds) {
        if ("missing".equals(availability) || "unreadable".equals(availability)) {
            return "unavailable unavailable unavailable";
        }
        if (!"present".equals(availability)) {
            throw new IllegalArgumentException("GC log availability must be present, missing, or unreadable");
        }
        double from = parseBound(fromSeconds, "GC window start");
        double to = parseBound(toSeconds, "GC window end");
        GcLogSummary summary = parse(log, from, to);
        return summary.pauses
                + " "
                + String.format(Locale.ROOT, "%.3f", summary.totalPauseMs)
                + " "
                + String.format(Locale.ROOT, "%.3f", summary.maxPauseMs);
    }

    private static double parseBound(String raw, String name) {
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException | NullPointerException exception) {
            throw new IllegalArgumentException(name + " is not a number");
        }
    }
}
