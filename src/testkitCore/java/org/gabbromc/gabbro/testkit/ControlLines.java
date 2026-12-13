package org.gabbromc.gabbro.testkit;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** One line of the loopback control protocol. Values are tokens, not free text. */
public final class ControlLines {
    public static final int MAX_LENGTH = 512;
    public static final Set<String> TYPES = Set.of(
            "HELLO",
            "PREPARE",
            "START",
            "STOP",
            "DISCONNECT",
            "READY",
            "PREPARED",
            "MOVING",
            "PROGRESS",
            "STOPPED",
            "COMPLETED",
            "FAILED",
            "EXITING",
            "REJECT");

    private ControlLines() {
    }

    public static String hello(String token, long pid) {
        requireToken(token);
        if (pid < 1L) {
            throw new IllegalArgumentException("client pid is missing");
        }
        return line("HELLO", Map.of("token", token, "pid", Long.toString(pid)));
    }

    public static String prepare(String workload) {
        WorkloadCatalog.require(workload);
        return line("PREPARE", Map.of("workload", workload));
    }

    public static String command(String type) {
        if (!type.equals("START") && !type.equals("STOP") && !type.equals("DISCONNECT") && !type.equals("REJECT")) {
            throw new IllegalArgumentException("control command is not " + type);
        }
        return type;
    }

    public static String status(String type, PlayerSample sample, long ticks, Map<String, String> extra) {
        if (!type.equals("READY")
                && !type.equals("PREPARED")
                && !type.equals("MOVING")
                && !type.equals("PROGRESS")
                && !type.equals("STOPPED")
                && !type.equals("COMPLETED")
                && !type.equals("FAILED")) {
            throw new IllegalArgumentException("status type is not a report");
        }
        Map<String, String> fields = new LinkedHashMap<>();
        if (extra != null) {
            fields.putAll(extra);
        }
        fields.put("x", number(sample.x));
        fields.put("y", number(sample.y));
        fields.put("z", number(sample.z));
        fields.put("dimension", Integer.toString(sample.dimension));
        fields.put("ticks", Long.toString(ticks));
        return line(type, fields);
    }

    public static String exiting() {
        return "EXITING";
    }

    public static Message parse(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("control line is missing");
        }
        String text = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
        if (text.isEmpty() || text.length() > MAX_LENGTH || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("control line is empty or too long");
        }
        String[] parts = text.split(" ");
        String type = parts[0];
        if (!TYPES.contains(type)) {
            throw new IllegalArgumentException("control line type is unknown");
        }
        Map<String, String> fields = new LinkedHashMap<>();
        for (int index = 1; index < parts.length; index++) {
            String part = parts[index];
            int split = part.indexOf('=');
            if (split <= 0 || split == part.length() - 1) {
                throw new IllegalArgumentException("control field is not key=value");
            }
            String key = part.substring(0, split);
            String value = part.substring(split + 1);
            if (!key.matches("[a-z][a-z0-9]{0,20}") || !value.matches("[A-Za-z0-9._:-]{1,80}")) {
                throw new IllegalArgumentException("control field is not a token");
            }
            if (fields.put(key, value) != null) {
                throw new IllegalArgumentException("control field is repeated");
            }
        }
        requireShape(type, fields);
        return new Message(type, Collections.unmodifiableMap(fields));
    }

    public static String number(double value) {
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("control number is not finite");
        }
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static void requireShape(String type, Map<String, String> fields) {
        switch (type) {
            case "HELLO" -> {
                requireToken(fields.get("token"));
                parseLong(fields.get("pid"), "pid");
            }
            case "PREPARE" -> WorkloadCatalog.require(fields.get("workload"));
            case "START", "STOP", "DISCONNECT", "REJECT", "EXITING" -> {
                if (!fields.isEmpty()) {
                    throw new IllegalArgumentException(type + " does not take fields");
                }
            }
            case "FAILED" -> {
                String reason = fields.get("reason");
                if (reason == null || !reason.matches("[a-z][a-z-]{0,30}")) {
                    throw new IllegalArgumentException("failure reason is missing");
                }
                requirePosition(fields);
            }
            default -> requirePosition(fields);
        }
    }

    private static void requirePosition(Map<String, String> fields) {
        parseDouble(fields.get("x"), "x");
        parseDouble(fields.get("y"), "y");
        parseDouble(fields.get("z"), "z");
        parseLong(fields.get("dimension"), "dimension");
        parseLong(fields.get("ticks"), "ticks");
    }

    public static void requireToken(String token) {
        if (token == null || !token.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new IllegalArgumentException("control token is not a session id");
        }
    }

    private static double parseDouble(String raw, String name) {
        if (raw == null) {
            throw new IllegalArgumentException("control field " + name + " is missing");
        }
        try {
            double value = Double.parseDouble(raw);
            if (!Double.isFinite(value)) {
                throw new NumberFormatException(name);
            }
            return value;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("control field " + name + " is not a number");
        }
    }

    private static long parseLong(String raw, String name) {
        if (raw == null || !raw.matches("-?[0-9]{1,18}")) {
            throw new IllegalArgumentException("control field " + name + " is not an integer");
        }
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("control field " + name + " is not an integer");
        }
    }

    private static String line(String type, Map<String, String> fields) {
        StringBuilder text = new StringBuilder(type);
        for (Map.Entry<String, String> field : fields.entrySet()) {
            text.append(' ').append(field.getKey()).append('=').append(field.getValue());
        }
        String rendered = text.toString();
        if (rendered.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("control line is too long");
        }
        return rendered;
    }

    public static final class Message {
        public final String type;
        public final Map<String, String> fields;

        Message(String type, Map<String, String> fields) {
            this.type = type;
            this.fields = fields;
        }

        public String field(String key) {
            return fields.get(key);
        }
    }
}
