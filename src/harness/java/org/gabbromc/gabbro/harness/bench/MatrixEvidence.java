package org.gabbromc.gabbro.harness.bench;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.gabbromc.gabbro.testkit.ControlLines;
import org.gabbromc.gabbro.testkit.OptimizationEvidence;
import org.gabbromc.gabbro.testkit.WorkloadCatalog;

/**
 * Reads one session by field name and decides whether that cell is an accepted observation.
 * A finished process is not enough. Missing numbers stay absent. They are not stored as zero.
 */
final class MatrixEvidence {
    static final List<String> PERFORMANCE = List.of(
            "meanMspt", "p50", "p95", "p99", "max", "over50ms", "effectiveTps");
    static final List<String> PUBLISHED = List.of(
            "meanMspt",
            "p50",
            "p95",
            "p99",
            "max",
            "over50ms",
            "effectiveTps",
            "gcPauses",
            "gcTotalPauseMs",
            "gcMaxPauseMs",
            "generation",
            "laps",
            "distance",
            "clientTicks",
            "deviation");

    private MatrixEvidence() {
    }

    static Observation judge(
            Path sessionDir,
            String sessionId,
            int attempt,
            MatrixSpecification spec,
            MatrixSpecification.Cell cell,
            ExecutionIdentity identity) {
        Map<String, String> metrics = new LinkedHashMap<>();
        List<String> problems = new ArrayList<>();
        if (sessionDir == null || !Files.isDirectory(sessionDir)) {
            return new Observation(
                    cell.id,
                    attempt,
                    sessionId == null ? "" : sessionId,
                    false,
                    "session-missing",
                    "missing",
                    cell.workload,
                    cell.configurationId,
                    spec.jfr,
                    spec.warmupSeconds,
                    spec.measureSeconds,
                    "",
                    "",
                    "",
                    metrics);
        }
        String statusText = text(sessionDir.resolve("status.txt")).trim();
        Map<String, String> manifest = properties(sessionDir.resolve("client-manifest.properties"));
        Map<String, String> row = summaryRow(sessionDir.resolve("summary.tsv"), problems);
        Path work = sessionDir.resolve("run-1");
        Map<String, String> result = properties(work.resolve("result.properties"));
        String progress = text(work.resolve("progress.txt"));
        if (progress.isBlank()) {
            problems.add("progress-missing");
        }
        if (!"completed".equals(statusText) && !"failed".equals(statusText) && !"incomplete".equals(statusText)) {
            problems.add("session-status");
        }
        if (!row.isEmpty()) {
            if (!statusText.equals(row.get("status"))) {
                problems.add("inconsistent-status");
            }
            compare(problems, "workload", row.get("workload"), cell.workload);
            compare(problems, "warmup", row.get("warmupSeconds"), Long.toString(spec.warmupSeconds));
            compare(problems, "measure", row.get("measureSeconds"), Long.toString(spec.measureSeconds));
            compare(problems, "jfr", row.get("jfr"), Boolean.toString(spec.jfr));
            readPerformance(row.get("benchLine"), metrics, problems);
            copyMetric(metrics, "generation", row.get("generation"));
            copyMetric(metrics, "laps", row.get("laps"));
            copyMetric(metrics, "distance", row.get("distance"));
            copyMetric(metrics, "clientTicks", row.get("ticks"));
            copyMetric(metrics, "deviation", row.get("deviation"));
        }
        if (!result.isEmpty()) {
            agree(problems, "status", result.get("status"), row.get("status"));
            agree(problems, "generation", result.get("generation"), row.get("generation"));
            agree(problems, "newRegions", result.get("newRegions"), row.get("newRegions"));
        } else {
            problems.add("result-missing");
        }
        readGc(work.resolve("gc-summary.txt"), metrics);
        checkManifest(manifest, spec, cell, identity, problems);
        checkLifecycle(result, statusText, problems);
        checkOptimization(result, cell, spec, problems);
        checkProfile(work, cell.workload, spec.jfr, problems);
        checkPreparation(work, progress, cell.workload, problems);
        checkHeadless(work, spec, identity, problems);
        checkWorkload(spec.workloads.get(cell.workload), progress, row, metrics, problems);
        boolean accepted = problems.isEmpty() && "completed".equals(statusText);
        String reason = accepted ? "none" : (problems.isEmpty() ? "rejected" : problems.get(0));
        return new Observation(
                cell.id,
                attempt,
                sessionId == null ? "" : sessionId,
                accepted,
                reason,
                statusText.isBlank() ? "missing" : statusText,
                cell.workload,
                cell.configurationId,
                spec.jfr,
                spec.warmupSeconds,
                spec.measureSeconds,
                manifest.getOrDefault("gabbroJarSha256", ""),
                manifest.getOrDefault("fixtureLevelDatSha256", ""),
                manifest.getOrDefault("backend", ""),
                metrics);
    }

