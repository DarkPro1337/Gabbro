package org.gabbromc.gabbro.harness;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Pure checks for smoke logs, the mod jar, and the Babric zip layout.
 * Version-string checks live in mod metadata. These methods do not hash the game JAR.
 */
public final class RunChecks {
    private static final Pattern TICK_STATS = Pattern.compile(
            "GABBRO_TICK_STATS count=(\\d+) meanMspt=([0-9.]+) p50=([0-9.]+) p95=([0-9.]+) "
                    + "p99=([0-9.]+) max=([0-9.]+) over50ms=(\\d+) tps=([0-9.]+|n/a) window=(\\d+)");

    private RunChecks() {
    }

    public static void requireRun(String exitCode, String log, String host, String port) {
        StringBuilder problems = new StringBuilder();
        if (!"0".equals(exitCode)) {
            problems.append("exit code ").append(exitCode).append(" is not success; ");
        }
        collectShutdownProblems(log, host, port, problems);
        if (problems.length() > 0) {
            throw new IllegalStateException(problems.toString().trim());
        }
    }

    /**
     * Differential server cases reuse the smoke shutdown checks. Original BTA uses
     * {@link #requireRun}. Gabbro also needs a normal {@code stopServer()} return.
     */
    public static void requireDifferentialRun(String exitCode, String log, String host, String port, boolean gabbro) {
        requireRun(exitCode, log, host, port);
        if (gabbro) {
            requireGabbroShutdown(log);
        }
    }

    public static void requireGabbroShutdown(String log) {
        if (log == null || log.isBlank()) {
            throw new IllegalStateException("server log is empty");
        }
        int beginAt = log.indexOf("GABBRO_SHUTDOWN_BEGIN");
        int stoppingAt = log.lastIndexOf("Stopping server");
        int savingAt = log.lastIndexOf("Saving chunks");
        int completeAt = log.indexOf("GABBRO_SHUTDOWN_COMPLETE");
        if (beginAt < 0 || completeAt < 0 || !(beginAt < stoppingAt && stoppingAt < savingAt && savingAt < completeAt)) {
            throw new IllegalStateException(
                    "Shutdown begin, save, and normal stopServer return were not in order");
        }
    }

    public static void requirePlainBabric(String exitCode, String log, String host, String port) {
        requireRun(exitCode, log, host, port);
        if (log.contains("GABBRO_INITIALIZED") || log.contains("GABBRO_SHUTDOWN") || log.contains("halplibe")) {
            throw new IllegalStateException("Plain Babric run loaded Gabbro or HalpLibe");
        }
        if (!log.contains("Loading Minecraft 8.0.1 with Fabric Loader 0.18.4-bta.11")) {
            throw new IllegalStateException("Babric did not report Minecraft 8.0.1 with Fabric Loader 0.18.4-bta.11");
        }
    }

    public static void requireGabbroRun(
            String exitCode,
            String log,
            String host,
            String port,
            String modVersion,
            String gameVersion,
            String requestedLoadedChunkLookup) {
        requireRun(exitCode, log, host, port);
        String initialized = "GABBRO_INITIALIZED version=" + modVersion + " bta=" + gameVersion;
        int initializedAt = log.indexOf(initialized);
        int doneAt = log.indexOf("Done (");
        if (initializedAt < 0 || initializedAt > doneAt) {
            throw new IllegalStateException("Missing " + initialized + " before the server became ready");
        }
        requireLoadedChunkLookup(log, initializedAt, doneAt, requestedLoadedChunkLookup);
        if (!log.contains("- gabbro " + modVersion)) {
            throw new IllegalStateException("Fabric did not load gabbro " + modVersion);
        }
        if (!log.contains("Preparing level \"baseline\"")) {
            throw new IllegalStateException("Server did not prepare world baseline");
        }
        if (!log.contains("Compatibility level set to JAVA_17")) {
            throw new IllegalStateException("Mixin did not report compatibility level JAVA_17");
        }
        requireGabbroShutdown(log);
        int savingAt = log.lastIndexOf("Saving chunks");
        int completeAt = log.indexOf("GABBRO_SHUTDOWN_COMPLETE");
        int readyGenerated = requireGenerationCount(log, "ready", initializedAt, doneAt);
        int shutdownGenerated = requireGenerationCount(log, "shutdown", savingAt, completeAt);
        if (shutdownGenerated < readyGenerated) {
            throw new IllegalStateException("Chunk generation count went backwards");
        }
        Matcher stats = TICK_STATS.matcher(log);
        if (!stats.find()) {
            throw new IllegalStateException("Tick stats were not logged");
        }
        long count = Long.parseLong(stats.group(1));
        double mean = Double.parseDouble(stats.group(2));
        double p50 = Double.parseDouble(stats.group(3));
        double p95 = Double.parseDouble(stats.group(4));
        double p99 = Double.parseDouble(stats.group(5));
        double max = Double.parseDouble(stats.group(6));
        long overBudget = Long.parseLong(stats.group(7));
        String ticksPerSecond = stats.group(8);
        int window = Integer.parseInt(stats.group(9));
        if (count < 20 || mean <= 0.0 || mean > 10_000.0 || max < mean) {
            throw new IllegalStateException("Tick duration stats are not usable");
        }
        if (p50 - 0.001 > p95 || p95 - 0.001 > p99 || p99 - 0.001 > max) {
            throw new IllegalStateException("Tick percentiles are unordered");
        }
        if (overBudget < 0 || overBudget > count || window <= 0 || window > count || window > 4096) {
            throw new IllegalStateException("Tick window stats are not usable");
        }
        if (!"n/a".equals(ticksPerSecond)) {
            double rate = Double.parseDouble(ticksPerSecond);
            if (rate <= 0.0 || rate > 100_000.0) {
                throw new IllegalStateException("Effective TPS is not usable");
            }
        }
    }

