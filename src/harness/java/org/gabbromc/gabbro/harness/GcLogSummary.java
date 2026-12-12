package org.gabbromc.gabbro.harness;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Totals from JDK unified GC logs. Pause lines are the only events counted. */
public final class GcLogSummary {
    private static final Pattern PAUSE_MS = Pattern.compile("(\\d+(?:\\.\\d+)?)ms");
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
        if (log == null || log.isBlank()) {
            return summary;
        }
        for (String line : log.split("\\R")) {
            if (!line.contains("Pause")) {
                continue;
            }
            double uptime = uptimeSeconds(line);
            if (Double.isNaN(uptime) || uptime < fromSeconds || uptime > toSeconds) {
                continue;
            }
            Matcher matcher = PAUSE_MS.matcher(line);
            double last = -1;
            while (matcher.find()) {
                last = Double.parseDouble(matcher.group(1));
            }
            if (last < 0) {
                continue;
            }
            summary.pauses++;
            summary.totalPauseMs += last;
            if (last > summary.maxPauseMs) {
                summary.maxPauseMs = last;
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

    public static String report(String log, String fromSeconds, String toSeconds) {
        GcLogSummary summary = parse(log, Double.parseDouble(fromSeconds), Double.parseDouble(toSeconds));
        return summary.pauses
                + " "
                + String.format(Locale.ROOT, "%.3f", summary.totalPauseMs)
                + " "
                + String.format(Locale.ROOT, "%.3f", summary.maxPauseMs);
    }
}
