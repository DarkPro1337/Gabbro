package org.gabbromc.gabbro.harness.bench;

import java.util.Locale;
import org.gabbromc.gabbro.harness.GcLogSummary;

/**
 * Separates the whole server process from the measurement window.
 * An unprofiled cut uses harness offsets from process start and is labeled approximate.
 */
final class ClientGc {
    private ClientGc() {
    }

    static String summarize(String log, Long openOffsetMs, Long closeOffsetMs, String uptimeFrom, String uptimeTo) {
        StringBuilder text = new StringBuilder();
        if (log == null || log.isBlank()) {
            text.append("process scope=process availability=missing pauses=unavailable totalPauseMs=unavailable maxPauseMs=unavailable\n");
            text.append("window scope=measurement-window availability=missing pauses=unavailable totalPauseMs=unavailable maxPauseMs=unavailable\n");
            return text.toString();
        }
        append(text, "process", "process", "jvm-uptime", "whole-process", GcLogSummary.parse(log));
        if (isNumber(uptimeFrom) && isNumber(uptimeTo)) {
            double from = Double.parseDouble(uptimeFrom);
            double to = Double.parseDouble(uptimeTo);
            append(text, "window", "measurement-window", "jvm-uptime", "profile-boundaries", GcLogSummary.parse(log, from, to));
            return text.toString();
        }
        if (openOffsetMs != null && closeOffsetMs != null) {
            double[] cut = GcCuts.interactive(openOffsetMs, closeOffsetMs);
            append(
                    text,
                    "window",
                    "measurement-window",
                    "approximate-process-start",
                    "approximate",
                    GcLogSummary.parse(log, cut[0], cut[1]));
            return text.toString();
        }
        text.append("window scope=measurement-window availability=unavailable pauses=unavailable totalPauseMs=unavailable maxPauseMs=unavailable\n");
        return text.toString();
    }

    private static void append(StringBuilder text, String name, String scope, String clock, String label, GcLogSummary summary) {
        text.append(name)
                .append(" scope=").append(scope)
                .append(" clock=").append(clock)
                .append(" label=").append(label)
                .append(" pauses=").append(summary.pauses())
                .append(" totalPauseMs=").append(format(summary.totalPauseMs()))
                .append(" maxPauseMs=").append(format(summary.maxPauseMs()))
                .append('\n');
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static boolean isNumber(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        try {
            Double.parseDouble(raw);
            return true;
        } catch (NumberFormatException exception) {
            return false;
        }
    }
}
