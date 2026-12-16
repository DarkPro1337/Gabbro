package org.gabbromc.gabbro.harness.bench;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.gabbromc.gabbro.DurationLimits;
import org.gabbromc.gabbro.testkit.ServerProperties;
import org.gabbromc.gabbro.testkit.WorkloadCatalog;

/**
 * Ordered paired-matrix specification. Pair membership is the {@code pair} lines.
 * Chronological execution is the {@code order} lines. One is not inferred from the other.
 */
final class MatrixSpecification {
    final long warmupSeconds;
    final long measureSeconds;
    final boolean jfr;
    final Map<String, Configuration> configurations;
    final Map<String, WorkloadRule> workloads;
    final Map<String, Cell> cells;
    final Map<String, Pair> pairs;
    final List<String> order;

    private MatrixSpecification(
            long warmupSeconds,
            long measureSeconds,
            boolean jfr,
            Map<String, Configuration> configurations,
            Map<String, WorkloadRule> workloads,
            Map<String, Cell> cells,
            Map<String, Pair> pairs,
            List<String> order) {
        this.warmupSeconds = warmupSeconds;
        this.measureSeconds = measureSeconds;
        this.jfr = jfr;
        this.configurations = Map.copyOf(configurations);
        this.workloads = Map.copyOf(workloads);
        this.cells = Map.copyOf(cells);
        this.pairs = Map.copyOf(pairs);
        this.order = List.copyOf(order);
    }

