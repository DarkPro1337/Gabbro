package org.gabbromc.gabbro.harness;

import java.util.ArrayList;
import java.util.List;
import org.gabbromc.gabbro.DurationLimits;

/** Parses explicit benchmark properties. A missing property uses its default. A malformed one is rejected. */
public final class BenchmarkConfig {
    public static final int MAX_RUNS = 100;
    public static final int MAX_WINDOWS = 20;
    public static final String FULL_MATRIX = "original,babric,gabbro";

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
        return resolve(
                warmupRaw,
                warmupSupplied,
                measureRaw,
                measureSupplied,
                runsRaw,
                runsSupplied,
                scenarioRaw,
                scenarioSupplied,
                jfrRaw,
                jfrSupplied,
                "",
                "no",
                "",
                "no");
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
            String jfrSupplied,
            String configsRaw,
            String configsSupplied,
            String windowsRaw,
            String windowsSupplied) {
        return resolve(
                warmupRaw,
                warmupSupplied,
                measureRaw,
                measureSupplied,
                runsRaw,
                runsSupplied,
                scenarioRaw,
                scenarioSupplied,
                jfrRaw,
                jfrSupplied,
                configsRaw,
                configsSupplied,
                windowsRaw,
                windowsSupplied,
                "false",
                "no");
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
            String jfrSupplied,
            String configsRaw,
            String configsSupplied,
            String windowsRaw,
            String windowsSupplied,
            String manualRaw,
            String manualSupplied) {
        boolean manual = manual(manualRaw, manualSupplied);
        long warmupSeconds = seconds(warmupRaw, warmupSupplied, "gabbro.bench.warmup", 60, 0, DurationLimits.MAX_SECONDS);
        long measureSeconds = seconds(measureRaw, measureSupplied, "gabbro.bench.measure", 120, 1, DurationLimits.MAX_SECONDS);
        int runs = runs(runsRaw, runsSupplied);
        String scenario = scenario(scenarioRaw, scenarioSupplied);
        boolean jfr = jfr(jfrRaw, jfrSupplied);
        String configs = configs(configsRaw, configsSupplied);
        String windows = windows(
                windowsRaw,
                windowsSupplied,
                runs,
                configs,
                scenario,
                warmupSupplied.equals("yes"),
                measureSupplied.equals("yes"));
        DurationLimits.requireNanosSum(warmupSeconds, measureSeconds);
        if (manual) {
            if (!windows.equals("none")) {
                throw new IllegalArgumentException("a manual session does not schedule gabbro.bench.windows");
            }
            if (jfr) {
                throw new IllegalArgumentException("a manual session starts JFR with jcmd, not gabbro.bench.jfr");
            }
            if (!configs.equals("gabbro")) {
                throw new IllegalArgumentException("a manual session runs only gabbro");
            }
            if (runs != 1) {
                throw new IllegalArgumentException("a manual session uses one JVM, so gabbro.bench.runs must be 1");
            }
            if (!scenario.equals("warm") && !scenario.equals("cold")) {
                throw new IllegalArgumentException("a manual session uses one scenario, warm or cold");
            }
            if (warmupSupplied.equals("yes") || measureSupplied.equals("yes")) {
                throw new IllegalArgumentException("a manual session arms windows from the console");
            }
            warmupSeconds = 0;
            measureSeconds = 0;
        }
        String mode = manual ? "manual" : windows.equals("none") ? "formal" : "interactive";
        return "warmupSeconds=" + warmupSeconds + "\n"
                + "measureSeconds=" + measureSeconds + "\n"
                + "runs=" + runs + "\n"
                + "scenario=" + scenario + "\n"
                + "jfr=" + jfr + "\n"
                + "configs=" + configs + "\n"
                + "mode=" + mode + "\n"
                + "windows=" + windows + "\n"
                + "manual=" + manual + "\n";
    }

    private static boolean manual(String raw, String supplied) {
        if (supplied.equals("no")) {
            return false;
        }
        if (!supplied.equals("yes")) {
            throw new IllegalArgumentException("gabbro.bench.manual presence must be yes or no");
        }
        if ("true".equals(raw)) {
            return true;
        }
        if ("false".equals(raw)) {
            return false;
        }
        throw new IllegalArgumentException("gabbro.bench.manual must be true or false");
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

    public static List<String> parseConfigs(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("gabbro.bench.configs is blank");
        }
        List<String> configs = new ArrayList<>();
        for (String part : text.split(",")) {
            String token = part.trim();
            if (!token.equals("original") && !token.equals("babric") && !token.equals("gabbro")) {
                throw new IllegalArgumentException("gabbro.bench.configs must list original, babric, or gabbro");
            }
            if (configs.contains(token)) {
                throw new IllegalArgumentException("gabbro.bench.configs lists " + token + " more than once");
            }
            configs.add(token);
        }
        if (configs.isEmpty()) {
            throw new IllegalArgumentException("gabbro.bench.configs is blank");
        }
        return configs;
    }

    public static List<long[]> parseWindows(String text) {
        if (text == null || text.isBlank() || text.equals("none")) {
            throw new IllegalArgumentException("gabbro.bench.windows is blank");
        }
        String[] parts = text.split(",");
        if (parts.length > MAX_WINDOWS) {
            throw new IllegalArgumentException("gabbro.bench.windows accepts at most " + MAX_WINDOWS + " windows");
        }
        List<long[]> windows = new ArrayList<>();
        for (String part : parts) {
            String token = part.trim();
            int colon = token.indexOf(':');
            if (colon <= 0 || colon != token.lastIndexOf(':')) {
                throw new IllegalArgumentException("gabbro.bench.windows entries must be warmup:measure");
            }
            long warmupSeconds = DurationLimits.parseSeconds(
                    token.substring(0, colon), "gabbro.bench.windows warmup", 0, DurationLimits.MAX_SECONDS);
            long measureSeconds = DurationLimits.parseSeconds(
                    token.substring(colon + 1), "gabbro.bench.windows measure", 1, DurationLimits.MAX_SECONDS);
            DurationLimits.requireNanosSum(warmupSeconds, measureSeconds);
            windows.add(new long[] {warmupSeconds, measureSeconds});
        }
        if (windows.isEmpty()) {
            throw new IllegalArgumentException("gabbro.bench.windows is blank");
        }
        return windows;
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

    private static String configs(String raw, String supplied) {
        if (supplied.equals("no")) {
            return FULL_MATRIX;
        }
        if (!supplied.equals("yes")) {
            throw new IllegalArgumentException("gabbro.bench.configs presence must be yes or no");
        }
        return String.join(",", parseConfigs(raw));
    }

    private static String windows(
            String raw,
            String supplied,
            int runs,
            String configs,
            String scenario,
            boolean warmupSupplied,
            boolean measureSupplied) {
        if (supplied.equals("no")) {
            return "none";
        }
        if (!supplied.equals("yes")) {
            throw new IllegalArgumentException("gabbro.bench.windows presence must be yes or no");
        }
        if (warmupSupplied || measureSupplied) {
            throw new IllegalArgumentException(
                    "gabbro.bench.windows sets each window; omit gabbro.bench.warmup and gabbro.bench.measure");
        }
        if (runs != 1) {
            throw new IllegalArgumentException("gabbro.bench.windows uses one JVM, so gabbro.bench.runs must be 1");
        }
        if (!configs.equals("gabbro")) {
            throw new IllegalArgumentException("gabbro.bench.windows applies only when gabbro.bench.configs=gabbro");
        }
        if (!scenario.equals("warm") && !scenario.equals("cold")) {
            throw new IllegalArgumentException("gabbro.bench.windows uses one scenario, warm or cold");
        }
        StringBuilder normalized = new StringBuilder();
        for (long[] window : parseWindows(raw)) {
            if (normalized.length() > 0) {
                normalized.append(',');
            }
            normalized.append(window[0]).append(':').append(window[1]);
        }
        return normalized.toString();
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