    static List<PairResult> pairs(MatrixSpecification spec, Map<String, Observation> byCell) {
        List<PairResult> results = new ArrayList<>();
        for (MatrixSpecification.Pair pair : spec.pairs.values()) {
            Observation a = byCell.get(pair.cellA);
            Observation b = byCell.get(pair.cellB);
            int indexA = spec.order.indexOf(pair.cellA);
            int indexB = spec.order.indexOf(pair.cellB);
            String execution = indexA < indexB ? "A-then-B" : "B-then-A";
            String accepted = a != null && b != null && a.accepted && b.accepted
                    ? acceptedSessionOrder(a.sessionId, b.sessionId)
                    : "";
            if (a == null || b == null || !a.accepted || !b.accepted) {
                String reason = incompleteReason(pair, a, b);
                results.add(PairResult.withheld(pair, a, b, execution, accepted, "incomplete", reason));
                continue;
            }
            String incompatible = incompatible(spec, a, b);
            if (!incompatible.isEmpty()) {
                results.add(PairResult.withheld(pair, a, b, execution, accepted, "incompatible", incompatible));
                continue;
            }
            List<Metric> metrics = new ArrayList<>();
            for (String name : PUBLISHED) {
                String left = a.metrics.get(name);
                String right = b.metrics.get(name);
                if (!numeric(left) || !numeric(right)) {
                    continue;
                }
                BigDecimal difference = new BigDecimal(left).subtract(new BigDecimal(right));
                metrics.add(new Metric(name, left, right, difference.toPlainString()));
            }
            results.add(new PairResult(
                    pair.id,
                    "comparable",
                    "none",
                    pair.cellA,
                    pair.cellB,
                    a.sessionId,
                    b.sessionId,
                    a.workload,
                    a.configurationId,
                    b.configurationId,
                    spec.configurations.get(a.configurationId).artifact,
                    spec.configurations.get(b.configurationId).artifact,
                    a.jfr,
                    execution,
                    accepted,
                    a.warmupSeconds,
                    a.measureSeconds,
                    metrics));
        }
        return results;
    }

    static String cellsTable(List<Observation> observations) {
        StringBuilder text = new StringBuilder();
        text.append("cell\tattempt\tsession\tacceptance\treason\tsessionStatus\tworkload\tconfiguration\tjfr");
        for (String metric : PUBLISHED) {
            text.append('\t').append(metric);
        }
        text.append('\n');
        for (Observation observation : observations) {
            text.append(observation.cellId).append('\t')
                    .append(observation.attempt).append('\t')
                    .append(observation.sessionId).append('\t')
                    .append(observation.accepted ? "accepted" : "rejected").append('\t')
                    .append(observation.reason).append('\t')
                    .append(observation.sessionStatus).append('\t')
                    .append(observation.workload).append('\t')
                    .append(observation.configurationId).append('\t')
                    .append(observation.jfr);
            for (String metric : PUBLISHED) {
                text.append('\t').append(shown(observation.metrics.get(metric)));
            }
            text.append('\n');
        }
        return text.toString();
    }

    static String pairsTable(List<PairResult> pairs) {
        StringBuilder text = new StringBuilder();
        text.append("pair\tstatus\treason\tcellA\tcellB\tsessionA\tsessionB\tworkload\tconfigurationA\t")
                .append("configurationB\tartifactA\tartifactB\tjfr\texecutionOrder\tacceptedOrder\t")
                .append("metric\tvalueA\tvalueB\tdifference\n");
        for (PairResult pair : pairs) {
            if (!"comparable".equals(pair.status)) {
                text.append(row(pair, "none", "", "", ""));
                continue;
            }
            for (Metric metric : pair.metrics) {
                text.append(row(pair, metric.name, metric.valueA, metric.valueB, metric.difference));
            }
        }
        return text.toString();
    }

    static String summary(List<PairResult> pairs) {
        return summary(pairs, false);
    }

