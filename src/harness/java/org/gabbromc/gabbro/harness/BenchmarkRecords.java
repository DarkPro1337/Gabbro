package org.gabbromc.gabbro.harness;

import java.io.IOException;
import java.io.StringReader;
import java.util.Properties;
import org.gabbromc.gabbro.DurationLimits;

/**
 * Checks a per-run benchmark property file. MSPT fields are {@code n/a} when the run has no
 * Gabbro window. They are not stored as zero. GC fields are {@code unavailable} when the log
 * is missing or unreadable.
 */
public final class BenchmarkRecords {
    private static final String[] KEYS = {
        "config",
        "scenario",
        "run",
        "windowIndex",
        "setupMs",
        "startupMs",
        "warmupMs",
        "measurementMs",
        "shutdownMs",
        "processingMs",
        "runtimeSetupMs",
        "worldCopyMs",
        "readyMs",
        "warmupSeconds",
        "measureSeconds",
        "jfr",
        "loadedChunkLookup",
        "doneNs",
        "gcPauses",
        "gcPauseMs",
        "gcMaxPauseMs",
        "elapsedMs",
        "count",
        "meanMspt",
        "p50",
        "p95",
        "p99",
        "max",
        "over50ms",
        "tps",
        "window",
        "meanIntervalMs",
        "intervalMinusMeanMs",
        "wallMs",
        "nominalMs",
        "overshootMs",
        "lastReturnMs",
        "effectiveTps"
    };

    private BenchmarkRecords() {
    }

    public static void requireResult(String text) {
        Properties properties = new Properties();
        try {
            properties.load(new StringReader(text == null ? "" : text));
        } catch (IOException exception) {
            throw new IllegalArgumentException("benchmark result is not readable");
        }
        for (String key : KEYS) {
            if (properties.getProperty(key) == null) {
                throw new IllegalArgumentException("benchmark result is missing " + key);
            }
        }
        String config = required(properties, "config");
        if (!config.equals("original") && !config.equals("babric") && !config.equals("gabbro")) {
            throw new IllegalArgumentException("config is not a benchmark configuration");
        }
        String scenario = required(properties, "scenario");
        if (!scenario.equals("warm") && !scenario.equals("cold")) {
            throw new IllegalArgumentException("scenario must be warm or cold");
        }
        parseLong(required(properties, "run"), "run", 1, Integer.MAX_VALUE);
        parseLong(required(properties, "windowIndex"), "windowIndex", 1, Integer.MAX_VALUE);
        long setupMs = parseLong(required(properties, "setupMs"), "setupMs", 0, Long.MAX_VALUE);
        long startupMs = parseLong(required(properties, "startupMs"), "startupMs", 0, Long.MAX_VALUE);
        parseLong(required(properties, "warmupMs"), "warmupMs", 0, Long.MAX_VALUE);
        parseLong(required(properties, "measurementMs"), "measurementMs", 0, Long.MAX_VALUE);
        parseLong(required(properties, "shutdownMs"), "shutdownMs", 0, Long.MAX_VALUE);
        parseLong(required(properties, "processingMs"), "processingMs", 0, Long.MAX_VALUE);
        long runtimeSetupMs = parseLong(required(properties, "runtimeSetupMs"), "runtimeSetupMs", 0, Long.MAX_VALUE);
        long worldCopyMs = parseLong(required(properties, "worldCopyMs"), "worldCopyMs", 0, Long.MAX_VALUE);
        long readyMs = parseLong(required(properties, "readyMs"), "readyMs", 0, Long.MAX_VALUE);
        if (startupMs != readyMs) {
            throw new IllegalArgumentException("startupMs and readyMs record different spans");
        }
        long setupParts;
        try {
            setupParts = Math.addExact(runtimeSetupMs, worldCopyMs);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("setup breakdown exceeds setupMs");
        }
        if (setupParts > setupMs + 5L) {
            throw new IllegalArgumentException("setup breakdown exceeds setupMs");
        }
        requireDone(required(properties, "doneNs"));
        requireGc(
                required(properties, "gcPauses"),
                required(properties, "gcPauseMs"),
                required(properties, "gcMaxPauseMs"));
        String jfr = required(properties, "jfr");
        if (!jfr.equals("true") && !jfr.equals("false")) {
            throw new IllegalArgumentException("jfr must be true or false");
        }
        String loadedChunkLookup = required(properties, "loadedChunkLookup");
        if (!loadedChunkLookup.equals("true") && !loadedChunkLookup.equals("false")) {
            throw new IllegalArgumentException("loadedChunkLookup must be true or false");
        }
        DurationLimits.parseSeconds(required(properties, "warmupSeconds"), "warmupSeconds", 0, DurationLimits.MAX_SECONDS);
        long measureSeconds = DurationLimits.parseSeconds(
                required(properties, "measureSeconds"), "measureSeconds", 1, DurationLimits.MAX_SECONDS);
        if (config.equals("gabbro")) {
            requireInstrumented(properties, measureSeconds);
        } else {
            requireUnavailableTicks(properties);
        }
    }