    public static void requireLoadedChunkLookup(String log, int initializedAt, int doneAt, String requested) {
        if (!"true".equals(requested) && !"false".equals(requested)) {
            throw new IllegalStateException("Requested loaded-chunk lookup flag is missing");
        }
        String effective = effectiveLoadedChunkLookup(log, initializedAt, doneAt);
        if (!effective.equals(requested)) {
            throw new IllegalStateException(
                    "Loaded-chunk lookup effective flag " + effective + " does not match requested " + requested);
        }
        boolean enabled = effective.equals("true");
        int applied = log.indexOf("GABBRO_OPTIMIZATION id=loaded-chunk-lookup applied=true");
        boolean appliedBeforeReady = applied >= initializedAt && applied <= doneAt;
        if (enabled && !appliedBeforeReady) {
            throw new IllegalStateException("Loaded-chunk lookup was enabled but the transformed provider did not load");
        }
        if (!enabled && applied >= 0) {
            throw new IllegalStateException("Loaded-chunk lookup was disabled but its transformation was applied");
        }
    }

    public static String effectiveLoadedChunkLookup(String log) {
        int initializedAt = log.indexOf("GABBRO_INITIALIZED");
        int doneAt = log.indexOf("Done (");
        return effectiveLoadedChunkLookup(log, initializedAt, doneAt);
    }

    private static String effectiveLoadedChunkLookup(String log, int initializedAt, int doneAt) {
        String marker = "GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=";
        int at = log.indexOf(marker);
        if (at < initializedAt || at < 0 || doneAt < 0 || at > doneAt) {
            throw new IllegalStateException("Missing loaded-chunk lookup flag state before the server became ready");
        }
        if (log.startsWith("true", at + marker.length())) {
            return "true";
        }
        if (log.startsWith("false", at + marker.length())) {
            return "false";
        }
        throw new IllegalStateException("Loaded-chunk lookup flag state is not true or false");
    }