    static String summary(List<PairResult> pairs, boolean crossArtifact) {
        StringBuilder text = new StringBuilder();
        text.append("differenceSign=value(cellA)-value(cellB)\n");
        text.append("executionOrder=planned-cell-order\n");
        text.append("acceptedOrder=chronology-of-accepted-session-ids\n");
        text.append("classification=not-evaluated\n");
        text.append("note=A negative difference means cell A recorded a lower value than cell B. ")
                .append("This file does not decide whether a difference is an improvement.\n");
        text.append("comparisonMode=").append(crossArtifact ? "cross-artifact" : "same-artifact").append('\n');
        text.append("crossArtifact=").append(crossArtifact ? "planned" : "not-requested").append('\n');
        text.append("extension=ArtifactReference.resolve\n");
        text.append("repetition=paired-session\n");
        text.append("tickIndependence=false\n");
        Map<String, List<PairResult>> groups = new TreeMap<>();
        for (PairResult pair : pairs) {
            if (!"comparable".equals(pair.status)) {
                continue;
            }
            String key = pair.workload + "\t" + pair.configurationA + "\t" + pair.configurationB + "\t"
                    + pair.jfr + "\t" + pair.warmupSeconds + "\t" + pair.measureSeconds;
            groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(pair);
        }
        int index = 1;
        for (List<PairResult> group : groups.values()) {
            PairResult first = group.get(0);
            text.append("group.").append(index).append(".workload=").append(first.workload).append('\n');
            text.append("group.").append(index).append(".configurationA=").append(first.configurationA).append('\n');
            text.append("group.").append(index).append(".configurationB=").append(first.configurationB).append('\n');
            text.append("group.").append(index).append(".jfr=").append(first.jfr).append('\n');
            text.append("group.").append(index).append(".pairs=").append(group.size()).append('\n');
            for (String metric : PUBLISHED) {
                List<BigDecimal> differences = new ArrayList<>();
                boolean complete = true;
                for (PairResult pair : group) {
                    String difference = null;
                    for (Metric row : pair.metrics) {
                        if (row.name.equals(metric)) {
                            difference = row.difference;
                        }
                    }
                    if (difference == null) {
                        complete = false;
                        break;
                    }
                    differences.add(new BigDecimal(difference));
                }
                if (!complete || differences.isEmpty()) {
                    continue;
                }
                differences.sort(BigDecimal::compareTo);
                BigDecimal minimum = differences.get(0);
                BigDecimal maximum = differences.get(differences.size() - 1);
                text.append("group.").append(index).append(".metric.").append(metric).append(".median=")
                        .append(median(differences).toPlainString()).append('\n');
                text.append("group.").append(index).append(".metric.").append(metric).append(".minimum=")
                        .append(minimum.toPlainString()).append('\n');
                text.append("group.").append(index).append(".metric.").append(metric).append(".maximum=")
                        .append(maximum.toPlainString()).append('\n');
                text.append("group.").append(index).append(".metric.").append(metric).append(".span=")
                        .append(maximum.subtract(minimum).toPlainString()).append('\n');
            }
            index++;
        }
        return text.toString();
    }

    static BigDecimal median(List<BigDecimal> sortedAscending) {
        int size = sortedAscending.size();
        if (size == 0) {
            throw new IllegalArgumentException("median needs a paired difference");
        }
        if (size % 2 == 1) {
            return sortedAscending.get(size / 2);
        }
        BigDecimal left = sortedAscending.get(size / 2 - 1);
        BigDecimal right = sortedAscending.get(size / 2);
        int scale = Math.max(left.scale(), right.scale()) + 1;
        return left.add(right).divide(BigDecimal.valueOf(2), scale, RoundingMode.HALF_UP).stripTrailingZeros();
    }

    private static void checkManifest(
            Map<String, String> manifest,
            MatrixSpecification spec,
            MatrixSpecification.Cell cell,
            ExecutionIdentity identity,
            List<String> problems) {
        if (manifest.isEmpty()) {
            problems.add("manifest-missing");
            return;
        }
        compare(problems, "manifest-workload", manifest.get("workload"), cell.workload);
        compare(problems, "manifest-warmup", manifest.get("warmupSeconds"), Long.toString(spec.warmupSeconds));
        compare(problems, "manifest-measure", manifest.get("measureSeconds"), Long.toString(spec.measureSeconds));
        compare(problems, "manifest-jfr", manifest.get("jfr"), Boolean.toString(spec.jfr));
        compare(problems, "manifest-backend", manifest.get("backend"), identity.value("backend"));
        compare(problems, "manifest-window-width", manifest.get("windowWidth"), identity.value("windowWidth"));
        compare(problems, "manifest-window-height", manifest.get("windowHeight"), identity.value("windowHeight"));
        compare(problems, "manifest-fps", manifest.get("fpsLimit"), identity.value("fpsLimit"));
        if ("headless".equals(identity.value("backend"))) {
            requireField(problems, "manifest-minecraft", manifest.get("minecraftJarSha256"));
            requireField(problems, "manifest-game-jar", manifest.get("gameJarSha256"));
            compare(problems, "manifest-minecraft", manifest.get("minecraftJarSha256"), identity.value("minecraftJarSha256"));
            compare(problems, "manifest-game-jar", manifest.get("gameJarSha256"), identity.value("gameJarSha256"));
        }
        if ("true".equals(manifest.get("diagnosticClientJfr")) || "false".equals(manifest.get("benchmarkEvidence"))) {
            problems.add("diagnostic-client-jfr");
        }
        String properties = spec.configurations.get(cell.configurationId).serverProperties;
        String expectedProperties = properties.isEmpty() ? "none" : properties;
        compare(problems, "manifest-properties", manifest.get("serverProperties"), expectedProperties);
        compare(problems, "manifest-fixture", manifest.get("fixture"), identity.value("fixture"));
        compare(problems, "manifest-fixture-hash", manifest.get("fixtureLevelDatSha256"), identity.value("fixtureLevelDatSha256"));
        MatrixSpecification.Configuration configuration = spec.configurations.get(cell.configurationId);
        String expectedGabbro = configuration.artifactSha256 == null
                ? identity.value("gabbroJarSha256")
                : configuration.artifactSha256;
        compare(problems, "manifest-gabbro", manifest.get("gabbroJarSha256"), expectedGabbro);
        if (configuration.artifactSha256 == null) {
            compare(problems, "manifest-artifact", manifest.get("gabbroArtifact"), "current");
            compare(problems, "manifest-artifact-revision", manifest.get("gabbroArtifactRevision"), "none");
        } else {
            compare(problems, "manifest-artifact", manifest.get("gabbroArtifact"), "explicit");
            compare(problems, "manifest-artifact-revision", manifest.get("gabbroArtifactRevision"), configuration.artifactRevision);
        }
        compare(problems, "manifest-testkit", manifest.get("testkitJarSha256"), identity.value("testkitJarSha256"));
        compare(problems, "manifest-upstream", manifest.get("upstreamJarSha256"), identity.value("upstreamJarSha256"));
        compare(problems, "manifest-babric", manifest.get("babricZipSha256"), identity.value("babricZipSha256"));
        compare(problems, "manifest-revision", manifest.get("gitRevision"), identity.value("gitRevision"));
        compare(problems, "manifest-dirty", manifest.get("gitDirty"), identity.value("gitDirty"));
    }

