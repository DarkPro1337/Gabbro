package org.gabbromc.gabbro.harness;

import org.gabbromc.gabbro.DurationLimits;

/** Parses explicit benchmark properties. A missing property uses its default. A malformed one is rejected. */
public final class BenchmarkConfig {
    public static final int MAX_RUNS = 100;

    private BenchmarkConfig() {
    }

    public static String resolve(
            String warmupRaw,
            String warmupSupplied,
            String measureRaw,
            String measureSupplied,
            String runsRaw,
            String runsSupplied,
            String scenarioRaw,
            String scenarioSupplied,
            String jfrRaw,
            String jfrSupplied) {
        long warmupSeconds = seconds(warmupRaw, warmupSupplied, "gabbro.bench.warmup", 60, 0, DurationLimits.MAX_SECONDS);
        long measureSeconds = seconds(measureRaw, measureSupplied, "gabbro.bench.measure", 120, 1, DurationLimits.MAX_SECONDS);
        int runs = runs(runsRaw, runsSupplied);
        String scenario = scenario(scenarioRaw, scenarioSupplied);
        boolean jfr = jfr(jfrRaw, jfrSupplied);
        DurationLimits.requireNanosSum(warmupSeconds, measureSeconds);
        return "warmupSeconds=" + warmupSeconds + "\n"
                + "measureSeconds=" + measureSeconds + "\n"
                + "runs=" + runs + "\n"
                + "scenario=" + scenario + "\n"
                + "jfr=" + jfr + "\n";
    }

    public static int parseRunCount(String raw) {
        if (raw == null || !raw.trim().matches("[0-9]{1,9}")) {
            throw new IllegalArgumentException("gabbro.bench.runs must be an integer in range 1.." + MAX_RUNS);
        }
        int runs;
        try {
            runs = Integer.parseInt(raw.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("gabbro.bench.runs must be an integer in range 1.." + MAX_RUNS);
        }
        if (runs < 1 || runs > MAX_RUNS) {
            throw new IllegalArgumentException("gabbro.bench.runs must be an integer in range 1.." + MAX_RUNS);
        }
        return runs;
    }

    private static long seconds(String raw, String supplied, String name, long defaultSeconds, long minimum, long maximum) {
        if (supplied.equals("no")) {
            return defaultSeconds;
        }
        if (!supplied.equals("yes")) {
            throw new IllegalArgumentException(name + " presence must be yes or no");
        }
        return DurationLimits.parseSeconds(raw, name, minimum, maximum);
    }

    private static int runs(String raw, String supplied) {
        if (supplied.equals("no")) {
            return 3;
        }
        if (!supplied.equals("yes")) {
            throw new IllegalArgumentException("gabbro.bench.runs presence must be yes or no");
        }
        return parseRunCount(raw);
    }

    private static String scenario(String raw, String supplied) {
        String value = supplied.equals("no") ? "warm" : requiredText(raw, supplied, "gabbro.bench.scenario");
        if (!value.equals("warm") && !value.equals("cold") && !value.equals("both")) {
            throw new IllegalArgumentException("gabbro.bench.scenario must be warm, cold, or both");
        }
        return value;
    }

    private static boolean jfr(String raw, String supplied) {
        String value = supplied.equals("no") ? "false" : requiredText(raw, supplied, "gabbro.bench.jfr");
        if (value.equals("true")) {
            return true;
        }
        if (value.equals("false")) {
            return false;
        }
        throw new IllegalArgumentException("gabbro.bench.jfr must be true or false");
    }

    private static String requiredText(String raw, String supplied, String name) {
        if (!supplied.equals("yes")) {
            throw new IllegalArgumentException(name + " presence must be yes or no");
        }
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException(name + " is blank");
        }
        return raw.trim();
    }
}