    public static void requireWorkloadFlags(Path root, String requested) {
        if (root == null || !Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.getFileName().toString().equals("workload.properties")).toList()) {
                Properties properties = new Properties();
                try (InputStream input = Files.newInputStream(file)) {
                    properties.load(input);
                }
                String value = properties.getProperty("loadedChunkLookup");
                if (!requested.equals(value)) {
                    throw new IllegalStateException(
                            "workload.properties loadedChunkLookup=" + value
                                    + " does not match requested " + requested + " at " + file);
                }
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read profile workload flags", exception);
        }
    }

    private static int requireGenerationCount(String log, String phase, int from, int to) {
        String marker = "GABBRO_CHUNK_GENERATION phase=" + phase + " count=";
        int at = from < 0 ? -1 : log.indexOf(marker, from);
        if (at < 0 || (to >= 0 && at > to)) {
            throw new IllegalStateException("Missing chunk generation count for " + phase);
        }
        int start = at + marker.length();
        int end = start;
        while (end < log.length() && Character.isDigit(log.charAt(end))) {
            end++;
        }
        if (end == start) {
            throw new IllegalStateException("Chunk generation count for " + phase + " is missing");
        }
        try {
            return Integer.parseInt(log.substring(start, end));
        } catch (NumberFormatException exception) {
            throw new IllegalStateException("Chunk generation count for " + phase + " is not a number");
        }
    }

    /**
     * Enabled observability smoke: Gabbro lifecycle plus the requested config line, a periodic
     * summary, and no Mixin injection failure after packet-class initialization.
     */
    public static void requireObservabilityRun(
            String exitCode,
            String log,
            String host,
            String port,
            String modVersion,
            String gameVersion,
            String requestedLoadedChunkLookup,
            String expectedConfig) {
        requireGabbroRun(exitCode, log, host, port, modVersion, gameVersion, requestedLoadedChunkLookup);
        if (expectedConfig == null || expectedConfig.isBlank()) {
            throw new IllegalStateException("Expected observability config line is missing");
        }
        int initializedAt = log.indexOf("GABBRO_INITIALIZED");
        int doneAt = log.indexOf("Done (");
        int configAt = log.indexOf(expectedConfig);
        if (configAt < 0 || configAt < initializedAt || configAt > doneAt) {
            throw new IllegalStateException("Missing " + expectedConfig + " before the server became ready");
        }
        if (!log.contains("GABBRO_OBS_SUMMARY")) {
            throw new IllegalStateException("Enabled periodic observability did not write GABBRO_OBS_SUMMARY");
        }
        if (log.contains("InvalidInjectionException") || log.contains("Mixin apply failed")) {
            throw new IllegalStateException("Observability mixins failed to apply");
        }
    }

    public static void requireRetainedRegions(String retainedCount) {
        int retained;
        try {
            retained = Integer.parseInt(retainedCount);
        } catch (NumberFormatException exception) {
            throw new IllegalStateException("Region retention count is not a number");
        }
        if (retained < 1) {
            throw new IllegalStateException(
                    "Warm start kept no unchanged region file. This is a smoke heuristic, not proof of a correct save.");
        }
    }

    public static boolean isRuntimeEntry(String name) {
        String normalized = normalize(name);
        if (normalized == null || normalized.endsWith("/")) {
            return false;
        }
        if (normalized.equals("fabric-server-launch.jar")) {
            return true;
        }
        return normalized.startsWith("libraries/") && !normalized.contains("//");
    }

    public static void requireSafeZipEntry(String name) {
        if (normalize(name) == null) {
            throw new IllegalStateException("Unsafe zip entry " + name);
        }
    }

    public static void requireModEntry(String name, String embeddedZip) {
        String normalized = name == null ? "" : name.replace('\\', '/');
        boolean directory = normalized.endsWith("/");
        boolean tree = normalized.startsWith("org/gabbromc/") || normalized.startsWith("META-INF/");
        boolean parent = directory && ("org/gabbromc/".startsWith(normalized) || "META-INF/".startsWith(normalized));
        boolean allowed = normalized.equals("fabric.mod.json")
                || normalized.equals("gabbro.mixins.json")
                || tree
                || parent;
        boolean classOutsideGabbro = normalized.endsWith(".class") && !normalized.startsWith("org/gabbromc/");
        if (!allowed
                || normalized.contains(".jar")
                || normalized.startsWith("net/minecraft/")
                || normalized.contains("assets/")
                || classOutsideGabbro
                || Boolean.parseBoolean(embeddedZip)) {
            throw new IllegalStateException("Unexpected mod entry " + name);
        }
    }

    private static void collectShutdownProblems(String log, String host, String port, StringBuilder problems) {
        if (log == null || log.isBlank()) {
            problems.append("server log is empty; ");
            return;
        }
        String[] lines = log.split("\\R");
        for (String line : lines) {
            if (isFatal(line)) {
                problems.append("fatal line: ").append(line.trim()).append("; ");
            }
        }
        String bind = "Starting Minecraft server on " + host + ":" + port;
        int doneAt = log.indexOf("Done (");
        int stoppingAt = log.lastIndexOf("Stopping server");
        int savingAt = log.lastIndexOf("Saving chunks");
        if (!log.contains(bind)) {
            problems.append("missing loopback bind ").append(bind).append("; ");
        }
        if (doneAt < 0) {
            problems.append("missing ready line; ");
        }
        if (stoppingAt < 0 || savingAt < 0 || doneAt < 0 || !(doneAt < stoppingAt && stoppingAt < savingAt)) {
            problems.append("ready, Stopping server, and Saving chunks were not in order; ");
        }
        if (log.contains("Failed to save level data to disk!")) {
            problems.append("level data save failed; ");
        }
    }

    static boolean isFatal(String line) {
        if (line.contains("Caught throwable in shutdown sequence!")) {
            return true;
        }
        if (line.contains("Failed to save level data to disk!")) {
            return true;
        }
        if (line.contains("Unhandled exception while ticking dimension")) {
            return true;
        }
        if (line.contains("Unhandled exception while updating entities")) {
            return true;
        }
        if (line.contains("Unhandled exception while updating lighting")) {
            return true;
        }
        if (line.contains("FAILED TO BIND TO PORT")) {
            return true;
        }
        if (line.contains("Failed to start the minecraft server")) {
            return true;
        }
        if (line.contains("GABBRO_THREAD_MISMATCH")) {
            return true;
        }
        if (line.contains("InjectionError")
                || line.contains("InvalidInjectionException")
                || line.contains("Mixin apply failed")
                || line.contains("Injection validation failed")
                || line.contains("Critical injection failure")) {
            return true;
        }
        return line.contains("Unexpected exception") && !line.contains("while parsing console command");
    }

    private static String normalize(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String normalized = name.replace('\\', '/');
        if (normalized.startsWith("/")
                || normalized.equals("..")
                || normalized.startsWith("../")
                || normalized.contains("/../")
                || normalized.endsWith("/..")
                || normalized.indexOf(':') >= 0
                || normalized.contains("//")) {
            return null;
        }
        return normalized;
    }
}