    private static void checkPreparation(Path work, String progress, String workload, List<String> problems) {
        String progressProblem = org.gabbromc.gabbro.testkit.PreparationEvidence.problem(progress, workload);
        if (!progressProblem.isEmpty()) {
            problems.add(progressProblem);
        }
        String propertiesProblem = org.gabbromc.gabbro.testkit.PreparationEvidence.propertiesProblem(
                text(work.resolve("preparation.properties")));
        if (!propertiesProblem.isEmpty()) {
            problems.add(propertiesProblem);
        }
    }

    private static void checkHeadless(
            Path work,
            MatrixSpecification spec,
            ExecutionIdentity identity,
            List<String> problems) {
        if (!"headless".equals(identity.value("backend")) && !"headless".equals(spec.backend)) {
            return;
        }
        String maps = text(work.resolve("client-native-maps.txt"));
        if (maps.isBlank()) {
            problems.add("headless-native");
            return;
        }
        String nativeProblem = HeadlessNativeMaps.evidenceProblem(maps);
        if (!nativeProblem.isEmpty()) {
            problems.add(nativeProblem);
        }
        String logs = text(work.resolve("client").resolve("logs").resolve("latest.log"))
                + "\n"
                + text(work.resolve("client-stdout.log"))
                + "\n"
                + text(work.resolve("client-stderr.log"));
        if (!logs.contains("GABBRO_TESTKIT_HEADLESS_WINDOW class=org.gabbromc.gabbro.testkit.client.headless.HeadlessGameWindow")) {
            problems.add("headless-window");
        }
        if (logs.contains("Initializing GLFW...")) {
            problems.add("headless-window");
        }
    }

    private static void checkLifecycle(Map<String, String> result, String status, List<String> problems) {
        if (!"completed".equals(status)) {
            String reason = result.get("reason");
            problems.add(reason == null || reason.isBlank() || "none".equals(reason) ? "session-" + status : reason);
            return;
        }
        if (!"graceful".equals(result.get("clientProtocol"))) {
            problems.add("client-protocol");
        }
        if (!"true".equals(result.get("serverGraceful"))) {
            problems.add("server-shutdown");
        }
        if (!"0".equals(result.get("serverExit"))) {
            problems.add("server-exit");
        }
        if (!"false".equals(result.get("clientForced"))) {
            problems.add("client-exit");
        }
        String clientExit = result.get("clientExit");
        if (clientExit != null && !"unavailable".equals(clientExit) && !"0".equals(clientExit)) {
            problems.add("client-exit");
        }
    }

    private static void checkOptimization(
            Map<String, String> result,
            MatrixSpecification.Cell cell,
            MatrixSpecification spec,
            List<String> problems) {
        String requested = OptimizationEvidence.requested(spec.configurations.get(cell.configurationId).serverProperties);
        String expected = "true".equals(requested) ? "true" : "false";
        String recorded = result.get("optimization");
        if (recorded == null || recorded.isBlank() || "unavailable".equals(recorded)) {
            problems.add("optimization-unavailable");
            return;
        }
        if (!expected.equals(recorded)) {
            problems.add("optimization");
        }
    }

    private static void checkProfile(Path work, String workload, boolean jfr, List<String> problems) {
        if (!jfr) {
            return;
        }
        String serverLog = text(work.resolve("logs").resolve("latest.log"));
        String problem = ProfileEvidence.problem(work, workload, serverLog);
        if (!problem.isEmpty()) {
            problems.add("jfr");
        }
    }