    static MatrixSpecification parse(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("matrix specification is empty");
        }
        if (text.indexOf('\u0000') >= 0 || text.startsWith("\uFEFF")) {
            throw new IllegalArgumentException("matrix specification must be UTF-8 text without a BOM");
        }
        Map<String, String> header = new LinkedHashMap<>();
        Map<String, Configuration> configurations = new LinkedHashMap<>();
        Map<String, WorkloadRule> workloads = new LinkedHashMap<>();
        Map<String, Cell> cells = new LinkedHashMap<>();
        Map<String, Pair> pairs = new LinkedHashMap<>();
        List<String> order = new ArrayList<>();
        String mode = "root";
        String blockId = "";
        Map<String, String> block = new LinkedHashMap<>();
        String[] lines = text.split("\\R", -1);
        for (int index = 0; index < lines.length; index++) {
            String raw = lines[index];
            if (raw.indexOf('\t') >= 0) {
                throw new IllegalArgumentException("matrix specification line " + (index + 1) + " contains a tab");
            }
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.startsWith("configuration ")) {
                flush(mode, blockId, block, configurations, workloads);
                mode = "configuration";
                blockId = identifier(line.substring("configuration ".length()).trim(), "configuration");
                if (configurations.containsKey(blockId)) {
                    throw new IllegalArgumentException("duplicate configuration " + blockId);
                }
                block = new LinkedHashMap<>();
                continue;
            }
            if (line.startsWith("workload ")) {
                flush(mode, blockId, block, configurations, workloads);
                mode = "workload";
                blockId = identifier(line.substring("workload ".length()).trim(), "workload");
                WorkloadCatalog.require(blockId);
                if (workloads.containsKey(blockId)) {
                    throw new IllegalArgumentException("duplicate workload " + blockId);
                }
                block = new LinkedHashMap<>();
                continue;
            }
            if (line.startsWith("cell ") || line.startsWith("pair ") || line.startsWith("order ")) {
                flush(mode, blockId, block, configurations, workloads);
                mode = "root";
                blockId = "";
                block = new LinkedHashMap<>();
                if (line.startsWith("cell ")) {
                    cells.putAll(oneCell(line.substring("cell ".length()).trim(), cells.keySet()));
                } else if (line.startsWith("pair ")) {
                    pairs.putAll(onePair(line.substring("pair ".length()).trim(), pairs.keySet()));
                } else {
                    String cellId = identifier(line.substring("order ".length()).trim(), "order");
                    if (order.contains(cellId)) {
                        throw new IllegalArgumentException("order lists " + cellId + " more than once");
                    }
                    order.add(cellId);
                }
                continue;
            }
            int split = line.indexOf('=');
            if (split <= 0) {
                throw new IllegalArgumentException("matrix specification line " + (index + 1) + " is not a directive");
            }
            String key = line.substring(0, split).trim();
            String value = line.substring(split + 1).trim();
            if (key.isEmpty() || value.isEmpty()) {
                throw new IllegalArgumentException("matrix specification line " + (index + 1) + " is incomplete");
            }
            if ("root".equals(mode)) {
                if (!key.equals("format") && !key.equals("warmupSeconds") && !key.equals("measureSeconds") && !key.equals("jfr")) {
                    throw new IllegalArgumentException("unknown matrix field " + key);
                }
                if (header.put(key, value) != null) {
                    throw new IllegalArgumentException("duplicate matrix field " + key);
                }
                continue;
            }
            if (block.put(key, value) != null) {
                throw new IllegalArgumentException("duplicate " + key + " in " + mode + " " + blockId);
            }
        }
        flush(mode, blockId, block, configurations, workloads);
        return validate(header, configurations, workloads, cells, pairs, order);
    }

    private static void flush(
            String mode,
            String blockId,
            Map<String, String> block,
            Map<String, Configuration> configurations,
            Map<String, WorkloadRule> workloads) {
        if ("configuration".equals(mode)) {
            configurations.put(blockId, configuration(blockId, block));
        } else if ("workload".equals(mode)) {
            workloads.put(blockId, workload(blockId, block));
        }
    }

    private static Configuration configuration(String id, Map<String, String> block) {
        requireKeys(block, Set.of("serverProperties", "artifact"), "configuration " + id);
        String artifact = block.get("artifact");
        ArtifactReference.resolve(artifact, null);
        String properties = "none".equals(block.get("serverProperties")) ? "" : block.get("serverProperties");
        List<String> arguments = ServerProperties.jvmArguments(properties);
        List<String> names = new ArrayList<>();
        for (String argument : arguments) {
            String body = argument.substring(2);
            String name = body.substring(0, body.indexOf('='));
            if (names.contains(name)) {
                throw new IllegalArgumentException("configuration " + id + " repeats server property " + name);
            }
            names.add(name);
        }
        return new Configuration(id, properties, artifact);
    }

    private static WorkloadRule workload(String id, Map<String, String> block) {
        Set<String> allowed = Set.of(
                "minLaps",
                "maxLaps",
                "minDistance",
                "maxDistance",
                "minClientTicks",
                "maxClientTicks",
                "maxDeviationCount",
                "requireWaypointOrder",
                "maxFenceViolations",
                "requireNoGeneration");
        for (String key : block.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException("unknown acceptance field " + key + " on workload " + id);
            }
        }
        Integer minLaps = integer(block.get("minLaps"), "minLaps");
        Integer maxLaps = integer(block.get("maxLaps"), "maxLaps");
        BigDecimal minDistance = decimal(block.get("minDistance"), "minDistance");
        BigDecimal maxDistance = decimal(block.get("maxDistance"), "maxDistance");
        Long minTicks = longInteger(block.get("minClientTicks"), "minClientTicks");
        Long maxTicks = longInteger(block.get("maxClientTicks"), "maxClientTicks");
        Integer maxDeviation = integer(block.get("maxDeviationCount"), "maxDeviationCount");
        boolean waypointOrder = bool(block.get("requireWaypointOrder"), "requireWaypointOrder", false);
        Integer maxFence = integer(block.get("maxFenceViolations"), "maxFenceViolations");
        boolean generation = bool(block.get("requireNoGeneration"), "requireNoGeneration", false);
        if (minLaps != null && maxLaps != null && minLaps > maxLaps) {
            throw new IllegalArgumentException("workload " + id + " has minLaps above maxLaps");
        }
        if (minDistance != null && maxDistance != null && minDistance.compareTo(maxDistance) > 0) {
            throw new IllegalArgumentException("workload " + id + " has minDistance above maxDistance");
        }
        if (minTicks != null && maxTicks != null && minTicks > maxTicks) {
            throw new IllegalArgumentException("workload " + id + " has minClientTicks above maxClientTicks");
        }
        return new WorkloadRule(
                id, minLaps, maxLaps, minDistance, maxDistance, minTicks, maxTicks, maxDeviation, waypointOrder, maxFence, generation);
    }

    private static Map<String, Cell> oneCell(String text, Set<String> existing) {
        String[] parts = text.split(" ");
        if (parts.length != 3) {
            throw new IllegalArgumentException("cell directive must be: cell <id> configuration=<id> workload=<id>");
        }
        String id = identifier(parts[0], "cell");
        if (existing.contains(id)) {
            throw new IllegalArgumentException("duplicate cell " + id);
        }
        String configuration = value(parts[1], "configuration");
        String workload = value(parts[2], "workload");
        identifier(configuration, "configuration");
        identifier(workload, "workload");
        return Map.of(id, new Cell(id, configuration, workload));
    }

    private static Map<String, Pair> onePair(String text, Set<String> existing) {
        String[] parts = text.split(" ");
        if (parts.length != 3) {
            throw new IllegalArgumentException("pair directive must be: pair <id> a=<cell> b=<cell>");
        }
        String id = identifier(parts[0], "pair");
        if (existing.contains(id)) {
            throw new IllegalArgumentException("duplicate pair " + id);
        }
        String a = value(parts[1], "a");
        String b = value(parts[2], "b");
        identifier(a, "cell");
        identifier(b, "cell");
        if (a.equals(b)) {
            throw new IllegalArgumentException("pair " + id + " lists the same cell twice");
        }
        return Map.of(id, new Pair(id, a, b));
    }

    private static MatrixSpecification validate(
            Map<String, String> header,
            Map<String, Configuration> configurations,
            Map<String, WorkloadRule> workloads,
            Map<String, Cell> cells,
            Map<String, Pair> pairs,
            List<String> order) {
        for (String key : List.of("format", "warmupSeconds", "measureSeconds", "jfr")) {
            if (!header.containsKey(key)) {
                throw new IllegalArgumentException("matrix specification is missing " + key);
            }
        }
        if (!"1".equals(header.get("format"))) {
            throw new IllegalArgumentException("matrix format must be 1");
        }
        long warmup = DurationLimits.parseSeconds(header.get("warmupSeconds"), "warmupSeconds", 0L, DurationLimits.MAX_SECONDS);
        long measure = DurationLimits.parseSeconds(header.get("measureSeconds"), "measureSeconds", 1L, DurationLimits.MAX_SECONDS);
        DurationLimits.requireNanosSum(warmup, measure);
        String jfrText = header.get("jfr");
        if (!"true".equals(jfrText) && !"false".equals(jfrText)) {
            throw new IllegalArgumentException("jfr must be true or false");
        }
        if (configurations.isEmpty() || cells.isEmpty() || pairs.isEmpty()) {
            throw new IllegalArgumentException("a matrix needs a configuration, a cell, and a pair");
        }
        List<String> usedConfigurations = new ArrayList<>();
        List<String> usedWorkloads = new ArrayList<>();
        for (Cell cell : cells.values()) {
            if (!configurations.containsKey(cell.configurationId)) {
                throw new IllegalArgumentException("cell " + cell.id + " uses unknown configuration " + cell.configurationId);
            }
            if (!workloads.containsKey(cell.workload)) {
                throw new IllegalArgumentException("cell " + cell.id + " uses unknown workload " + cell.workload);
            }
            usedConfigurations.add(cell.configurationId);
            usedWorkloads.add(cell.workload);
        }
        for (String id : configurations.keySet()) {
            if (!usedConfigurations.contains(id)) {
                throw new IllegalArgumentException("configuration " + id + " is not used by a cell");
            }
        }
        for (String id : workloads.keySet()) {
            if (!usedWorkloads.contains(id)) {
                throw new IllegalArgumentException("workload " + id + " is not used by a cell");
            }
        }
        if (order.size() != cells.size()) {
            throw new IllegalArgumentException("order must list every cell once");
        }
        for (String cellId : order) {
            if (!cells.containsKey(cellId)) {
                throw new IllegalArgumentException("order lists unknown cell " + cellId);
            }
        }
        List<String> paired = new ArrayList<>();
        for (Pair pair : pairs.values()) {
            if (!cells.containsKey(pair.cellA) || !cells.containsKey(pair.cellB)) {
                throw new IllegalArgumentException("pair " + pair.id + " references an unknown cell");
            }
            String workloadA = cells.get(pair.cellA).workload;
            String workloadB = cells.get(pair.cellB).workload;
            if (!workloadA.equals(workloadB)) {
                throw new IllegalArgumentException("pair " + pair.id + " mixes workloads");
            }
            if (paired.contains(pair.cellA) || paired.contains(pair.cellB)) {
                throw new IllegalArgumentException("a cell belongs to more than one pair");
            }
            paired.add(pair.cellA);
            paired.add(pair.cellB);
        }
        return new MatrixSpecification(warmup, measure, "true".equals(jfrText), configurations, workloads, cells, pairs, order);
    }

    static String plan(MatrixSpecification spec) {
        StringBuilder text = new StringBuilder();
        text.append("warmupSeconds=").append(spec.warmupSeconds).append('\n');
        text.append("measureSeconds=").append(spec.measureSeconds).append('\n');
        text.append("jfr=").append(spec.jfr).append('\n');
        int index = 1;
        for (String cellId : spec.order) {
            Cell cell = spec.cells.get(cellId);
            Configuration configuration = spec.configurations.get(cell.configurationId);
            text.append("order.").append(index).append('=').append(cellId).append('\n');
            text.append("cell.").append(cellId).append(".configuration=").append(cell.configurationId).append('\n');
            text.append("cell.").append(cellId).append(".workload=").append(cell.workload).append('\n');
            text.append("cell.").append(cellId).append(".serverProperties=")
                    .append(configuration.serverProperties.isEmpty() ? "none" : configuration.serverProperties)
                    .append('\n');
            text.append("cell.").append(cellId).append(".artifact=").append(configuration.artifact).append('\n');
            index++;
        }
        for (Pair pair : spec.pairs.values()) {
            text.append("pair.").append(pair.id).append(".a=").append(pair.cellA).append('\n');
            text.append("pair.").append(pair.id).append(".b=").append(pair.cellB).append('\n');
            int indexA = spec.order.indexOf(pair.cellA);
            int indexB = spec.order.indexOf(pair.cellB);
            text.append("pair.").append(pair.id).append(".executionOrder=")
                    .append(indexA < indexB ? "A-then-B" : "B-then-A")
                    .append('\n');
        }
        return text.toString();
    }

    private static void requireKeys(Map<String, String> block, Set<String> allowed, String label) {
        for (String key : allowed) {
            if (!block.containsKey(key)) {
                throw new IllegalArgumentException(label + " is missing " + key);
            }
        }
        for (String key : block.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException(label + " has unknown field " + key);
            }
        }
    }

    private static String value(String token, String name) {
        String prefix = name + "=";
        if (!token.startsWith(prefix) || token.length() == prefix.length()) {
            throw new IllegalArgumentException("expected " + prefix + "<id>");
        }
        return identifier(token.substring(prefix.length()), name);
    }

    private static String identifier(String raw, String label) {
        if (raw == null || !raw.matches("[a-z][a-z0-9-]{0,40}")) {
            throw new IllegalArgumentException(label + " id must be a short lowercase token");
        }
        return raw;
    }

    private static Integer integer(String raw, String name) {
        if (raw == null) {
            return null;
        }
        long value = longInteger(raw, name);
        if (value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(name + " is too large");
        }
        return (int) value;
    }

    private static Long longInteger(String raw, String name) {
        if (raw == null) {
            return null;
        }
        if (!raw.matches("[0-9]{1,9}")) {
            throw new IllegalArgumentException(name + " must be a non-negative integer");
        }
        return Long.parseLong(raw);
    }

    private static BigDecimal decimal(String raw, String name) {
        if (raw == null) {
            return null;
        }
        if (!raw.matches("[0-9]{1,9}(\\.[0-9]{1,6})?")) {
            throw new IllegalArgumentException(name + " must be a non-negative decimal");
        }
        return new BigDecimal(raw);
    }

    private static boolean bool(String raw, String name, boolean fallback) {
        if (raw == null) {
            return fallback;
        }
        if ("true".equals(raw)) {
            return true;
        }
        if ("false".equals(raw)) {
            return false;
        }
        throw new IllegalArgumentException(name + " must be true or false");
    }

    static final class Configuration {
        final String id;
        final String serverProperties;
        final String artifact;

        Configuration(String id, String serverProperties, String artifact) {
            this.id = id;
            this.serverProperties = serverProperties;
            this.artifact = artifact;
        }
    }

    static final class Cell {
        final String id;
        final String configurationId;
        final String workload;

        Cell(String id, String configurationId, String workload) {
            this.id = id;
            this.configurationId = configurationId;
            this.workload = workload;
        }
    }

    static final class Pair {
        final String id;
        final String cellA;
        final String cellB;

        Pair(String id, String cellA, String cellB) {
            this.id = id;
            this.cellA = cellA;
            this.cellB = cellB;
        }
    }

    static final class WorkloadRule {
        final String name;
        final Integer minLaps;
        final Integer maxLaps;
        final BigDecimal minDistance;
        final BigDecimal maxDistance;
        final Long minClientTicks;
        final Long maxClientTicks;
        final Integer maxDeviationCount;
        final boolean requireWaypointOrder;
        final Integer maxFenceViolations;
        final boolean requireNoGeneration;

        WorkloadRule(
                String name,
                Integer minLaps,
                Integer maxLaps,
                BigDecimal minDistance,
                BigDecimal maxDistance,
                Long minClientTicks,
                Long maxClientTicks,
                Integer maxDeviationCount,
                boolean requireWaypointOrder,
                Integer maxFenceViolations,
                boolean requireNoGeneration) {
            this.name = name;
            this.minLaps = minLaps;
            this.maxLaps = maxLaps;
            this.minDistance = minDistance;
            this.maxDistance = maxDistance;
            this.minClientTicks = minClientTicks;
            this.maxClientTicks = maxClientTicks;
            this.maxDeviationCount = maxDeviationCount;
            this.requireWaypointOrder = requireWaypointOrder;
            this.maxFenceViolations = maxFenceViolations;
            this.requireNoGeneration = requireNoGeneration;
        }
    }

    /**
     * Server JAR selected by a configuration.
     * {@code current} is the Gabbro JAR already supplied to this process.
     * A later comparison can resolve a second verified JAR in {@link #resolve}.
     * This method does not check out another revision and does not run a build.
     */
    static final class ArtifactReference {
        static final String CURRENT = "current";

        private ArtifactReference() {
        }

        static Path resolve(String reference, Path currentJar) {
            if (!CURRENT.equals(reference)) {
                throw new IllegalArgumentException(
                        "Server artifact '"
                                + reference
                                + "' cannot be compared yet. This runner only measures the current Gabbro JAR"
                                + " (artifact=current). A later change can resolve a second verified JAR in"
                                + " ArtifactReference.resolve. It must not switch Git checkouts or launch a build"
                                + " from the matrix.");
            }
            return currentJar;
        }
    }
}
