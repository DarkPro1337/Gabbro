package org.gabbromc.gabbro.testkit;

/**
 * Checks the section-block-read startup lines when a benchmark asks for that flag.
 * An absent property leaves the existing acceptance path unchanged.
 */
public final class SectionBlockReadEvidence {
    public static final String PROPERTY = "gabbro.optimization.section-block-read";
    private static final String ENABLED = "GABBRO_OPTIMIZATION id=section-block-read enabled=";
    private static final String APPLIED = "GABBRO_OPTIMIZATION id=section-block-read applied=true";

    private SectionBlockReadEvidence() {
    }

    public static String requested(String serverProperties) {
        if (serverProperties == null || serverProperties.isBlank()) {
            return "absent";
        }
        String found = "absent";
        for (String part : serverProperties.split(",", -1)) {
            String entry = part.trim();
            int split = entry.indexOf('=');
            if (split <= 0) {
                continue;
            }
            if (PROPERTY.equals(entry.substring(0, split))) {
                found = entry.substring(split + 1);
            }
        }
        if (!found.equals("absent") && !found.equals("true") && !found.equals("false")) {
            throw new IllegalArgumentException(PROPERTY + " must be true or false");
        }
        return found;
    }

    /**
     * Empty when the property is absent or the log matches it.
     * A present request must match {@code enabled=} before ready, and {@code applied=true} only when enabled.
     */
    public static String problem(String log, String serverProperties) {
        String requested = requested(serverProperties);
        if ("absent".equals(requested)) {
            return "";
        }
        String text = log == null ? "" : log;
        int enabledAt = text.indexOf(ENABLED);
        int initializedAt = text.indexOf("GABBRO_INITIALIZED");
        int doneAt = text.indexOf("Done (");
        if (enabledAt < 0 || initializedAt < 0 || doneAt < 0 || enabledAt < initializedAt || enabledAt > doneAt) {
            return "section-block-read flag was not logged before the server was ready";
        }
        String effective;
        if (text.startsWith("true", enabledAt + ENABLED.length())) {
            effective = "true";
        } else if (text.startsWith("false", enabledAt + ENABLED.length())) {
            effective = "false";
        } else {
            return "section-block-read flag is not true or false";
        }
        if (!effective.equals(requested)) {
            return "section-block-read effective " + effective + " does not match requested " + requested;
        }
        int applied = text.indexOf(APPLIED);
        boolean appliedBeforeReady = applied >= initializedAt && applied <= doneAt;
        if ("true".equals(effective) && !appliedBeforeReady) {
            return "section-block-read was enabled without applied=true";
        }
        if ("false".equals(effective) && applied >= 0) {
            return "section-block-read was disabled but applied=true was logged";
        }
        return "";
    }
}