    private static void checkWorkload(
            MatrixSpecification.WorkloadRule rule,
            String progress,
            Map<String, String> row,
            Map<String, String> metrics,
            List<String> problems) {
        if (rule == null) {
            problems.add("workload");
            return;
        }
        List<ControlLines.Message> messages = new ArrayList<>();
        if (!progress.isBlank()) {
            for (String line : progress.split("\\R")) {
                if (line.isBlank()) {
                    continue;
                }
                try {
                    messages.add(ControlLines.parse(line));
                } catch (IllegalArgumentException exception) {
                    problems.add("progress-malformed");
                    return;
                }
            }
        }
        int fence = 0;
        List<Integer> waypoints = new ArrayList<>();
        boolean moving = false;
        ControlLines.Message completed = null;
        for (ControlLines.Message message : messages) {
            if ("FAILED".equals(message.type)) {
                if ("bounds".equals(message.field("reason"))) {
                    fence++;
                } else {
                    problems.add("client-failed");
                }
            }
            if ("MOVING".equals(message.type)) {
                moving = true;
            }
            if ("COMPLETED".equals(message.type)) {
                completed = message;
            }
            if (!moving) {
                continue;
            }
            if (!message.type.equals("MOVING")
                    && !message.type.equals("PROGRESS")
                    && !message.type.equals("COMPLETED")
                    && !message.type.equals("STOPPED")) {
                continue;
            }
            if (message.field("waypoint") != null) {
                try {
                    waypoints.add(Integer.parseInt(message.field("waypoint")));
                } catch (NumberFormatException exception) {
                    problems.add("waypoint-evidence");
                }
            }
        }
        int fenceLimit = rule.maxFenceViolations == null ? 0 : rule.maxFenceViolations;
        if (fence > fenceLimit) {
            problems.add("fence");
        }
        String order = waypointProblem(collapse(waypoints), rule);
        if (!order.isEmpty()) {
            problems.add(order);
        }
        String completedLap = completed == null ? null : completed.field("lap");
        String completedDistance = completed == null ? null : completed.field("distance");
        String completedTicks = completed == null ? null : completed.field("ticks");
        String completedDeviation = completed == null ? null : completed.field("deviation");
        agreeNumber(problems, "laps", row.get("laps"), completedLap);
        agreeNumber(problems, "distance", row.get("distance"), completedDistance);
        agreeNumber(problems, "ticks", row.get("ticks"), completedTicks);
        if (completedDeviation == null) {
            if (row.get("deviation") != null && !"unavailable".equals(row.get("deviation"))) {
                problems.add("inconsistent-deviation");
            }
        } else {
            agreeNumber(problems, "deviation", row.get("deviation"), completedDeviation);
        }
        boundInteger(problems, "laps", metrics.get("laps"), rule.minLaps, rule.maxLaps, "laps");
        boundDecimal(problems, "distance", metrics.get("distance"), rule.minDistance, rule.maxDistance, "distance");
        boundLong(problems, "clientTicks", metrics.get("clientTicks"), rule.minClientTicks, rule.maxClientTicks, "client-ticks");
        if (rule.maxDeviationCount != null) {
            if (!integerText(metrics.get("deviation"))) {
                problems.add("deviation-evidence");
            } else if (Integer.parseInt(metrics.get("deviation")) > rule.maxDeviationCount) {
                problems.add("deviation");
            }
        } else if (metrics.get("deviation") != null
                && !"unavailable".equals(metrics.get("deviation"))
                && !integerText(metrics.get("deviation"))) {
            problems.add("deviation-evidence");
        }
        if (rule.requireNoGeneration) {
            if (!"0".equals(metrics.get("generation"))) {
                problems.add("unavailable".equals(metrics.get("generation")) || metrics.get("generation") == null
                        ? "generation-evidence"
                        : "generation");
            }
            if (!"0".equals(row.get("newRegions"))) {
                problems.add("generation");
            }
        }
        if (metrics.containsKey("laps") && "unavailable".equals(metrics.get("laps"))) {
            problems.add("laps-evidence");
        }
        if (metrics.containsKey("clientTicks") && "unavailable".equals(metrics.get("clientTicks"))) {
            problems.add("ticks-evidence");
        }
        if (metrics.containsKey("distance") && "unavailable".equals(metrics.get("distance"))) {
            problems.add("distance-evidence");
        }
    }

    static String waypointProblem(List<Integer> collapsed, MatrixSpecification.WorkloadRule rule) {
        if (!rule.requireWaypointOrder) {
            return "";
        }
        if (collapsed.isEmpty()) {
            return "waypoint-evidence";
        }
        WorkloadCatalog.Workload workload = WorkloadCatalog.require(rule.name);
        if (!workload.loop) {
            for (int value : collapsed) {
                if (value != 0) {
                    return "waypoint-order";
                }
            }
            return "";
        }
        int count = workload.waypoints.size();
        if (count < 2) {
            return "waypoint-order";
        }
        int cursor = 1;
        for (int value : collapsed) {
            if (value != cursor) {
                return "waypoint-order";
            }
            cursor = (cursor + 1) % count;
        }
        return "";
    }

