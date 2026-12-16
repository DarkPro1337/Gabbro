package org.gabbromc.gabbro.testkit;

import java.util.ArrayList;
import java.util.List;

/**
 * Extra {@code -D} flags for the benchmark server. The names are checked here.
 * This branch does not interpret optimization flags.
 */
public final class ServerProperties {
    public static final String REJECTED = "gabbro.diagnostic.loaded-chunk-consistency";
    public static final String REJECTED_SECTION_READ = "gabbro.diagnostic.section-block-read";

    private ServerProperties() {
    }

    public static List<String> jvmArguments(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        String[] parts = raw.split(",", -1);
        List<String> arguments = new ArrayList<>();
        for (String part : parts) {
            String entry = part.trim();
            if (entry.isEmpty()) {
                throw new IllegalArgumentException("server property list contains an empty entry");
            }
            int split = entry.indexOf('=');
            if (split <= 0 || split == entry.length() - 1) {
                throw new IllegalArgumentException("server property must be name=value");
            }
            String name = entry.substring(0, split);
            String value = entry.substring(split + 1);
            if (!name.matches("[A-Za-z][A-Za-z0-9._-]{0,79}") || !value.matches("[A-Za-z0-9._-]{1,80}")) {
                throw new IllegalArgumentException("server property is not a plain token: " + name);
            }
            if (name.equals(REJECTED) || name.equals(REJECTED_SECTION_READ)) {
                throw new IllegalArgumentException(name + " is not a benchmark property");
            }
            arguments.add("-D" + name + "=" + value);
        }
        return List.copyOf(arguments);
    }
}