    private static void requireInstrumented(Properties properties, long measureSeconds) {
        long count = parseLong(required(properties, "count"), "count", 1, Long.MAX_VALUE);
        long window = parseLong(required(properties, "window"), "window", 1, 4096);
        if (window > count) {
            throw new IllegalArgumentException("percentile window is larger than the tick count");
        }
        long overBudget = parseLong(required(properties, "over50ms"), "over50ms", 0, count);
        if (overBudget > count) {
            throw new IllegalArgumentException("over50ms is larger than the tick count");
        }
        double mean = parseMillis(required(properties, "meanMspt"), "meanMspt");
        double p50 = parseMillis(required(properties, "p50"), "p50");
        double p95 = parseMillis(required(properties, "p95"), "p95");
        double p99 = parseMillis(required(properties, "p99"), "p99");
        double max = parseMillis(required(properties, "max"), "max");
        if (p50 - 0.001 > p95 || p95 - 0.001 > p99 || p99 - 0.001 > max || mean - 0.001 > max) {
            throw new IllegalArgumentException("tick percentiles are unordered");
        }
        long elapsed = parseLong(required(properties, "elapsedMs"), "elapsedMs", 0, Long.MAX_VALUE);
        long lastReturn = parseLong(required(properties, "lastReturnMs"), "lastReturnMs", 0, Long.MAX_VALUE);
        if (elapsed != lastReturn) {
            throw new IllegalArgumentException("elapsedMs and lastReturnMs record different spans");
        }
        long wall = parseLong(required(properties, "wallMs"), "wallMs", 0, Long.MAX_VALUE);
        if (wall < elapsed) {
            throw new IllegalArgumentException("wall-clock duration is shorter than the active sample span");
        }
        long nominal = parseLong(required(properties, "nominalMs"), "nominalMs", 0, Long.MAX_VALUE);
        if (nominal != measureSeconds * 1000L) {
            throw new IllegalArgumentException("nominalMs does not match measureSeconds");
        }
        long overshoot = parseLong(required(properties, "overshootMs"), "overshootMs", 0, Long.MAX_VALUE);
        long expected = wall - nominal;
        if (overshoot < expected - 1 || overshoot > expected) {
            throw new IllegalArgumentException("deadline overshoot does not match wallMs and nominalMs");
        }
        requireRate(required(properties, "tps"), "tps", true);
        requireInterval(required(properties, "meanIntervalMs"), true);
        requireInterval(required(properties, "intervalMinusMeanMs"), false);
        if (wall == 0) {
            if (!required(properties, "effectiveTps").equals("n/a")) {
                throw new IllegalArgumentException("effectiveTps is undefined when wallMs is 0");
            }
            return;
        }
        requireRate(required(properties, "effectiveTps"), "effectiveTps", false);
        double effective = parseMillis(required(properties, "effectiveTps"), "effectiveTps");
        double fromMillis = count / (wall / 1000.0);
        if (Math.abs(effective - fromMillis) > 0.05) {
            throw new IllegalArgumentException("effectiveTps does not match count and wallMs");
        }
    }

    private static void requireUnavailableTicks(Properties properties) {
        String[] keys = {
            "elapsedMs",
            "count",
            "meanMspt",
            "p50",
            "p95",
            "p99",
            "max",
            "over50ms",
            "tps",
            "window",
            "meanIntervalMs",
            "intervalMinusMeanMs",
            "wallMs",
            "nominalMs",
            "overshootMs",
            "lastReturnMs",
            "effectiveTps"
        };
        for (String key : keys) {
            if (!required(properties, key).equals("n/a")) {
                throw new IllegalArgumentException(key + " is unavailable on a run without a Gabbro window");
            }
        }
    }

    private static void requireGc(String pauses, String total, String max) {
        if (pauses.equals("unavailable") || total.equals("unavailable") || max.equals("unavailable")) {
            if (!pauses.equals("unavailable") || !total.equals("unavailable") || !max.equals("unavailable")) {
                throw new IllegalArgumentException("GC telemetry must be entirely unavailable or entirely numeric");
            }
            return;
        }
        long count = parseLong(pauses, "gcPauses", 0, Long.MAX_VALUE);
        double totalMs = parseMillis(total, "gcPauseMs");
        double maxMs = parseMillis(max, "gcMaxPauseMs");
        if (count == 0) {
            if (totalMs != 0.0 || maxMs != 0.0) {
                throw new IllegalArgumentException("a log with no pauses must report zero pause time");
            }
            return;
        }
        if (totalMs <= 0.0 || maxMs <= 0.0 || maxMs - 1.0e-6 > totalMs) {
            throw new IllegalArgumentException("GC pause totals are inconsistent");
        }
    }

    private static void requireDone(String value) {
        if (value.equals("n/a")) {
            return;
        }
        if (!value.matches("[0-9]+")) {
            throw new IllegalArgumentException("doneNs must be n/a or a non-negative integer");
        }
    }

    private static void requireRate(String value, String name, boolean allowUnavailable) {
        if (allowUnavailable && value.equals("n/a")) {
            return;
        }
        double rate = parseMillis(value, name);
        if (rate <= 0.0) {
            throw new IllegalArgumentException(name + " must be positive when the wall span is positive");
        }
    }

    private static void requireInterval(String value, boolean positive) {
        if (value.equals("n/a")) {
            return;
        }
        double parsed;
        try {
            parsed = Double.parseDouble(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("interval statistic is not usable");
        }
        if (!Double.isFinite(parsed) || (positive && parsed <= 0.0)) {
            throw new IllegalArgumentException("interval statistic is not usable");
        }
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("benchmark result is missing " + key);
        }
        return value.trim();
    }

    private static long parseLong(String raw, String name, long minimum, long maximum) {
        if (!raw.matches("[0-9]+") || raw.length() > 18) {
            throw new IllegalArgumentException(name + " must be an integer in range");
        }
        long value;
        try {
            value = Long.parseLong(raw);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " must be an integer in range");
        }
        if (value < minimum || value > maximum) {
            throw new IllegalArgumentException(name + " must be an integer in range");
        }
        return value;
    }

    private static double parseMillis(String raw, String name) {
        double value;
        try {
            value = Double.parseDouble(raw);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " is not a number");
        }
        if (!Double.isFinite(value) || value < 0.0) {
            throw new IllegalArgumentException(name + " is outside its range");
        }
        return value;
    }
}