    private static List<Integer> collapse(List<Integer> values) {
        List<Integer> collapsed = new ArrayList<>();
        for (int value : values) {
            if (collapsed.isEmpty() || collapsed.get(collapsed.size() - 1) != value) {
                collapsed.add(value);
            }
        }
        return collapsed;
    }

    private static void readPerformance(String benchLine, Map<String, String> metrics, List<String> problems) {
        if (benchLine == null || benchLine.isBlank() || "unavailable".equals(benchLine)) {
            problems.add("bench-line");
            return;
        }
        Map<String, String> fields = new LinkedHashMap<>();
        for (String token : benchLine.split(" ")) {
            int split = token.indexOf('=');
            if (split <= 0 || split == token.length() - 1) {
                continue;
            }
            String key = token.substring(0, split);
            String value = token.substring(split + 1);
            if (!key.matches("[A-Za-z][A-Za-z0-9]*")) {
                continue;
            }
            if (fields.put(key, value) != null) {
                problems.add("bench-line");
                return;
            }
        }
        for (String name : PERFORMANCE) {
            String value = fields.get(name);
            if (value == null) {
                problems.add("missing-metric:" + name);
                continue;
            }
            boolean ok = "over50ms".equals(name) ? integerText(value) : numeric(value);
            if (!ok) {
                problems.add("malformed-metric:" + name);
                continue;
            }
            metrics.put(name, value);
        }
    }

    private static void readGc(Path file, Map<String, String> metrics) {
        String text = text(file);
        String window = "";
        for (String line : text.split("\\R")) {
            if (line.startsWith("window ")) {
                window = line;
            }
        }
        if (window.isEmpty()) {
            return;
        }
        Map<String, String> fields = new LinkedHashMap<>();
        for (String token : window.split(" ")) {
            int split = token.indexOf('=');
            if (split <= 0) {
                continue;
            }
            fields.put(token.substring(0, split), token.substring(split + 1));
        }
        copyGc(metrics, "gcPauses", fields.get("pauses"));
        copyGc(metrics, "gcTotalPauseMs", fields.get("totalPauseMs"));
        copyGc(metrics, "gcMaxPauseMs", fields.get("maxPauseMs"));
    }

    private static Map<String, String> summaryRow(Path file, List<String> problems) {
        String text = text(file);
        if (text.isBlank()) {
            problems.add("summary-missing");
            return Map.of();
        }
        String[] lines = text.split("\\R", -1);
        List<String> kept = new ArrayList<>();
        for (String line : lines) {
            if (!line.isBlank()) {
                kept.add(line);
            }
        }
        if (kept.isEmpty()) {
            problems.add("summary-missing");
            return Map.of();
        }
        List<String> expected = ClientBenchmark.summaryColumns();
        String[] header = kept.get(0).split("\t", -1);
        if (!expected.equals(List.of(header))) {
            problems.add("missing-column");
            return Map.of();
        }
        if (kept.size() != 2) {
            problems.add(kept.size() < 2 ? "summary-row" : "unexpected-run");
            return Map.of();
        }
        String[] values = kept.get(1).split("\t", -1);
        if (values.length != header.length) {
            problems.add("shifted-record");
            return Map.of();
        }
        Map<String, String> row = new LinkedHashMap<>();
        for (int index = 0; index < header.length; index++) {
            if (row.put(header[index], values[index]) != null) {
                problems.add("missing-column");
                return Map.of();
            }
        }
        return row;
    }

    private static void copyMetric(Map<String, String> metrics, String name, String value) {
        if (value != null && !value.isBlank()) {
            metrics.put(name, value);
        }
    }

    private static void copyGc(Map<String, String> metrics, String name, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        metrics.put(name, value);
    }

    private static void compare(List<String> problems, String name, String actual, String expected) {
        if (actual == null || !actual.equals(expected)) {
            problems.add(name);
        }
    }

    private static void requireField(List<String> problems, String name, String actual) {
        if (actual == null || actual.isBlank() || "unavailable".equals(actual) || "none".equals(actual)) {
            problems.add(name);
        }
    }

    private static void agree(List<String> problems, String name, String left, String right) {
        if (left == null || right == null || !left.equals(right)) {
            problems.add("inconsistent-" + name);
        }
    }

    private static void agreeNumber(List<String> problems, String name, String summary, String progress) {
        if (progress == null || summary == null || "unavailable".equals(summary) && "unavailable".equals(progress)) {
            return;
        }
        if (summary == null || progress == null) {
            return;
        }
        if ("unavailable".equals(summary) || "unavailable".equals(progress)) {
            problems.add("inconsistent-" + name);
            return;
        }
        try {
            if (new BigDecimal(summary).compareTo(new BigDecimal(progress)) != 0) {
                problems.add("inconsistent-" + name);
            }
        } catch (NumberFormatException exception) {
            problems.add("malformed-" + name);
        }
    }

