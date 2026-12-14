package org.gabbromc.gabbro.testkit;

/**
 * Reads optimization markers when a server log contains them.
 * This branch does not implement loaded-chunk lookup. A missing marker stays unavailable.
 * A requested flag that disagrees with a marker is rejected.
 */
public final class OptimizationEvidence {
    public static final String ID = "loaded-chunk-lookup";
    public static final String PROPERTY = "gabbro.optimization.loaded-chunk-lookup";
    private static final String ENABLED = "GABBRO_OPTIMIZATION id=" + ID + " enabled=";
    private static final String APPLIED = "GABBRO_OPTIMIZATION id=" + ID + " applied=true";

    private OptimizationEvidence() {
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
     * @param requested {@code true}, {@code false}, or {@code absent}
     * @param workloadProperties profile {@code workload.properties} text, or empty when there is no profile
     */
    public static Result read(String log, String requested, String workloadProperties) {
        if (!"true".equals(requested) && !"false".equals(requested) && !"absent".equals(requested)) {
            throw new IllegalArgumentException("requested optimization flag is not true, false, or absent");
        }
        String text = log == null ? "" : log;
        int enabledAt = text.indexOf(ENABLED);
        if (enabledAt < 0) {
            if ("true".equals(requested)) {
                return new Result("unavailable", "requested loaded-chunk lookup was not reported by the server");
            }
            if (workloadDisagrees(workloadProperties, "false") && "false".equals(requested)) {
                return new Result("unavailable", "workload.properties disagrees with the requested flag");
            }
            return new Result("unavailable", "");
        }
        int initializedAt = text.indexOf("GABBRO_INITIALIZED");
        int doneAt = text.indexOf("Done (");
        if (initializedAt < 0 || doneAt < 0 || enabledAt < initializedAt || enabledAt > doneAt) {
            return new Result("unavailable", "loaded-chunk lookup flag was not logged before the server was ready");
        }
        String effective;
        if (text.startsWith("true", enabledAt + ENABLED.length())) {
            effective = "true";
        } else if (text.startsWith("false", enabledAt + ENABLED.length())) {
            effective = "false";
        } else {
            return new Result("unavailable", "loaded-chunk lookup flag is not true or false");
        }
        String expected = "absent".equals(requested) ? "false" : requested;
        if (!effective.equals(expected)) {
            return new Result(effective, "effective flag " + effective + " does not match requested " + expected);
        }
        int applied = text.indexOf(APPLIED);
        boolean appliedBeforeReady = applied >= initializedAt && applied <= doneAt;
        if ("true".equals(effective) && !appliedBeforeReady) {
            return new Result(effective, "loaded-chunk lookup was enabled without applied=true");
        }
        if ("false".equals(effective) && applied >= 0) {
            return new Result(effective, "loaded-chunk lookup was disabled but applied=true was logged");
        }
        if (workloadDisagrees(workloadProperties, effective)) {
            return new Result(effective, "workload.properties disagrees with the server flag");
        }
        return new Result(effective, "");
    }

    private static boolean workloadDisagrees(String workloadProperties, String effective) {
        if (workloadProperties == null || workloadProperties.isBlank()) {
            return false;
        }
        String marker = "loadedChunkLookup=";
        int at = workloadProperties.indexOf(marker);
        if (at < 0) {
            return false;
        }
        return !workloadProperties.startsWith(effective, at + marker.length());
    }

    public static final class Result {
        public final String state;
        public final String problem;

        Result(String state, String problem) {
            this.state = state;
            this.problem = problem == null ? "" : problem;
        }

        public boolean ok() {
            return problem.isEmpty();
        }
    }
}
