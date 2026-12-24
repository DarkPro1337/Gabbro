package org.gabbromc.gabbro.harness;

import java.io.IOException;
import java.io.StringReader;
import java.util.Properties;
import org.gabbromc.gabbro.DurationLimits;

/**
 * Checks the property file written for one benchmark invocation.
 * A missing Git revision is {@code unavailable}. It is not recorded as zero.
 */
public final class SessionManifest {
    private static final String[] KEYS = {
        "status",
        "startedUtc",
        "gitRevision",
        "gitDirty",
        "upstreamSha256",
        "babricSha256",
        "jvmVersion",
        "jvmArguments",
        "warmupSeconds",
        "measureSeconds",
        "runs",
        "scenario",
        "jfr",
        "configs",
        "mode",
        "windows",
        "loadedChunkLookup",
        "observabilityLoop",
        "observabilityPhases",
        "observabilityPeriodic",
        "observabilityReportSeconds",
        "fixtureSetupMs",
        "seed",
        "viewDistance",
        "difficulty",
        "spawnMonsters",
        "fixture",
        "fixtureLevelDatSha256"
    };

    private SessionManifest() {
    }

    public static String render(String draft) {
        Properties properties = new Properties();
        try {
            properties.load(new StringReader(draft == null ? "" : draft));
        } catch (IOException exception) {
            throw new IllegalArgumentException("session manifest is not readable");
        }
        for (String key : KEYS) {
            if (properties.getProperty(key) == null || properties.getProperty(key).isBlank()) {
                throw new IllegalArgumentException("session manifest is missing " + key);
            }
        }
        String status = properties.getProperty("status").trim();
        if (!status.equals("incomplete") && !status.equals("complete") && !status.equals("failed")) {
            throw new IllegalArgumentException("session status is invalid");
        }
        String revision = properties.getProperty("gitRevision").trim();
        String dirty = properties.getProperty("gitDirty").trim();
        if (revision.equals("0") || revision.equals("n/a")) {
            throw new IllegalArgumentException("git revision must be a commit id or unavailable");
        }
        if (revision.equals("unavailable")) {
            if (!dirty.equals("unavailable")) {
                throw new IllegalArgumentException("dirty-tree status is unavailable when the revision is unavailable");
            }
        } else if (!revision.matches("[0-9a-fA-F]{7,64}")) {
            throw new IllegalArgumentException("git revision is not a commit id");
        }
        if (!dirty.equals("true") && !dirty.equals("false") && !dirty.equals("unavailable")) {
            throw new IllegalArgumentException("dirty-tree status must be true, false, or unavailable");
        }
        requireSha(properties.getProperty("upstreamSha256"), "upstreamSha256");
        requireSha(properties.getProperty("babricSha256"), "babricSha256");
        String scenario = properties.getProperty("scenario").trim();
        if (!scenario.equals("warm") && !scenario.equals("cold") && !scenario.equals("both")) {
            throw new IllegalArgumentException("scenario must be warm, cold, or both");
        }
        String jfr = properties.getProperty("jfr").trim();
        if (!jfr.equals("true") && !jfr.equals("false")) {
            throw new IllegalArgumentException("jfr must be true or false");
        }
        String loadedChunkLookup = properties.getProperty("loadedChunkLookup").trim();
        if (!loadedChunkLookup.equals("true") && !loadedChunkLookup.equals("false")) {
            throw new IllegalArgumentException("loadedChunkLookup must be true or false");
        }
        requireBoolean(properties.getProperty("observabilityLoop"), "observabilityLoop");
        requireBoolean(properties.getProperty("observabilityPhases"), "observabilityPhases");
        requireBoolean(properties.getProperty("observabilityPeriodic"), "observabilityPeriodic");
        DurationLimits.parseSeconds(
                properties.getProperty("observabilityReportSeconds").trim(),
                "observabilityReportSeconds",
                1,
                DurationLimits.MAX_SECONDS);
        String configs = properties.getProperty("configs").trim();
        BenchmarkConfig.parseConfigs(configs);
        String mode = properties.getProperty("mode").trim();
        String windows = properties.getProperty("windows").trim();
        String warmup = properties.getProperty("warmupSeconds").trim();
        String measure = properties.getProperty("measureSeconds").trim();
        if (mode.equals("formal")) {
            DurationLimits.parseSeconds(warmup, "warmupSeconds", 0, DurationLimits.MAX_SECONDS);
            DurationLimits.parseSeconds(measure, "measureSeconds", 1, DurationLimits.MAX_SECONDS);
            BenchmarkConfig.parseRunCount(properties.getProperty("runs"));
            if (!windows.equals("none")) {
                throw new IllegalArgumentException("a formal session has no interactive window list");
            }
        } else if (mode.equals("interactive")) {
            if (!warmup.equals("per-window") || !measure.equals("per-window")) {
                throw new IllegalArgumentException("interactive warmup and measure are recorded on each window");
            }
            BenchmarkConfig.parseWindows(windows);
            if (!configs.equals("gabbro")) {
                throw new IllegalArgumentException("an interactive session runs only gabbro");
            }
            if (!scenario.equals("warm") && !scenario.equals("cold")) {
                throw new IllegalArgumentException("an interactive session uses one scenario");
            }
            if (BenchmarkConfig.parseRunCount(properties.getProperty("runs")) != 1) {
                throw new IllegalArgumentException("an interactive session uses one JVM");
            }
        } else if (mode.equals("manual")) {
            if (!warmup.equals("unscheduled") || !measure.equals("unscheduled")) {
                throw new IllegalArgumentException("a manual session arms windows from the console");
            }
            if (!windows.equals("none")) {
                throw new IllegalArgumentException("a manual session does not schedule windows");
            }
            if (!configs.equals("gabbro")) {
                throw new IllegalArgumentException("a manual session runs only gabbro");
            }
            if (!scenario.equals("warm") && !scenario.equals("cold")) {
                throw new IllegalArgumentException("a manual session uses one scenario");
            }
            if (BenchmarkConfig.parseRunCount(properties.getProperty("runs")) != 1) {
                throw new IllegalArgumentException("a manual session uses one JVM");
            }
            if (!jfr.equals("false")) {
                throw new IllegalArgumentException("a manual session does not start a launch-time recording");
            }
        } else {
            throw new IllegalArgumentException("session mode must be formal, interactive, or manual");
        }
        parseNonNegative(properties.getProperty("fixtureSetupMs").trim(), "fixtureSetupMs");
        String fixture = properties.getProperty("fixture").trim();
        String fixtureHash = properties.getProperty("fixtureLevelDatSha256").trim();
        if (fixture.equals("not-used") || fixture.equals("pending") || fixture.equals("failed")) {
            if (!fixtureHash.equals("unavailable")) {
                throw new IllegalArgumentException("fixture hash is unavailable until a fixture is published");
            }
        } else if (!fixture.matches("[A-Za-z0-9._-]{1,80}") || !fixtureHash.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException("published fixture identity is invalid");
        }
        if (!properties.getProperty("startedUtc").trim().matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9:.]+Z")) {
            throw new IllegalArgumentException("startedUtc is not a UTC timestamp");
        }
        return draft.endsWith("\n") ? draft : draft + "\n";
    }

    private static void parseNonNegative(String raw, String name) {
        if (!raw.matches("[0-9]{1,18}")) {
            throw new IllegalArgumentException(name + " must be a non-negative integer");
        }
        try {
            if (Long.parseLong(raw) < 0) {
                throw new IllegalArgumentException(name + " must be a non-negative integer");
            }
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " must be a non-negative integer");
        }
    }

    private static void requireBoolean(String value, String name) {
        String trimmed = value.trim();
        if (!trimmed.equals("true") && !trimmed.equals("false")) {
            throw new IllegalArgumentException(name + " must be true or false");
        }
    }

    private static void requireSha(String value, String name) {
        String trimmed = value.trim();
        if (trimmed.equals("unavailable")) {
            return;
        }
        if (!trimmed.matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException(name + " must be a SHA-256 or unavailable");
        }
    }
}