    private static void boundInteger(
            List<String> problems, String metric, String raw, Integer minimum, Integer maximum, String reason) {
        if (minimum == null && maximum == null) {
            return;
        }
        if (!integerText(raw)) {
            problems.add(reason + "-evidence");
            return;
        }
        int value = Integer.parseInt(raw);
        if ((minimum != null && value < minimum) || (maximum != null && value > maximum)) {
            problems.add(reason);
        }
    }

    private static void boundLong(
            List<String> problems, String metric, String raw, Long minimum, Long maximum, String reason) {
        if (minimum == null && maximum == null) {
            return;
        }
        if (!integerText(raw)) {
            problems.add(reason + "-evidence");
            return;
        }
        long value = Long.parseLong(raw);
        if ((minimum != null && value < minimum) || (maximum != null && value > maximum)) {
            problems.add(reason);
        }
    }

    private static void boundDecimal(
            List<String> problems,
            String metric,
            String raw,
            BigDecimal minimum,
            BigDecimal maximum,
            String reason) {
        if (minimum == null && maximum == null) {
            return;
        }
        if (!numeric(raw)) {
            problems.add(reason + "-evidence");
            return;
        }
        BigDecimal value = new BigDecimal(raw);
        if ((minimum != null && value.compareTo(minimum) < 0) || (maximum != null && value.compareTo(maximum) > 0)) {
            problems.add(reason);
        }
    }

    static String acceptedSessionOrder(String sessionA, String sessionB) {
        String left = sessionTime(sessionA);
        String right = sessionTime(sessionB);
        if (left.isEmpty() || right.isEmpty()) {
            return "unavailable";
        }
        int compared = left.compareTo(right);
        if (compared < 0) {
            return "A-then-B";
        }
        if (compared > 0) {
            return "B-then-A";
        }
        return "same-timestamp";
    }

    private static String sessionTime(String sessionId) {
        if (sessionId == null || !sessionId.matches("\\d{8}T\\d{9}Z-[0-9a-f]{8}")) {
            return "";
        }
        return sessionId.substring(0, sessionId.indexOf('-'));
    }

    private static String incompleteReason(
            MatrixSpecification.Pair pair, Observation a, Observation b) {
        if (a == null || !a.accepted) {
            return "cell " + pair.cellA + " " + (a == null ? "missing" : a.reason);
        }
        return "cell " + pair.cellB + " " + (b == null ? "missing" : b.reason);
    }

    private static String incompatible(MatrixSpecification spec, Observation a, Observation b) {
        if (a.jfr != b.jfr) {
            return "profiled-and-unprofiled";
        }
        if (!a.backend.equals(b.backend) || a.backend.isBlank()) {
            return "backend";
        }
        if (!a.workload.equals(b.workload)) {
            return "workload";
        }
        if (a.warmupSeconds != b.warmupSeconds || a.measureSeconds != b.measureSeconds) {
            return "window";
        }
        if (!plannedArtifacts(spec, a, b)) {
            return "artifact-identity";
        }
        if (!a.fixtureHash.equals(b.fixtureHash) || a.fixtureHash.isBlank()) {
            return "fixture";
        }
        return "";
    }

    /**
     * Same-artifact pairs still require one Gabbro JAR hash.
     * A cross-artifact pair may use two hashes when each hash is the one that configuration declared.
     * Any other difference is unplanned.
     */
    private static boolean plannedArtifacts(MatrixSpecification spec, Observation a, Observation b) {
        MatrixSpecification.Configuration left = spec.configurations.get(a.configurationId);
        MatrixSpecification.Configuration right = spec.configurations.get(b.configurationId);
        if (left == null || right == null) {
            return false;
        }
        if (!matchesDeclaredJar(left, a.gabbroJarSha256) || !matchesDeclaredJar(right, b.gabbroJarSha256)) {
            return false;
        }
        if (left.artifactSha256 == null && right.artifactSha256 == null) {
            return a.gabbroJarSha256.equals(b.gabbroJarSha256);
        }
        return true;
    }

    private static boolean matchesDeclaredJar(MatrixSpecification.Configuration configuration, String actual) {
        if (actual == null || actual.isBlank()) {
            return false;
        }
        if (configuration.artifactSha256 == null) {
            return true;
        }
        return configuration.artifactSha256.equals(actual);
    }

    private static String row(PairResult pair, String metric, String valueA, String valueB, String difference) {
        return pair.id + "\t" + pair.status + "\t" + pair.reason + "\t" + pair.cellA + "\t" + pair.cellB + "\t"
                + empty(pair.sessionA) + "\t" + empty(pair.sessionB) + "\t" + empty(pair.workload) + "\t"
                + empty(pair.configurationA) + "\t" + empty(pair.configurationB) + "\t"
                + empty(pair.artifactA) + "\t" + empty(pair.artifactB) + "\t" + pair.jfr + "\t"
                + pair.executionOrder + "\t" + empty(pair.acceptedOrder) + "\t"
                + metric + "\t" + valueA + "\t" + valueB + "\t" + difference + "\n";
    }

