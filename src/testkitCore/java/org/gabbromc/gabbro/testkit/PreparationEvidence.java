package org.gabbromc.gabbro.testkit;

import java.util.ArrayList;
import java.util.List;

/**
 * Practical preparation gate for paired measurements.
 * Both cells must finish preparation. Positions and dig counts are not required
 * to match. Connected-idle also requires that the settled Y did not change
 * during the idle hold.
 */
public final class PreparationEvidence {
    public static final double IDLE_Y_LIMIT = 0.05D;

    private PreparationEvidence() {
    }

    public static String problem(String progress, String workload) {
        if (progress == null || progress.isBlank()) {
            return "preparation-missing";
        }
        List<ControlLines.Message> messages = new ArrayList<>();
        for (String line : progress.split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            try {
                messages.add(ControlLines.parse(line));
            } catch (IllegalArgumentException exception) {
                return "progress-malformed";
            }
        }
        ControlLines.Message prepared = null;
        ControlLines.Message completed = null;
        for (ControlLines.Message message : messages) {
            if ("PREPARED".equals(message.type) && prepared == null) {
                prepared = message;
            }
            if ("COMPLETED".equals(message.type)) {
                completed = message;
            }
        }
        if (prepared == null) {
            return "preparation-missing";
        }
        if (prepared.field("y") == null || prepared.field("y").isBlank()) {
            return "preparation-evidence";
        }
        if ("connected-idle".equals(workload)) {
            if (completed == null || completed.field("y") == null) {
                return "preparation-evidence";
            }
            try {
                double preparedY = Double.parseDouble(prepared.field("y"));
                double completedY = Double.parseDouble(completed.field("y"));
                if (Math.abs(preparedY - completedY) >= IDLE_Y_LIMIT) {
                    return "preparation-unsettled";
                }
            } catch (NumberFormatException exception) {
                return "preparation-evidence";
            }
        }
        return "";
    }

    public static String propertiesProblem(String text) {
        if (text == null || text.isBlank()) {
            return "preparation-missing";
        }
        String prepared = null;
        String preparedY = null;
        for (String line : text.split("\\R")) {
            int split = line.indexOf('=');
            if (split <= 0) {
                continue;
            }
            String key = line.substring(0, split);
            String value = line.substring(split + 1);
            if ("prepared".equals(key)) {
                prepared = value;
            }
            if ("preparedY".equals(key)) {
                preparedY = value;
            }
        }
        if (!"true".equals(prepared) || preparedY == null || preparedY.isBlank() || "unavailable".equals(preparedY)) {
            return "preparation-evidence";
        }
        return "";
    }
}
