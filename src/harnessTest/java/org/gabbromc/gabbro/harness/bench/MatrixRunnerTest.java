package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.gabbromc.gabbro.testkit.OptimizationEvidence;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MatrixRunnerTest {
    @Test
    void specificationRejectsMalformedMatrices() {
        assertThrows(IllegalArgumentException.class, () -> MatrixSpecification.parse(pairSpec().replace("cell b ", "cell a ")));
        assertThrows(IllegalArgumentException.class, () -> MatrixSpecification.parse(pairSpec() + "\npair other a=missing b=a\n"));
        assertThrows(IllegalArgumentException.class, () -> MatrixSpecification.parse(
                pairSpec().replace("workload=connected-idle", "workload=spawn-neighborhood").replace("cell b configuration=off workload=spawn-neighborhood", "cell b configuration=off workload=connected-idle")));
        assertThrows(IllegalArgumentException.class, () -> MatrixSpecification.parse(
                pairSpec().replace("gabbro.optimization.loaded-chunk-lookup=true", "gabbro.diagnostic.loaded-chunk-consistency=true")));
        IllegalArgumentException artifact = assertThrows(IllegalArgumentException.class, () -> MatrixSpecification.parse(
                pairSpec().replace("artifact=current", "artifact=other-build")));
        assertTrue(artifact.getMessage().contains("ArtifactReference.resolve"));
        assertThrows(IllegalArgumentException.class, () -> MatrixSpecification.parse(
                pairSpec().replace("connected-idle", "unknown-workload")));
        assertThrows(IllegalArgumentException.class, () -> MatrixSpecification.parse(pairSpec() + "\norder a\n"));
        assertThrows(IllegalArgumentException.class, () -> MatrixSpecification.parse(
                pairSpec().replace("jfr=false", "jfr=false\nbackend=software")));
    }

    @Test
    void omittedBackendStaysPrismAndDeclaredBackendIsRecorded() {
        MatrixSpecification omitted = MatrixSpecification.parse(pairSpec());
        assertEquals("prism", omitted.backend);
        assertFalse(omitted.backendDeclared);
        MatrixSpecification declared = MatrixSpecification.parse(pairSpec().replace("jfr=false", "jfr=false\nbackend=headless"));
        assertEquals("headless", declared.backend);
        assertTrue(declared.backendDeclared);
        assertTrue(MatrixSpecification.plan(declared).contains("backend=headless"));
        assertEquals("prism", MatrixRunner.resolveBackend(Map.of(), omitted));
        assertEquals("headless", MatrixRunner.resolveBackend(
                Map.of("backend-raw", "headless", "backend-supplied", "yes"), omitted));
        IllegalArgumentException mismatch = assertThrows(IllegalArgumentException.class, () -> MatrixRunner.resolveBackend(
                Map.of("backend-raw", "prism", "backend-supplied", "yes"), declared));
        assertTrue(mismatch.getMessage().contains("does not match"));
        assertTrue(mismatch.getMessage().contains("No server or client was launched"));
    }

    @Test
    void declaredHeadlessBackendIsAppliedBeforeASessionStarts(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        FakeSessions sessions = new FakeSessions(project);
        sessions.means.add("4.000");
        sessions.means.add("10.000");
        String spec = pairSpec().replace("jfr=false", "jfr=false\nbackend=headless");
        ClientBenchmark.Options headless = harness.options.withBackend("headless");
        MatrixRunner.Outcome outcome = MatrixRunner.run(
                headless, spec, null, sessions, ExecutionIdentity.capture(headless, MatrixSpecification.parse(spec), spec));
        assertEquals("completed", outcome.status, Files.readString(outcome.directory.resolve("cells.tsv")));
        String identity = Files.readString(outcome.directory.resolve("identity.properties"));
        assertTrue(identity.contains("backend=headless"));
        assertTrue(identity.contains("windowWidth=854"));
        assertTrue(identity.contains("fpsLimit=30"));
        assertTrue(Files.readString(outcome.directory.resolve("plan.properties")).contains("backend=headless"));
        String manifest = Files.readString(
                project.resolve("run/benchmarks/sessions").resolve(sessions.sessionIds.get(0)).resolve("client-manifest.properties"));
        assertTrue(manifest.contains("backend=headless"));
        assertTrue(manifest.contains("windowWidth=854"));
        assertTrue(manifest.contains("benchmarkEvidence=true"));
        assertTrue(identity.contains("minecraftJarSha256="));
        assertTrue(identity.contains("gameJarSha256="));
        assertTrue(manifest.contains("gameJarSha256="));
    }

    @Test
    void headlessAcceptanceRejectsMissingNativeEvidence(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        FakeSessions sessions = new FakeSessions(project);
        sessions.dropNativeMaps = true;
        sessions.means.add("4.000");
        sessions.means.add("10.000");
        String spec = pairSpec().replace("jfr=false", "jfr=false\nbackend=headless");
        ClientBenchmark.Options headless = harness.options.withBackend("headless");
        MatrixRunner.Outcome outcome = MatrixRunner.run(
                headless, spec, null, sessions, ExecutionIdentity.capture(headless, MatrixSpecification.parse(spec), spec));
        assertEquals("incomplete", outcome.status);
        assertTrue(Files.readString(outcome.directory.resolve("cells.tsv")).contains("headless-native"));
    }

    @Test
    void mixedBackendsAreIncompatible() {
        MatrixSpecification spec = MatrixSpecification.parse(pairSpec());
        MatrixEvidence.Observation left = observation("a", false, "3.000");
        MatrixEvidence.Observation right = new MatrixEvidence.Observation(
                "b", 1, "session", true, "none", "completed", "connected-idle", "off",
                false, 2L, 5L, "abc", "def", "headless", Map.of("meanMspt", "4.000"));
        List<MatrixEvidence.PairResult> withheld = MatrixEvidence.pairs(spec, Map.of("a", left, "b", right));
        assertEquals("incompatible", withheld.get(0).status);
        assertEquals("backend", withheld.get(0).reason);
    }

    @Test
    void m22SpecificationKeepsExplicitPairsAndChronologicalOrder() throws Exception {
        String text = Files.readString(Path.of("docs/benchmarks/examples/m22-chronological-order.matrix"), StandardCharsets.UTF_8);
        MatrixSpecification spec = MatrixSpecification.parse(text);
        assertEquals(12, spec.order.size());
        assertEquals(List.of("idle-on-1", "idle-off-1", "move-on-1", "move-off-1"), spec.order.subList(0, 4));
        assertEquals("idle-on-2", spec.pairs.get("idle-2").cellA);
        assertEquals("idle-off-2", spec.pairs.get("idle-2").cellB);
        assertTrue(spec.order.indexOf("idle-off-2") < spec.order.indexOf("idle-on-2"));
        assertEquals("lookup-on", spec.cells.get("idle-on-1").configurationId);
        assertEquals("current", spec.configurations.get("lookup-on").artifact);
        assertFalse(text.contains("loaded-chunk-lookup") && spec.order.equals(List.of("lookup-on", "lookup-off")));
    }

    @Test
    void runsCellsInDeclaredOrderAndRecordsTheAllocatedSession(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        FakeSessions sessions = new FakeSessions(project);
        sessions.means.add("4.000");
        sessions.means.add("10.000");
        MatrixRunner.Outcome outcome = MatrixRunner.run(
                harness.options, bThenA(), null, sessions, harness.identity(bThenA()));
        assertEquals(List.of("off", "on"), sessions.configurations);
        assertEquals(2, sessions.calls.get());
        assertEquals("completed", outcome.status, Files.readString(outcome.directory.resolve("cells.tsv")));
        String pairs = Files.readString(outcome.directory.resolve("pairs.tsv"));
        Map<String, String> difference = column(pairs, "metric", "meanMspt");
        assertEquals("6.000", difference.get("difference"));
        assertEquals("B-then-A", difference.get("executionOrder"));
        assertEquals("B-then-A", difference.get("acceptedOrder"));
        assertEquals("10.000", difference.get("valueA"));
        assertEquals("4.000", difference.get("valueB"));
        Path association = outcome.directory.resolve("cells/a/attempt-1.association.properties");
        String stored = Files.readString(association);
        assertTrue(stored.contains("session=" + sessions.sessionIds.get(1)));
        assertTrue(sessions.associationVisibleAtRun.get(1));
        Path session = project.resolve("run/benchmarks/sessions").resolve(sessions.sessionIds.get(1));
        assertTrue(Files.isDirectory(session));
        assertFalse(session.startsWith(outcome.directory));
    }

    @Test
    void continuationKeepsPlannedOrderWhenTheAcceptedSessionOrderDiffers(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        FakeSessions first = new FakeSessions(project);
        first.modes.add("fail");
        first.modes.add("accept");
        first.means.add("10.000");
        first.means.add("4.000");
        MatrixRunner.Outcome failed = MatrixRunner.run(
                harness.options, pairSpec(), null, first, harness.identity(pairSpec()));
        assertEquals("incomplete", failed.status);
        FakeSessions second = new FakeSessions(project);
        second.means.add("8.000");
        MatrixRunner.Outcome continued = MatrixRunner.run(
                harness.options, null, failed.matrixId, second, harness.identity(pairSpec()));
        assertEquals("completed", continued.status);
        assertTrue(Files.isRegularFile(failed.directory.resolve("cells/a/attempt-1.result.properties")));
        assertTrue(Files.isRegularFile(failed.directory.resolve("cells/a/attempt-2.result.properties")));
        String plan = Files.readString(continued.directory.resolve("plan.properties"));
        assertEquals("A-then-B", value(plan, "pair.idle.executionOrder"));
        Map<String, String> row = column(Files.readString(continued.directory.resolve("pairs.tsv")), "metric", "meanMspt");
        assertEquals("A-then-B", row.get("executionOrder"));
        assertEquals("B-then-A", row.get("acceptedOrder"));
        assertTrue(row.get("sessionB").compareTo(row.get("sessionA")) < 0);
        assertEquals("8.000", row.get("valueA"));
        assertEquals("4.000", row.get("valueB"));
        assertEquals("4.000", row.get("difference"));
        String summary = Files.readString(continued.directory.resolve("summary.properties"));
        assertEquals("value(cellA)-value(cellB)", value(summary, "differenceSign"));
        assertEquals("planned-cell-order", value(summary, "executionOrder"));
        assertEquals("chronology-of-accepted-session-ids", value(summary, "acceptedOrder"));
    }

    @Test
    void isolatesDirectoriesAndPreservesAttempts(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        FakeSessions first = new FakeSessions(project);
        first.modes.add("fail");
        first.modes.add("accept");
        first.means.add("10.000");
        first.means.add("4.000");
        MatrixRunner.Outcome failed = MatrixRunner.run(
                harness.options, pairSpec(), null, first, harness.identity(pairSpec()));
        assertEquals("incomplete", failed.status);
        FakeSessions second = new FakeSessions(project);
        second.means.add("8.000");
        MatrixRunner.Outcome continued = MatrixRunner.run(
                harness.options, null, failed.matrixId, second, harness.identity(pairSpec()));
        assertEquals("completed", continued.status, Files.readString(continued.directory.resolve("cells.tsv")));
        assertEquals(failed.directory, continued.directory);
        assertTrue(Files.isRegularFile(failed.directory.resolve("cells/a/attempt-1.result.properties")));
        assertTrue(Files.isRegularFile(failed.directory.resolve("cells/a/attempt-2.association.properties")));
        String attempt1 = Files.readString(failed.directory.resolve("cells/a/attempt-1.association.properties"));
        String attempt2 = Files.readString(failed.directory.resolve("cells/a/attempt-2.association.properties"));
        assertTrue(attempt1.contains("cell=a"));
        assertTrue(attempt2.contains("cell=a"));
        assertFalse(attempt1.equals(attempt2));
        MatrixRunner.Outcome other = MatrixRunner.run(
                harness.options, pairSpec(), null, new FakeSessions(project), harness.identity(pairSpec()));
        assertFalse(other.matrixId.equals(failed.matrixId));
        assertTrue(Files.isRegularFile(failed.directory.resolve("specification.matrix")));
    }

    @Test
    void continuationSkipsAcceptedCellsAndReconcilesAMissingResult(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        FakeSessions first = new FakeSessions(project);
        first.means.add("10.000");
        first.means.add("4.000");
        MatrixRunner.Outcome outcome = MatrixRunner.run(
                harness.options, pairSpec(), null, first, harness.identity(pairSpec()));
        Files.delete(outcome.directory.resolve("cells/a/attempt-1.result.properties"));
        Files.delete(outcome.directory.resolve("cells/b/attempt-1.result.properties"));
        FakeSessions second = new FakeSessions(project);
        MatrixRunner.Outcome continued = MatrixRunner.run(
                harness.options, pairSpec(), outcome.matrixId, second, harness.identity(pairSpec()));
        assertEquals(0, second.calls.get());
        assertEquals("completed", continued.status, Files.readString(continued.directory.resolve("cells.tsv")));
        assertEquals("accepted", value(Files.readString(outcome.directory.resolve("cells/a/attempt-1.result.properties")), "acceptance"));
        assertTrue(Files.readString(outcome.directory.resolve("matrix.log")).contains("reconciled cell a"));
    }

    @Test
    void continuationRefusesADifferentExecutionIdentity(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        FakeSessions first = new FakeSessions(project);
        first.means.add("10.000");
        first.means.add("4.000");
        MatrixRunner.Outcome outcome = MatrixRunner.run(
                harness.options, pairSpec(), null, first, harness.identity(pairSpec()));
        Files.writeString(project.resolve("inputs/gabbro.jar"), "changed", StandardCharsets.UTF_8);
        FakeSessions second = new FakeSessions(project);
        IllegalStateException refused = assertThrows(IllegalStateException.class, () -> MatrixRunner.run(
                harness.options, null, outcome.matrixId, second, harness.identity(pairSpec())));
        assertTrue(refused.getMessage().contains("gabbroJarSha256"));
        assertTrue(refused.getMessage().contains("No server or client was launched"));
        assertEquals(0, second.calls.get());
    }

    @Test
    void rejectsMalformedMetricsLifecycleAndWorkloadEvidence(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        FakeSessions missing = new FakeSessions(project);
        missing.modes.add("missing-metric");
        missing.means.add("10.000");
        missing.means.add("4.000");
        MatrixRunner.Outcome metric = MatrixRunner.run(
                harness.options, pairSpec(), null, missing, harness.identity(pairSpec()));
        String cells = Files.readString(metric.directory.resolve("cells.tsv"));
        assertTrue(cells.contains("missing-metric:meanMspt"));
        assertTrue(cells.contains("\tabsent\t"));
        assertFalse(column(Files.readString(metric.directory.resolve("pairs.tsv")), "status", "incomplete").get("difference").equals("0"));
        assertEquals("", column(Files.readString(metric.directory.resolve("pairs.tsv")), "status", "incomplete").get("difference"));

        FakeSessions shifted = new FakeSessions(project);
        shifted.modes.add("shifted");
        shifted.means.add("1.000");
        MatrixRunner.Outcome shift = MatrixRunner.run(
                harness.options, pairSpec(), null, shifted, harness.identity(pairSpec()));
        assertTrue(Files.readString(shift.directory.resolve("cells.tsv")).contains("shifted-record"));

        FakeSessions failed = new FakeSessions(project);
        failed.modes.add("fail");
        failed.means.add("1.000");
        failed.means.add("1.000");
        MatrixRunner.Outcome lifecycle = MatrixRunner.run(
                harness.options, pairSpec(), null, failed, harness.identity(pairSpec()));
        assertTrue(Files.readString(lifecycle.directory.resolve("cells.tsv")).contains("server-shutdown"));

        FakeSessions route = new FakeSessions(project);
        route.modes.add("waypoint");
        route.means.add("1.000");
        route.means.add("1.000");
        MatrixRunner.Outcome order = MatrixRunner.run(
                harness.options, spawnSpec(), null, route, harness.identity(spawnSpec()));
        assertTrue(Files.readString(order.directory.resolve("cells.tsv")).contains("waypoint-order"));

        FakeSessions fence = new FakeSessions(project);
        fence.modes.add("fence");
        fence.means.add("1.000");
        fence.means.add("1.000");
        MatrixRunner.Outcome bounds = MatrixRunner.run(
                harness.options, spawnSpec(), null, fence, harness.identity(spawnSpec()));
        assertTrue(Files.readString(bounds.directory.resolve("cells.tsv")).contains("fence"));
    }

    @Test
    void explicitArtifactsLaunchVerifiedJarsAndAcceptAPlannedHashDifference(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        Path candidate = project.resolve("inputs/candidate.jar");
        Path control = project.resolve("inputs/control.jar");
        Files.writeString(candidate, "candidate-bytes", StandardCharsets.UTF_8);
        Files.writeString(control, "control-bytes", StandardCharsets.UTF_8);
        String candidateSha = BenchmarkFiles.sha256(candidate);
        String controlSha = BenchmarkFiles.sha256(control);
        String candidateRevision = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        String controlRevision = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
        String spec = explicitSpec(candidate, candidateSha, candidateRevision, control, controlSha, controlRevision);
        FakeSessions sessions = new FakeSessions(project);
        sessions.means.add("3.000");
        sessions.means.add("4.000");
        MatrixRunner.Outcome outcome = MatrixRunner.run(
                harness.options, spec, null, sessions, harness.identity(spec));
        assertEquals("completed", outcome.status, Files.readString(outcome.directory.resolve("cells.tsv")));
        assertEquals(List.of(candidate, control), sessions.launchedJars);
        String association = Files.readString(outcome.directory.resolve("cells/a/attempt-1.association.properties"));
        assertTrue(association.contains("artifact=explicit"));
        assertTrue(association.contains("artifactSha256=" + candidateSha));
        assertTrue(association.contains("artifactRevision=" + candidateRevision));
        String manifest = Files.readString(
                project.resolve("run/benchmarks/sessions").resolve(sessions.sessionIds.get(0)).resolve("client-manifest.properties"));
        assertTrue(manifest.contains("gabbroJarSha256=" + candidateSha));
        assertTrue(manifest.contains("gabbroArtifact=explicit"));
        assertTrue(manifest.contains("gabbroArtifactRevision=" + candidateRevision));
        Map<String, String> row = column(Files.readString(outcome.directory.resolve("pairs.tsv")), "metric", "meanMspt");
        assertEquals("comparable", row.get("status"));
        assertEquals("A-then-B", row.get("executionOrder"));
        assertEquals("A-then-B", row.get("acceptedOrder"));
        assertEquals("-1.000", row.get("difference"));
        String summary = Files.readString(outcome.directory.resolve("summary.properties"));
        assertEquals("cross-artifact", value(summary, "comparisonMode"));
        assertEquals("planned", value(summary, "crossArtifact"));
        assertEquals("planned-cell-order", value(summary, "executionOrder"));
        assertEquals("chronology-of-accepted-session-ids", value(summary, "acceptedOrder"));
        String identity = Files.readString(outcome.directory.resolve("identity.properties"));
        assertEquals("cross-artifact", value(identity, "comparisonMode"));
        assertTrue(value(identity, "artifactPlan").contains("on=explicit:" + candidateSha + ":" + candidateRevision));
        assertTrue(value(identity, "artifactPlan").contains("off=explicit:" + controlSha + ":" + controlRevision));
        assertTrue(value(identity, "testkitJarSha256").matches("[0-9a-f]{64}"));
        assertTrue(value(identity, "upstreamJarSha256").matches("[0-9a-f]{64}"));
        assertFalse(value(identity, "upstreamJarSha256").equals(candidateSha));

        FakeSessions continued = new FakeSessions(project);
        MatrixRunner.Outcome again = MatrixRunner.run(
                harness.options, null, outcome.matrixId, continued, harness.identity(spec));
        assertEquals("completed", again.status);
        assertEquals(0, continued.calls.get());
        assertEquals("A-then-B", value(Files.readString(again.directory.resolve("plan.properties")), "pair.idle.executionOrder"));
    }

    @Test
    void explicitArtifactRejectsAHashMismatchBeforeLaunch(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        Path candidate = project.resolve("inputs/candidate.jar");
        Path control = project.resolve("inputs/control.jar");
        Files.writeString(candidate, "candidate-bytes", StandardCharsets.UTF_8);
        Files.writeString(control, "control-bytes", StandardCharsets.UTF_8);
        String spec = explicitSpec(
                candidate,
                "0000000000000000000000000000000000000000000000000000000000000000",
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                control,
                BenchmarkFiles.sha256(control),
                "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        FakeSessions sessions = new FakeSessions(project);
        IllegalStateException refused = assertThrows(IllegalStateException.class, () -> harness.identity(spec));
        assertTrue(refused.getMessage().contains("SHA-256"));
        assertTrue(refused.getMessage().contains("No server or client was launched"));
        assertEquals(0, sessions.calls.get());
        assertThrows(IllegalArgumentException.class, () -> MatrixSpecification.parse(
                spec.replace("artifactSha256=0000000000000000000000000000000000000000000000000000000000000000", "artifactSha256=short")));
        Files.delete(control);
        String missing = explicitSpec(
                candidate,
                BenchmarkFiles.sha256(candidate),
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                control,
                BenchmarkFiles.sha256(candidate),
                "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        IllegalStateException absent = assertThrows(IllegalStateException.class, () -> harness.identity(missing));
        assertTrue(absent.getMessage().contains("missing"));
        assertTrue(absent.getMessage().contains("No server or client was launched"));
    }

    @Test
    void installedGabbroJarHashIsTheCopiedFileAndMustMatchTheConfiguration(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        Path candidate = project.resolve("inputs/candidate.jar");
        Files.writeString(candidate, "candidate-bytes", StandardCharsets.UTF_8);
        String candidateSha = BenchmarkFiles.sha256(candidate);
        String revision = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        ClientBenchmark.Options selected = harness.options.withServerArtifact(candidate, "explicit", revision, candidateSha);
        ClientBenchmark.Allocation allocation = ClientBenchmark.allocate(selected, null);
        Path workDir = allocation.sessionDir.resolve("run-1");
        String installedSha = ClientBenchmark.installGabbroJar(selected, workDir);
        Path installed = workDir.resolve("mods").resolve("gabbro.jar");
        assertEquals(candidateSha, installedSha);
        assertEquals(candidateSha, BenchmarkFiles.sha256(installed));
        Files.writeString(candidate, "replaced-after-copy", StandardCharsets.UTF_8);
        assertEquals(installedSha, BenchmarkFiles.sha256(installed));
        assertFalse(installedSha.equals(BenchmarkFiles.sha256(candidate)));
        ClientBenchmark.recordInstalledGabbroSha256(allocation.sessionDir, installedSha);
        String manifest = Files.readString(allocation.sessionDir.resolve("client-manifest.properties"));
        assertTrue(manifest.contains("gabbroJarSha256=" + installedSha));
        assertFalse(manifest.contains("gabbroJarSha256=" + BenchmarkFiles.sha256(candidate)));

        Path rejectedWork = allocation.sessionDir.resolve("run-rejected");
        ClientBenchmark.Options wrong = harness.options.withServerArtifact(
                candidate,
                "explicit",
                revision,
                "0000000000000000000000000000000000000000000000000000000000000000");
        IllegalStateException refused = assertThrows(
                IllegalStateException.class, () -> ClientBenchmark.installGabbroJar(wrong, rejectedWork));
        Path rejectedJar = rejectedWork.resolve("mods").resolve("gabbro.jar");
        assertTrue(refused.getMessage().contains(rejectedJar.toString()));
        assertTrue(refused.getMessage().contains(BenchmarkFiles.sha256(rejectedJar)));
        assertTrue(refused.getMessage().contains("No server or client was launched"));

        String processSha = BenchmarkFiles.sha256(harness.options.gabbroJar);
        ClientBenchmark.Options current = harness.options.withServerArtifact(
                harness.options.gabbroJar, "current", "none", processSha);
        Path currentWork = allocation.sessionDir.resolve("run-current");
        assertEquals(processSha, ClientBenchmark.installGabbroJar(current, currentWork));
        assertEquals(processSha, BenchmarkFiles.sha256(currentWork.resolve("mods").resolve("gabbro.jar")));
    }

    @Test
    void continuationRejectsAReplacedExplicitArtifact(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        Path candidate = project.resolve("inputs/candidate.jar");
        Path control = project.resolve("inputs/control.jar");
        Files.writeString(candidate, "candidate-bytes", StandardCharsets.UTF_8);
        Files.writeString(control, "control-bytes", StandardCharsets.UTF_8);
        String spec = explicitSpec(
                candidate,
                BenchmarkFiles.sha256(candidate),
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                control,
                BenchmarkFiles.sha256(control),
                "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        FakeSessions first = new FakeSessions(project);
        first.means.add("3.000");
        first.means.add("4.000");
        MatrixRunner.Outcome outcome = MatrixRunner.run(
                harness.options, spec, null, first, harness.identity(spec));
        assertEquals("completed", outcome.status);
        Files.writeString(candidate, "replaced-bytes", StandardCharsets.UTF_8);
        FakeSessions second = new FakeSessions(project);
        IllegalStateException refused = assertThrows(IllegalStateException.class, () -> MatrixRunner.run(
                harness.options, null, outcome.matrixId, second, harness.identity(spec)));
        assertTrue(refused.getMessage().contains("SHA-256"));
        assertTrue(refused.getMessage().contains("No server or client was launched"));
        assertEquals(0, second.calls.get());
    }

    @Test
    void sameArtifactPairsStillRejectAnUnplannedJarDifference() {
        MatrixSpecification spec = MatrixSpecification.parse(pairSpec());
        MatrixEvidence.Observation left = observation("a", false, "3.000", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
        MatrixEvidence.Observation right = observation("b", false, "4.000", "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        List<MatrixEvidence.PairResult> unplanned = MatrixEvidence.pairs(spec, Map.of("a", left, "b", right));
        assertEquals("incompatible", unplanned.get(0).status);
        assertEquals("artifact-identity", unplanned.get(0).reason);
        assertEquals("A-then-B", unplanned.get(0).executionOrder);

        String swapped = explicitSpec(
                Path.of("candidate.jar"),
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                Path.of("control.jar"),
                "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb",
                "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        MatrixSpecification cross = MatrixSpecification.parse(swapped);
        MatrixEvidence.Observation swappedLeft = observation(
                "a", false, "3.000", "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb");
        List<MatrixEvidence.PairResult> exchanged = MatrixEvidence.pairs(cross, Map.of("a", swappedLeft, "b", right));
        assertEquals("artifact-identity", exchanged.get(0).reason);
        List<MatrixEvidence.PairResult> planned = MatrixEvidence.pairs(cross, Map.of("a", left, "b", right));
        assertEquals("comparable", planned.get(0).status);
        assertEquals("-1.000", planned.get(0).metrics.get(0).difference);

        FakeSessions ignored = new FakeSessions(Path.of("."));
        assertEquals(0, ignored.calls.get());
    }

    @Test
    void shortSpawnWindowDoesNotRequireSixLaps(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        FakeSessions sessions = new FakeSessions(project);
        sessions.means.add("3.000");
        sessions.means.add("4.000");
        MatrixRunner.Outcome outcome = MatrixRunner.run(
                harness.options, spawnSpec(), null, sessions, harness.identity(spawnSpec()));
        assertEquals("completed", outcome.status, Files.readString(outcome.directory.resolve("cells.tsv")));
        assertEquals("-1.000", column(Files.readString(outcome.directory.resolve("pairs.tsv")), "metric", "meanMspt").get("difference"));
    }

    @Test
    void aggregatesPairsWithoutMixingProfiledObservations() {
        MatrixEvidence.Metric unprofiled = new MatrixEvidence.Metric("meanMspt", "10.000", "4.000", "6.000");
        MatrixEvidence.Metric profiled = new MatrixEvidence.Metric("meanMspt", "3.000", "1.000", "2.000");
        MatrixEvidence.PairResult first = pair("p1", false, List.of(unprofiled));
        MatrixEvidence.PairResult second = pair("p2", false, List.of(
                new MatrixEvidence.Metric("meanMspt", "8.000", "5.000", "3.000")));
        MatrixEvidence.PairResult recorded = pair("p3", true, List.of(profiled));
        String summary = MatrixEvidence.summary(List.of(first, second, recorded));
        assertTrue(summary.contains("classification=not-evaluated"));
        assertTrue(summary.contains("differenceSign=value(cellA)-value(cellB)"));
        assertTrue(summary.contains("group.1.jfr=false"));
        assertTrue(summary.contains("group.1.metric.meanMspt.median=4.5"));
        assertTrue(summary.contains("group.1.metric.meanMspt.minimum=3.000"));
        assertTrue(summary.contains("group.1.metric.meanMspt.maximum=6.000"));
        assertTrue(summary.contains("group.2.jfr=true"));
        assertTrue(summary.contains("group.2.metric.meanMspt.median=2.000"));
        assertFalse(summary.contains("group.1.metric.meanMspt.median=4\n") || summary.contains("median=3.666"));
        MatrixEvidence.Observation profiledCell = observation("a", true, "10.000");
        MatrixEvidence.Observation plainCell = observation("b", false, "4.000");
        MatrixSpecification spec = MatrixSpecification.parse(pairSpec());
        List<MatrixEvidence.PairResult> withheld = MatrixEvidence.pairs(spec, Map.of("a", profiledCell, "b", plainCell));
        assertEquals("incompatible", withheld.get(0).status);
        assertEquals("profiled-and-unprofiled", withheld.get(0).reason);
        assertTrue(withheld.get(0).metrics.isEmpty());
    }

    @Test
    void lockIsExclusiveAndHeldAroundTheSession(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        Path lock = project.resolve("run/benchmarks/benchmark.lock");
        FakeSessions sessions = new FakeSessions(project);
        try (BenchmarkLock held = BenchmarkLock.acquire(lock)) {
            IllegalStateException busy = assertThrows(IllegalStateException.class, () -> MatrixRunner.run(
                    harness.options, pairSpec(), null, sessions, harness.identity(pairSpec())));
            assertTrue(busy.getMessage().contains("sequential"));
            assertTrue(held != null);
        }
        assertEquals(0, sessions.calls.get());
        FakeSessions nested = new FakeSessions(project);
        nested.means.add("10.000");
        nested.means.add("4.000");
        nested.checkLock = lock;
        MatrixRunner.Outcome outcome = MatrixRunner.run(
                harness.options, pairSpec(), null, nested, harness.identity(pairSpec()));
        assertEquals("completed", outcome.status);
        assertEquals(2, nested.lockObserved.get());
    }

    @Test
    void invalidSpecificationDoesNotAllocateASession(@TempDir Path project) throws Exception {
        Harness harness = Harness.open(project);
        FakeSessions sessions = new FakeSessions(project);
        assertThrows(IllegalArgumentException.class, () -> MatrixRunner.run(
                harness.options, "format=1\n", null, sessions, harness.identity(pairSpec())));
        assertEquals(0, sessions.calls.get());
        assertEquals(0, Files.exists(project.resolve("run/benchmarks/sessions"))
                ? Files.list(project.resolve("run/benchmarks/sessions")).count()
                : 0L);
    }

    private static MatrixEvidence.PairResult pair(String id, boolean jfr, List<MatrixEvidence.Metric> metrics) {
        return new MatrixEvidence.PairResult(
                id,
                "comparable",
                "none",
                "a",
                "b",
                "s1",
                "s2",
                "connected-idle",
                "on",
                "off",
                "current",
                "current",
                jfr,
                "A-then-B",
                "A-then-B",
                2L,
                5L,
                metrics);
    }

    private static MatrixEvidence.Observation observation(String cell, boolean jfr, String mean) {
        return observation(cell, jfr, mean, "abc");
    }

    private static MatrixEvidence.Observation observation(String cell, boolean jfr, String mean, String gabbroJarSha256) {
        Map<String, String> metrics = new LinkedHashMap<>();
        metrics.put("meanMspt", mean);
        return new MatrixEvidence.Observation(
                cell, 1, "session", true, "none", "completed", "connected-idle", cell.equals("a") ? "on" : "off",
                jfr, 2L, 5L, gabbroJarSha256, "def", "prism", metrics);
    }

    private static String explicitSpec(
            Path candidate,
            String candidateSha,
            String candidateRevision,
            Path control,
            String controlSha,
            String controlRevision) {
        return """
                format=1
                warmupSeconds=2
                measureSeconds=5
                jfr=false

                configuration on
                serverProperties=gabbro.optimization.loaded-chunk-lookup=true
                artifact=explicit
                artifactPath=%s
                artifactSha256=%s
                artifactRevision=%s

                configuration off
                serverProperties=gabbro.optimization.loaded-chunk-lookup=true
                artifact=explicit
                artifactPath=%s
                artifactSha256=%s
                artifactRevision=%s

                workload connected-idle
                minLaps=0
                maxLaps=0
                maxFenceViolations=0
                requireNoGeneration=true

                cell a configuration=on workload=connected-idle
                cell b configuration=off workload=connected-idle
                pair idle a=a b=b
                order a
                order b
                """.formatted(
                candidate.toString().replace('\\', '/'),
                candidateSha,
                candidateRevision,
                control.toString().replace('\\', '/'),
                controlSha,
                controlRevision);
    }

    private static Map<String, String> column(String table, String key, String expected) {
        String[] lines = table.split("\\R");
        String[] header = lines[0].split("\t", -1);
        for (int index = 1; index < lines.length; index++) {
            String[] values = lines[index].split("\t", -1);
            Map<String, String> row = new LinkedHashMap<>();
            for (int column = 0; column < header.length && column < values.length; column++) {
                row.put(header[column], values[column]);
            }
            if (expected.equals(row.get(key))) {
                return row;
            }
        }
        throw new AssertionError("no row with " + key + "=" + expected + " in\n" + table);
    }

    private static String value(String properties, String key) {
        for (String line : properties.split("\\R")) {
            if (line.startsWith(key + "=")) {
                return line.substring(key.length() + 1);
            }
        }
        return "";
    }

    private static String pairSpec() {
        return """
                format=1
                warmupSeconds=2
                measureSeconds=5
                jfr=false

                configuration on
                serverProperties=gabbro.optimization.loaded-chunk-lookup=true
                artifact=current

                configuration off
                serverProperties=gabbro.optimization.loaded-chunk-lookup=false
                artifact=current

                workload connected-idle
                minLaps=0
                maxLaps=0
                minClientTicks=1
                maxFenceViolations=0
                requireNoGeneration=true

                cell a configuration=on workload=connected-idle
                cell b configuration=off workload=connected-idle
                pair idle a=a b=b
                order a
                order b
                """;
    }

    private static String bThenA() {
        return pairSpec().replace("order a\norder b", "order b\norder a");
    }

    private static String spawnSpec() {
        return """
                format=1
                warmupSeconds=2
                measureSeconds=5
                jfr=false

                configuration on
                serverProperties=gabbro.optimization.loaded-chunk-lookup=true
                artifact=current

                configuration off
                serverProperties=gabbro.optimization.loaded-chunk-lookup=false
                artifact=current

                workload spawn-neighborhood
                requireWaypointOrder=true
                minClientTicks=1
                maxFenceViolations=0
                requireNoGeneration=true

                cell a configuration=on workload=spawn-neighborhood
                cell b configuration=off workload=spawn-neighborhood
                pair move a=a b=b
                order a
                order b
                """;
    }

    private static final class Harness {
        final ClientBenchmark.Options options;

        private Harness(ClientBenchmark.Options options) {
            this.options = options;
        }

        static Harness open(Path project) throws Exception {
            Files.createDirectories(project.resolve("inputs"));
            Files.writeString(project.resolve(".gitignore"), "/run/\n/inputs/\n", StandardCharsets.UTF_8);
            for (String name : List.of("upstream.jar", "babric.zip", "gabbro.jar", "testkit.jar", "client.jar", "instance.zip", "prism.exe")) {
                Files.writeString(project.resolve("inputs").resolve(name), name, StandardCharsets.UTF_8);
            }
            Files.createDirectories(project.resolve("upstream/jars"));
            Files.writeString(project.resolve("upstream/jars/minecraft.b1.7.3.client.jar"), "vanilla", StandardCharsets.UTF_8);
            Files.createDirectories(project.resolve("run/headless/game"));
            Files.writeString(project.resolve("run/headless/game/bta-8.0.1.jar"), "merged", StandardCharsets.UTF_8);
            Path level = project.resolve("run/benchmarks/fixtures").resolve(ClientBenchmark.FIXTURE).resolve("baseline/level.dat");
            Files.createDirectories(level.getParent());
            Files.writeString(level, "fixture", StandardCharsets.UTF_8);
            Files.createDirectories(project.resolve("inputs/prism"));
            git(project, "init");
            git(project, "add", ".gitignore");
            git(project, "-c", "user.email=matrix@example.com", "-c", "user.name=Matrix", "-c", "commit.gpgsign=false", "commit", "-m", "init");
            Path java = javaExecutable();
            ClientBenchmark.Options options = ClientBenchmark.Options.materialize(
                    project,
                    java,
                    project.resolve("inputs/upstream.jar"),
                    project.resolve("inputs/babric.zip"),
                    project.resolve("inputs/gabbro.jar"),
                    project.resolve("inputs/testkit.jar"),
                    project.resolve("inputs/client.jar"),
                    project.resolve("inputs/instance.zip"),
                    project.resolve("inputs/prism.exe"),
                    project.resolve("inputs/prism"),
                    project.resolve("inputs/prism"),
                    java);
            return new Harness(options);
        }

        ExecutionIdentity identity(String specification) {
            return ExecutionIdentity.capture(options, MatrixSpecification.parse(specification), specification);
        }

        private static Path javaExecutable() {
            Path home = Path.of(System.getProperty("java.home"));
            Path windows = home.resolve("bin/java.exe");
            if (Files.isRegularFile(windows)) {
                return windows;
            }
            return home.resolve("bin/java");
        }

        private static void git(Path directory, String... args) throws Exception {
            List<String> command = new ArrayList<>();
            command.add("git");
            command.addAll(List.of(args));
            Process process = new ProcessBuilder(command)
                    .directory(directory.toFile())
                    .redirectErrorStream(true)
                    .start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (process.waitFor() != 0) {
                throw new IllegalStateException(output);
            }
        }
    }

    private static final class FakeSessions implements MatrixRunner.SessionExecutor {
        final Path project;
        final List<String> means = new ArrayList<>();
        final List<String> modes = new ArrayList<>();
        final List<String> configurations = new ArrayList<>();
        final List<Path> launchedJars = new ArrayList<>();
        final List<String> sessionIds = new ArrayList<>();
        final List<Boolean> associationVisibleAtRun = new ArrayList<>();
        final AtomicInteger calls = new AtomicInteger();
        final AtomicInteger lockObserved = new AtomicInteger();
        Path checkLock;
        boolean dropNativeMaps;

        FakeSessions(Path project) {
            this.project = project;
        }

        @Override
        public ClientBenchmark.Allocation allocate(ClientBenchmark.Options options, ClientBenchmark.SessionAllocated listener)
                throws Exception {
            return ClientBenchmark.allocate(options, listener);
        }

        @Override
        public int run(ClientBenchmark.Options options, ClientBenchmark.Allocation allocation) throws Exception {
            int index = calls.getAndIncrement();
            sessionIds.add(allocation.sessionId);
            configurations.add(options.serverProperties.endsWith("=true") ? "on" : "off");
            launchedJars.add(options.gabbroJar);
            associationVisibleAtRun.add(associationContains(allocation.sessionId));
            if (checkLock != null) {
                IllegalStateException busy = assertThrows(IllegalStateException.class, () -> BenchmarkLock.acquire(checkLock));
                assertTrue(busy.getMessage().contains("sequential"));
                lockObserved.incrementAndGet();
            }
            String mode = index < modes.size() ? modes.get(index) : "accept";
            String mean = index < means.size() ? means.get(index) : "1.000";
            write(options, allocation, mode, mean);
            return "accept".equals(mode) ? 0 : 1;
        }

        private boolean associationContains(String sessionId) throws Exception {
            Path matrices = project.resolve("run/benchmarks/matrices");
            if (!Files.isDirectory(matrices)) {
                return false;
            }
            try (var listing = Files.walk(matrices)) {
                return listing.filter(path -> path.getFileName().toString().endsWith(".association.properties"))
                        .anyMatch(path -> {
                            try {
                                return Files.readString(path).contains("session=" + sessionId);
                            } catch (Exception exception) {
                                return false;
                            }
                        });
            }
        }

        private void write(ClientBenchmark.Options options, ClientBenchmark.Allocation allocation, String mode, String mean)
                throws Exception {
            Files.createDirectories(allocation.sessionDir.resolve("run-1"));
            boolean movement = "spawn-neighborhood".equals(options.workload);
            boolean failed = "fail".equals(mode);
            String status = failed ? "failed" : "completed";
            Map<String, String> values = new LinkedHashMap<>();
            for (String column : ClientBenchmark.summaryColumns()) {
                values.put(column, "unavailable");
            }
            values.put("run", "1");
            values.put("status", status);
            values.put("reason", failed ? "server-shutdown" : "none");
            values.put("workload", options.workload);
            values.put("warmupSeconds", Long.toString(options.warmupSeconds));
            values.put("measureSeconds", Long.toString(options.measureSeconds));
            values.put("jfr", Boolean.toString(options.jfr));
            values.put("laps", "0");
            values.put("distance", movement ? "4.000" : "1.000");
            values.put("ticks", movement ? "60" : "40");
            values.put("deviation", movement ? "0" : "unavailable");
            values.put("generation", "0");
            values.put("newRegions", "0");
            values.put("changedRegions", "0");
            String bench = "GABBRO_BENCH index=1 meanMspt=" + mean
                    + " p50=1.000 p95=2.000 p99=3.000 max=4.000 over50ms=0 effectiveTps=20.000";
            if ("missing-metric".equals(mode)) {
                bench = bench.replace("meanMspt=" + mean + " ", "");
            }
            values.put("benchLine", bench);
            StringBuilder row = new StringBuilder();
            if ("shifted".equals(mode)) {
                row.append("1\tcompleted\n");
            } else {
                for (String column : ClientBenchmark.summaryColumns()) {
                    if (row.length() > 0) {
                        row.append('\t');
                    }
                    row.append(values.get(column));
                }
                row.append('\n');
            }
            Files.writeString(
                    allocation.sessionDir.resolve("summary.tsv"),
                    ClientBenchmark.summaryHeader() + row,
                    StandardCharsets.UTF_8);
            String requested = OptimizationEvidence.requested(options.serverProperties);
            String optimization = "true".equals(requested) ? "true" : "false";
            Files.writeString(allocation.sessionDir.resolve("run-1/result.properties"),
                    "status=" + status + "\nreason=" + (failed ? "server-shutdown" : "none") + "\n"
                            + "generation=0\nnewRegions=0\nchangedRegions=0\nserverExit=" + (failed ? "1" : "0") + "\n"
                            + "serverGraceful=" + !failed + "\nclientExit=0\nclientProtocol=graceful\n"
                            + "clientForced=false\noptimization=" + optimization + "\n",
                    StandardCharsets.UTF_8);
            Files.writeString(allocation.sessionDir.resolve("run-1/gc-summary.txt"),
                    "window scope=measurement-window pauses=1 totalPauseMs=1.000 maxPauseMs=1.000\n",
                    StandardCharsets.UTF_8);
            Files.writeString(allocation.sessionDir.resolve("run-1/progress.txt"), progress(movement, mode), StandardCharsets.UTF_8);
            Files.writeString(
                    allocation.sessionDir.resolve("run-1/preparation.properties"),
                    "prepared=true\npreparedY=128.000\ncompletedY=128.000\ndigAttempts=0\ndigConfirmed=0\n",
                    StandardCharsets.UTF_8);
            if (options.headless()) {
                writeHeadlessEvidence(allocation.sessionDir.resolve("run-1"));
                if (dropNativeMaps) {
                    Files.deleteIfExists(allocation.sessionDir.resolve("run-1/client-native-maps.txt"));
                }
            }
            Files.writeString(allocation.sessionDir.resolve("status.txt"), status + "\n", StandardCharsets.UTF_8);
        }

        private static void writeHeadlessEvidence(Path work) throws Exception {
            Files.createDirectories(work.resolve("client/logs"));
            Files.writeString(
                    work.resolve("client/logs/latest.log"),
                    "GABBRO_TESTKIT_HEADLESS_WINDOW class=org.gabbromc.gabbro.testkit.client.headless.HeadlessGameWindow handle=1\n",
                    StandardCharsets.UTF_8);
            StringBuilder maps = new StringBuilder();
            for (String phase : HeadlessNativeMaps.phases()) {
                maps.append("phase=").append(phase).append('\n')
                        .append("pid=1\n")
                        .append("inspection=ok\n")
                        .append("displaySockets=none\n")
                        .append("displayEnvironment=none\n")
                        .append("softwareRasterizer=false\n\n");
            }
            Files.writeString(work.resolve("client-native-maps.txt"), maps.toString(), StandardCharsets.UTF_8);
        }

        private static String progress(boolean movement, String mode) {
            if (!movement) {
                return "PREPARED x=-8.500 y=128.000 z=48.500 dimension=0 ticks=10\n"
                        + "PROGRESS deviation=0 turn=0.000 lap=0 distance=1.537 waypoint=0 yaw=90.000 "
                        + "x=-1.000 y=128.000 z=55.000 dimension=0 ticks=20\n"
                        + "COMPLETED distance=1.000 waypoint=0 turn=0.000 yaw=90.000 lap=0 "
                        + "x=-8.500 y=128.000 z=48.500 dimension=0 ticks=40\n"
                        + "EXITING\n";
            }
            String second = "waypoint".equals(mode) ? "3" : "2";
            String fence = "fence".equals(mode)
                    ? "FAILED reason=bounds x=1.000 y=64.000 z=1.000 dimension=0 ticks=5\n"
                    : "";
            return fence
                    + "PREPARED x=-8.500 y=144.000 z=48.500 dimension=0 ticks=10\n"
                    + "PROGRESS lap=0 turn=0.000 deviation=0 yaw=-70.000 waypoint=0 distance=1.701 "
                    + "x=-15.000 y=144.000 z=45.000 dimension=0 ticks=20\n"
                    + "MOVING lap=0 turn=15.000 deviation=0 yaw=-55.000 waypoint=1 distance=2.000 "
                    + "x=-8.000 y=128.000 z=48.000 dimension=0 ticks=1\n"
                    + "PROGRESS waypoint=" + second + " lap=0 distance=3.000 deviation=0 yaw=90.000 turn=0.000 "
                    + "x=-20.000 y=128.000 z=48.000 dimension=0 ticks=40\n"
                    + "COMPLETED waypoint=" + second + " lap=0 distance=4.000 deviation=0 yaw=1.000 turn=0.000 "
                    + "x=-25.000 y=128.000 z=50.000 dimension=0 ticks=60\n"
                    + "EXITING\n";
        }
    }
}