    private static String shown(String value) {
        return value == null ? "absent" : value;
    }

    private static String empty(String value) {
        return value == null ? "" : value;
    }

    static boolean numeric(String raw) {
        return raw != null && raw.matches("-?[0-9]{1,9}(\\.[0-9]{1,6})?") && !"unavailable".equals(raw);
    }

    private static boolean integerText(String raw) {
        return raw != null && raw.matches("-?[0-9]{1,9}");
    }

    private static Map<String, String> properties(Path file) {
        Map<String, String> values = new LinkedHashMap<>();
        String text = text(file);
        for (String line : text.split("\\R")) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            int split = line.indexOf('=');
            if (split <= 0) {
                continue;
            }
            values.put(line.substring(0, split), line.substring(split + 1));
        }
        return values;
    }

    private static String text(Path file) {
        if (!Files.isRegularFile(file)) {
            return "";
        }
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (java.io.IOException exception) {
            return "";
        }
    }

    static final class Observation {
        final String cellId;
        final int attempt;
        final String sessionId;
        final boolean accepted;
        final String reason;
        final String sessionStatus;
        final String workload;
        final String configurationId;
        final boolean jfr;
        final long warmupSeconds;
        final long measureSeconds;
        final String gabbroJarSha256;
        final String fixtureHash;
        final String backend;
        final Map<String, String> metrics;

        Observation(
                String cellId,
                int attempt,
                String sessionId,
                boolean accepted,
                String reason,
                String sessionStatus,
                String workload,
                String configurationId,
                boolean jfr,
                long warmupSeconds,
                long measureSeconds,
                String gabbroJarSha256,
                String fixtureHash,
                String backend,
                Map<String, String> metrics) {
            this.cellId = cellId;
            this.attempt = attempt;
            this.sessionId = sessionId;
            this.accepted = accepted;
            this.reason = reason;
            this.sessionStatus = sessionStatus;
            this.workload = workload;
            this.configurationId = configurationId;
            this.jfr = jfr;
            this.warmupSeconds = warmupSeconds;
            this.measureSeconds = measureSeconds;
            this.gabbroJarSha256 = gabbroJarSha256 == null ? "" : gabbroJarSha256;
            this.fixtureHash = fixtureHash == null ? "" : fixtureHash;
            this.backend = backend == null ? "" : backend;
            this.metrics = Map.copyOf(metrics);
        }

    }

    static final class Metric {
        final String name;
        final String valueA;
        final String valueB;
        final String difference;

        Metric(String name, String valueA, String valueB, String difference) {
            this.name = name;
            this.valueA = valueA;
            this.valueB = valueB;
            this.difference = difference;
        }
    }

    static final class PairResult {
        final String id;
        final String status;
        final String reason;
        final String cellA;
        final String cellB;
        final String sessionA;
        final String sessionB;
        final String workload;
        final String configurationA;
        final String configurationB;
        final String artifactA;
        final String artifactB;
        final boolean jfr;
        final String executionOrder;
        final String acceptedOrder;
        final long warmupSeconds;
        final long measureSeconds;
        final List<Metric> metrics;

        PairResult(
                String id,
                String status,
                String reason,
                String cellA,
                String cellB,
                String sessionA,
                String sessionB,
                String workload,
                String configurationA,
                String configurationB,
                String artifactA,
                String artifactB,
                boolean jfr,
                String executionOrder,
                String acceptedOrder,
                long warmupSeconds,
                long measureSeconds,
                List<Metric> metrics) {
            this.id = id;
            this.status = status;
            this.reason = reason;
            this.cellA = cellA;
            this.cellB = cellB;
            this.sessionA = sessionA;
            this.sessionB = sessionB;
            this.workload = workload;
            this.configurationA = configurationA;
            this.configurationB = configurationB;
            this.artifactA = artifactA;
            this.artifactB = artifactB;
            this.jfr = jfr;
            this.executionOrder = executionOrder;
            this.acceptedOrder = acceptedOrder == null ? "" : acceptedOrder;
            this.warmupSeconds = warmupSeconds;
            this.measureSeconds = measureSeconds;
            this.metrics = List.copyOf(metrics);
        }

        static PairResult withheld(
                MatrixSpecification.Pair pair,
                Observation a,
                Observation b,
                String execution,
                String acceptedOrder,
                String status,
                String reason) {
            return new PairResult(
                    pair.id,
                    status,
                    reason,
                    pair.cellA,
                    pair.cellB,
                    a == null ? "" : a.sessionId,
                    b == null ? "" : b.sessionId,
                    a == null ? "" : a.workload,
                    a == null ? "" : a.configurationId,
                    b == null ? "" : b.configurationId,
                    "",
                    "",
                    a != null && a.jfr,
                    execution,
                    acceptedOrder,
                    a == null ? 0L : a.warmupSeconds,
                    a == null ? 0L : a.measureSeconds,
                    List.of());
        }
    }
}
