package org.gabbromc.gabbro.harness.bench;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.gabbromc.gabbro.DurationLimits;
import org.gabbromc.gabbro.ProfileSession;
import org.gabbromc.gabbro.harness.SessionPaths;
import org.gabbromc.gabbro.testkit.ControlLines;
import org.gabbromc.gabbro.testkit.GenerationEvidence;
import org.gabbromc.gabbro.testkit.ServerProperties;
import org.gabbromc.gabbro.testkit.WorkloadCatalog;

/**
 * One unattended connected-player session. The server measurement window stays the one
 * Gabbro already records. This driver only starts and stops the client around that window.
 * Walking and idle both begin when warmup is armed and continue until the window closes.
 */
public final class ClientBenchmark {
    static final String FIXTURE = "20261212T145620273Z-3e99910e-prep";
    static final String PORT = "35583";
    private static final long HELLO_MS = 240_000L;
    private static final long READY_MS = 180_000L;
    private static final long PREPARE_MS = 90_000L;
    private static final long STOP_MS = 20_000L;
    private static final long DISCONNECT_MS = 30_000L;

    private ClientBenchmark() {
    }

    public static void main(String[] args) {
        try {
            System.exit(execute(args));
        } catch (Exception exception) {
            String message = exception.getMessage() == null ? exception.toString() : exception.getMessage();
            System.err.println(message);
            exception.printStackTrace(System.err);
            System.exit(1);
        }
    }

    static int execute(String[] args) throws Exception {
        Options options = Options.parse(args);
        if (options.headless()) {
            HeadlessNativeMaps.requireSupportedPlatform();
        }
        Path lockPath = options.projectDir.resolve("run/benchmarks/benchmark.lock");
        BenchmarkLock lock = BenchmarkLock.acquire(lockPath);
        boolean release = true;
        Run run = new Run();
        try {
            log("Benchmark lock acquired " + lockPath);
            if (options.headless()) {
                HeadlessLibraries.prepareGameJar(
                        options.projectDir,
                        options.projectDir.resolve("upstream/jars/minecraft.b1.7.3.client.jar"),
                        options.clientJar);
            }
            Allocation allocation = allocate(options, run, null);
            return runAllocated(options, allocation);
        } catch (Exception failure) {
            if (run.sessionDir != null) {
                writeStatus(run.sessionDir, "failed");
            }
            throw failure;
        } finally {
            try {
                cleanup(run);
            } catch (RuntimeException stopFailure) {
                release = false;
                throw stopFailure;
            } finally {
                if (release && !ServerLaunch.serverRunning() && !OwnedProcess.alive(run.client)) {
                    lock.close();
                }
            }
        }
    }

    /**
     * Creates one session directory and returns its id before any server or client process starts.
     * The caller keeps the benchmark lock. This method does not acquire it.
     */
    static Allocation allocate(Options options, SessionAllocated listener) throws Exception {
        return allocate(options, new Run(), listener);
    }

    /**
     * Runs an allocated session. The caller keeps the benchmark lock and must {@link #release}
     * the allocation afterwards. This method does not acquire the lock.
     */
    static int runAllocated(Options options, Allocation allocation) throws Exception {
        Run run = allocation.run;
        boolean failed = false;
        boolean incomplete = false;
        Path sessionDir = allocation.sessionDir;
        for (int index = 1; index <= options.runs; index++) {
            String line = oneRun(options, run, sessionDir, allocation.fixture, index);
            BenchmarkFiles.append(sessionDir.resolve("summary.tsv"), line);
            if (line.startsWith(index + "\tcompleted\t")) {
                continue;
            }
            if (line.startsWith(index + "\tincomplete\t")) {
                incomplete = true;
            } else {
                failed = true;
            }
            break;
        }
        String status = failed ? "failed" : (incomplete ? "incomplete" : "completed");
        BenchmarkFiles.write(allocation.sessionDir.resolve("client-manifest.properties"), manifest(
                allocation.sessionId,
                allocation.started,
                options,
                allocation.fixtureHash,
                allocation.provenance,
                status,
                allocation.run.installedGabbroSha256));
        BenchmarkFiles.write(allocation.sessionDir.resolve("git-status.txt"), allocation.provenance.porcelain);
        writeStatus(allocation.sessionDir, status);
        log("Client benchmark " + status + " " + allocation.sessionDir);
        return "completed".equals(status) ? 0 : 1;
    }

    private static Allocation allocate(Options options, Run run, SessionAllocated listener) throws Exception {
        Instant now = Instant.now();
        String sessionId = newId(now);
        Path sessionDir = options.projectDir.resolve("run/benchmarks/sessions").resolve(sessionId);
        SessionPaths.createFresh(sessionDir.toString());
        run.sessionDir = sessionDir;
        writeStatus(sessionDir, "incomplete");
        run.instanceDir = options.instanceDir;
        Path fixture = options.projectDir.resolve("run/benchmarks/fixtures").resolve(FIXTURE).resolve("baseline");
        if (!Files.isRegularFile(fixture.resolve("level.dat"))) {
            throw new IllegalStateException("Fixture " + FIXTURE + " is missing at " + fixture);
        }
        String fixtureHash = BenchmarkFiles.sha256(fixture.resolve("level.dat"));
        WorkloadCatalog.Workload workload = WorkloadCatalog.require(options.workload);
        Provenance provenance = provenance(options);
        BenchmarkFiles.write(sessionDir.resolve("scenario.txt"), scenarioText(workload, options));
        BenchmarkFiles.write(sessionDir.resolve("client-launch.txt"), options.headless()
                ? "backend=headless\njava=" + options.clientJava.toString().replace('\\', '/')
                        + "\nmain=" + HeadlessClientLaunch.MAIN_CLASS
                        + "\nwidth=854\nheight=480\nfpsLimit=30\nofflineName=GabbroTestKit\nserver=127.0.0.1:35583\n"
                : ClientInstance.launchConfig(options.clientJava.toString(), 854, 480, 30, false));
        BenchmarkFiles.write(sessionDir.resolve("client-manifest.properties"), manifest(
                sessionId, now, options, fixtureHash, provenance, "incomplete", null));
        BenchmarkFiles.write(sessionDir.resolve("summary.tsv"), header());
        log("Client benchmark " + sessionId + " workload=" + options.workload
                + " warmup=" + options.warmupSeconds + " measure=" + options.measureSeconds
                + " runs=" + options.runs + " jfr=" + options.jfr
                + " clientJava=" + options.clientJava);
        if (listener != null) {
            listener.allocated(sessionId, sessionDir);
        }
        return new Allocation(sessionId, sessionDir, now, fixtureHash, provenance, fixture, run);
    }

    static String newId(Instant now) {
        return DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmssSSS'Z'")
                .withZone(ZoneOffset.UTC)
                .format(now)
                + "-"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    static void release(Allocation allocation) {
        cleanup(allocation == null ? new Run() : allocation.run);
    }

    static boolean clientAlive(Allocation allocation) {
        return allocation != null && OwnedProcess.alive(allocation.run.client);
    }

    static void mark(Path sessionDir, String status) {
        writeStatus(sessionDir, status);
    }

    static List<String> summaryColumns() {
        return List.of(header().trim().split("\t", -1));
    }

    static String summaryHeader() {
        return header();
    }

    private static String oneRun(Options options, Run run, Path sessionDir, Path fixture, int index) throws Exception {
        Path workDir = sessionDir.resolve("run-" + index);
        SessionPaths.createFresh(workDir.toString());
        BenchmarkFiles.extractRuntime(options.babricZip, workDir);
        Files.copy(options.upstreamJar, workDir.resolve("server.jar"));
        String installedGabbroSha = installGabbroJar(options, workDir);
        run.installedGabbroSha256 = installedGabbroSha;
        recordInstalledGabbroSha256(sessionDir, installedGabbroSha);
        BenchmarkFiles.writeServerProperties(workDir, PORT);
        BenchmarkFiles.copyWorld(fixture, workDir.resolve("baseline"));
        Map<String, String> regionsBefore = RegionCensus.snapshot(workDir.resolve("baseline"));
        List<String> command = serverCommand(options, workDir);
        long origin = System.nanoTime();
        Map<String, Long> marks = new LinkedHashMap<>();
        String failure = "";
        ControlLines.Message completed = null;
        List<ControlLines.Message> messages = List.of();
        ClientEnd clientEnd = ClientEnd.unknown();
        ServerEnd serverEnd = new ServerEnd(-1, false, false);
        try {
            resetLogs(workDir);
            run.server = new ProcessBuilder(command)
                    .directory(workDir.toFile())
                    .redirectOutput(workDir.resolve("logs/stdout.log").toFile())
                    .redirectError(workDir.resolve("logs/stderr.log").toFile())
                    .start();
            ServerLaunch.bind(run.server);
            run.serverIn = new BufferedWriter(new OutputStreamWriter(run.server.getOutputStream(), StandardCharsets.UTF_8));
            awaitLog(run.server, workDir.resolve("logs/latest.log"), "Done (", 180_000L, "server-ready");
            run.control = ControlServer.open();
            String token = UUID.randomUUID().toString();
            if (options.headless()) {
                HeadlessLibraries.Resolved libraries = HeadlessLibraries.ensure(
                        options.projectDir,
                        options.instanceZip,
                        options.projectDir.resolve("upstream/jars/minecraft.b1.7.3.client.jar"),
                        options.clientJar);
                HeadlessClientLaunch.prepare(workDir, options.testkitJar);
                run.instanceDir = HeadlessClientLaunch.gameDir(workDir);
                run.headless = true;
                run.prismLog = workDir.resolve("client-stderr.log");
                Path clientJfr = options.clientJfr
                        ? diagnosticJfr(options.projectDir, sessionDir.getFileName().toString())
                        : null;
                run.client = HeadlessClientLaunch.launch(
                        options.clientJava,
                        libraries,
                        libraries.gameJar,
                        workDir,
                        token,
                        run.control.port(),
                        clientJfr);
                run.control.acceptHello(token, HELLO_MS, () -> HeadlessClientLaunch.startupProblem(run.client, workDir));
                HeadlessClientLaunch.awaitStartupLog(run.client, workDir, 60_000L);
                HeadlessClientLaunch.recordNativeMaps(workDir, "startup", run.client.pid());
            } else {
                ClientInstance.prepare(
                        options.instanceDir,
                        options.instanceZip,
                        options.clientJar,
                        options.testkitJar,
                        options.clientJava.toString(),
                        jvmArgs(token, run.control.port()));
                ClientLibraries.ensure(options.prismData, options.instanceDir);
                run.prismLog = workDir.resolve("client-stderr.log");
                run.client = launchClient(options, workDir);
                run.control.acceptHello(token, HELLO_MS);
            }
            run.clientPid = run.control.clientPid();
            marks.put("hello", millis(origin));
            ControlLines.Message ready = awaitClient(run, "READY", READY_MS);
            if (ready == null || "FAILED".equals(ready.type)) {
                throw failed(ready, "client-ready");
            }
            marks.put("ready", millis(origin));
            if (options.headless()) {
                HeadlessClientLaunch.requireHeadlessWindow(workDir);
                HeadlessClientLaunch.recordNativeMaps(workDir, "ready", run.client.pid());
            }
            run.control.send(ControlLines.prepare(options.workload));
            ControlLines.Message prepared = awaitClient(run, "PREPARED", PREPARE_MS);
            if (prepared == null || "FAILED".equals(prepared.type)) {
                throw failed(prepared, "client-prepare");
            }
            marks.put("prepared", millis(origin));
            if (options.headless()) {
                HeadlessClientLaunch.recordNativeMaps(workDir, "prepared", run.client.pid());
            }
            writeLine(run.serverIn, options.jfr
                    ? "profile " + options.workload + " " + options.warmupSeconds + " " + options.measureSeconds
                    : "gabbro-bench window " + options.warmupSeconds + " " + options.measureSeconds);
            String arm = options.jfr ? "GABBRO_PROFILE_READY" : "GABBRO_BENCH_ARMED";
            awaitLog(run.server, workDir.resolve("logs/latest.log"), "[Gabbro/INFO]: " + arm,
                    30_000L, "server-arm");
            marks.put("armed", millis(origin));
            run.control.send(ControlLines.command("START"));
            marks.put("started", millis(origin));
            awaitLog(run.server, workDir.resolve("logs/latest.log"), "[Gabbro/INFO]: GABBRO_BENCH_OPEN",
                    windowMillis(options) , "server-open");
            marks.put("opened", millis(origin));
            if (options.headless()) {
                HeadlessClientLaunch.recordNativeMaps(workDir, "opened", run.client.pid());
            }
            awaitWindowClose(run.server, workDir.resolve("logs/latest.log"), windowMillis(options));
            marks.put("closed", millis(origin));
            run.control.send(ControlLines.command("STOP"));
            completed = awaitClient(run, "COMPLETED", STOP_MS);
            if (completed == null || "FAILED".equals(completed.type)) {
                throw failed(completed, "client-stop");
            }
            marks.put("completed", millis(origin));
            if (options.headless() && OwnedProcess.alive(run.client)) {
                HeadlessClientLaunch.recordNativeMaps(workDir, "completed", run.client.pid());
            }
            run.control.send(ControlLines.command("DISCONNECT"));
            ControlLines.Message exiting = awaitClient(run, "EXITING", DISCONNECT_MS);
            if (exiting == null || "FAILED".equals(exiting.type)) {
                throw failed(exiting, "client-disconnect");
            }
            marks.put("disconnect", millis(origin));
        } catch (IOException | RuntimeException exception) {
            failure = exception instanceof java.net.SocketTimeoutException
                    ? "client-hello"
                    : (exception.getMessage() == null ? "failed" : exception.getMessage());
            log("Run " + index + " failed: " + failure);
        } finally {
            if (run.control != null) {
                messages = run.control.messages();
                long movingAt = run.control.arrivedAt("MOVING");
                if (movingAt >= 0L) {
                    marks.put("clientMoving", TimeUnit.NANOSECONDS.toMillis(movingAt - origin));
                }
            }
            clientEnd = stopClient(
                    run,
                    run.instanceDir == null ? options.instanceDir : run.instanceDir,
                    workDir.resolve("client-stderr.log"));
            serverEnd = stopServer(run);
            if (run.control != null) {
                run.control.close();
                run.control = null;
            }
        }
        return evidence(
                options, workDir, index, regionsBefore, marks, messages, completed, failure, command, clientEnd, serverEnd);
    }

    private static String evidence(
            Options options,
            Path workDir,
            int index,
            Map<String, String> regionsBefore,
            Map<String, Long> marks,
            List<ControlLines.Message> messages,
            ControlLines.Message completed,
            String failure,
            List<String> command,
            ClientEnd clientEnd,
            ServerEnd serverEnd) {
        Path serverLog = workDir.resolve("logs/latest.log");
        String serverText = readQuiet(serverLog);
        Path clientLog = options.headless()
                ? HeadlessClientLaunch.clientLog(workDir)
                : options.instanceDir.resolve("minecraft").resolve("logs").resolve("latest.log");
        Path savedClientLog = workDir.resolve("client-latest.log");
        copyIfPresent(clientLog, savedClientLog);
        copyIfPresent(workDir.resolve("logs/stdout.log"), workDir.resolve("server-stdout.log"));
        copyIfPresent(workDir.resolve("client-stdout.log"), workDir.resolve("client-prism.log"));
        String clientText = readQuiet(savedClientLog);
        RegionCensus.Comparison regions = RegionCensus.compare(regionsBefore, workDir.resolve("baseline"));
        BenchmarkFiles.write(workDir.resolve("regions.txt"), regions.detail);
        GenerationEvidence.Result generation = GenerationEvidence.read(serverText);
        String benchLine = benchLine(serverText);
        writeProgress(workDir.resolve("progress.txt"), messages);
        String uptimeFrom = options.jfr ? ProfileEvidence.uptimeBound(workDir, options.workload, "fromSeconds") : "";
        String uptimeTo = options.jfr ? ProfileEvidence.uptimeBound(workDir, options.workload, "toSeconds") : "";
        String gc = ClientGc.summarize(readQuiet(workDir.resolve("gc.log")), marks.get("opened"), marks.get("closed"), uptimeFrom, uptimeTo);
        String digs = preparationDigs(clientText);
        String profileProblem = options.jfr ? ProfileEvidence.problem(workDir, options.workload, serverText) : "";
        String workloadProperties = options.jfr
                ? readQuiet(workDir.resolve("profiles").resolve(options.workload).resolve("1").resolve("workload.properties"))
                : "";
        org.gabbromc.gabbro.testkit.OptimizationEvidence.Result optimization =
                org.gabbromc.gabbro.testkit.OptimizationEvidence.read(
                        serverText,
                        org.gabbromc.gabbro.testkit.OptimizationEvidence.requested(options.serverProperties),
                        workloadProperties);
        boolean startupRecording = command.stream().anyMatch(argument -> argument.contains("StartFlightRecording"));
        ClientRunChecks.Input check = new ClientRunChecks.Input();
        check.failure = failure;
        check.exiting = first(messages, "EXITING") != null;
        check.clientCompleted = completed != null && !"FAILED".equals(completed.type);
        check.serverDisconnect = ClientRunChecks.serverSawDisconnect(serverText);
        check.clientForced = clientEnd.clientForced;
        check.clientDead = clientEnd.dead;
        check.clientExitObserved = ClientProcesses.observed(clientEnd.clientExit);
        check.clientExitCode = check.clientExitObserved ? Integer.parseInt(clientEnd.clientExit) : -1;
        check.launcherExitObserved = !clientEnd.launcherForced && ClientProcesses.observed(clientEnd.launcherExit);
        check.launcherExitCode = check.launcherExitObserved ? Integer.parseInt(clientEnd.launcherExit) : -1;
        check.serverForced = serverEnd.forced;
        check.serverGraceful = serverEnd.graceful;
        check.serverExitCode = serverEnd.exitCode;
        check.serverLog = serverText;
        check.benchLine = benchLine;
        check.profile = options.jfr;
        check.profileProblem = profileProblem;
        check.startupRecording = startupRecording;
        check.generated = (generation.present && generation.generatedAfterReady > 0) || regions.created > 0;
        check.optimizationProblem = optimization.problem;
        check.requestedLoadedChunkLookup = org.gabbromc.gabbro.testkit.OptimizationEvidence.requested(
                options.serverProperties);
        check.serverLogPresent = Files.isRegularFile(serverLog) && !serverText.isBlank();
        check.clientLogPresent = Files.isRegularFile(savedClientLog) || Files.isRegularFile(workDir.resolve("client-prism.log"));
        Path optionsFile = options.headless()
                ? HeadlessClientLaunch.gameDir(workDir).resolve("options.txt")
                : options.instanceDir.resolve("minecraft").resolve("options.txt");
        check.configProblem = configProblem(readQuiet(optionsFile));
        if (options.headless()) {
            check.headlessProblem = HeadlessClientLaunch.evidenceProblem(workDir);
        }
        String reason = ClientRunChecks.reason(check);
        String status = reason.isEmpty() ? "completed" : (completed == null ? "incomplete" : "failed");
        BenchmarkFiles.write(workDir.resolve("gc-summary.txt"), gc);
        BenchmarkFiles.write(workDir.resolve("timings.properties"), timings(marks));
        BenchmarkFiles.write(workDir.resolve("preparation-digs.txt"), digs);
        BenchmarkFiles.write(workDir.resolve("preparation.properties"), preparationEvidence(messages, digs));
        BenchmarkFiles.write(workDir.resolve("launch-arguments.txt"), launchArguments(command, options));
        String startX = completed == null ? "unavailable" : completed.field("x");
        String startZ = completed == null ? "unavailable" : completed.field("z");
        ControlLines.Message prepared = first(messages, "PREPARED");
        if (prepared != null) {
            startX = prepared.field("x");
            startZ = prepared.field("z");
        }
        String endX = completed == null ? "unavailable" : completed.field("x");
        String endZ = completed == null ? "unavailable" : completed.field("z");
        String laps = field(completed, "lap");
        String distance = field(completed, "distance");
        String ticks = field(completed, "ticks");
        String deviation = field(completed, "deviation");
        String generationText = generation.present ? Integer.toString(generation.generatedAfterReady) : "unavailable";
        BenchmarkFiles.write(workDir.resolve("result.properties"),
                "status=" + status + "\nreason=" + (reason.isEmpty() ? "none" : reason) + "\n"
                        + "generation=" + generationText + "\nnewRegions=" + regions.created
                        + "\nchangedRegions=" + regions.changed + "\n"
                        + "serverExit=" + serverEnd.exitCode + "\n"
                        + "serverGraceful=" + serverEnd.graceful + "\n"
                        + "clientExit=" + clientEnd.clientExit + "\n"
                        + "launcherExit=" + clientEnd.launcherExit + "\n"
                        + "clientProtocol=" + (check.clientCompleted && check.exiting && check.serverDisconnect
                                ? "graceful" : "incomplete") + "\n"
                        + "clientTerminated=" + (clientEnd.dead && !clientEnd.clientForced) + "\n"
                        + "clientForced=" + clientEnd.clientForced + "\n"
                        + "launcherForced=" + clientEnd.launcherForced + "\n"
                        + "clientPidStale=" + clientEnd.stalePid + "\n"
                        + "optimization=" + optimization.state + "\n"
                        + "preparationDigs=" + digCount(digs) + "\n");
        return index + "\t" + status + "\t" + (reason.isEmpty() ? "none" : sanitize(reason))
                + "\t" + options.workload + "\t" + options.warmupSeconds + "\t" + options.measureSeconds
                + "\t" + options.jfr + "\t" + startX + "\t" + startZ + "\t" + endX + "\t" + endZ
                + "\t" + laps + "\t" + distance + "\t" + ticks + "\t" + deviation
                + "\t" + gap(marks, "prepared", "started") + "\t" + gap(marks, "started", "opened")
                + "\t" + gap(marks, "opened", "closed") + "\t" + gap(marks, "closed", "completed")
                + "\t" + gap(marks, "started", "clientMoving")
                + "\t" + generationText + "\t" + regions.created + "\t" + regions.changed
                + "\t" + (benchLine == null ? "unavailable" : sanitize(benchLine)) + "\n";
    }

    static List<String> serverCommand(Path javaExecutable, Path workDir, boolean profile, String properties) {
        List<String> command = JvmFlags.prefix(javaExecutable, false, 2, 5, false);
        command.addAll(ServerProperties.jvmArguments(properties));
        if (profile) {
            command.add("-D" + ProfileSession.DIRECTORY_PROPERTY + "="
                    + workDir.resolve("profiles").toAbsolutePath());
        }
        command.add("-jar");
        command.add("fabric-server-launch.jar");
        command.add("nogui");
        command.add("--offline");
        command.add("--world");
        command.add("baseline");
        command.add("--port");
        command.add(PORT);
        return command;
    }

    static List<String> serverCommand(Options options, Path workDir) {
        return serverCommand(options.javaExecutable, workDir, options.jfr, options.serverProperties);
    }

    private static Process launchClient(Options options, Path workDir) throws IOException {
        Path stdout = workDir.resolve("client-stdout.log");
        Path stderr = workDir.resolve("client-stderr.log");
        Files.createDirectories(workDir);
        List<String> command = List.of(
                options.prismExecutable.toString(),
                "--launch",
                "gabbro-testkit",
                "--offline",
                "GabbroTestKit",
                "--server",
                "127.0.0.1:" + PORT);
        return new ProcessBuilder(command)
                .directory(options.prismData.toFile())
                .redirectOutput(stdout.toFile())
                .redirectError(stderr.toFile())
                .start();
    }

    private static ClientEnd stopClient(Run run, Path instanceDir, Path prismLog) {
        if (run.headless) {
            return stopHeadlessClient(run);
        }
        Process launcher = run.client;
        ProcessHandle reported = run.clientPid > 0 ? ProcessHandle.of(run.clientPid).orElse(null) : null;
        ClientProcesses.Selection selection = ClientProcesses.selectGame(reported, instanceDir, launcher);
        ProcessHandle game = selection.game;
        boolean gameDead = OwnedProcess.waitUntilDead(game, 20_000L);
        boolean clientForced = false;
        if (!gameDead) {
            clientForced = true;
            if (game != null && game.isAlive()) {
                game.descendants().forEach(ProcessHandle::destroy);
                game.destroy();
            }
            gameDead = OwnedProcess.waitUntilDead(game, 8_000L);
        }
        String clientExit = awaitGameExit(prismLog, launcher, 15_000L);
        if (ClientProcesses.UNAVAILABLE.equals(clientExit) && launcher != null && run.clientPid == launcher.pid()) {
            clientExit = ClientProcesses.exitStatus(launcher);
        }
        boolean launcherDead = OwnedProcess.waitUntilDead(launcher, 5_000L);
        boolean launcherForced = false;
        if (!launcherDead) {
            launcherForced = true;
            OwnedProcess.destroy(launcher);
            launcherDead = launcher == null || !launcher.isAlive();
        }
        if (!gameDead || !launcherDead) {
            throw new IllegalStateException("owned client is still running");
        }
        String launcherExit = launcherForced
                ? ClientProcesses.UNAVAILABLE
                : ClientProcesses.exitStatus(launcher);
        run.client = null;
        run.clientPid = -1L;
        return new ClientEnd(
                clientForced, launcherForced, selection.stale, true, clientExit, launcherExit);
    }

    private static ClientEnd stopHeadlessClient(Run run) {
        Process client = run.client;
        boolean dead = OwnedProcess.waitUntilDead(client, 20_000L);
        boolean forced = false;
        if (!dead) {
            forced = true;
            OwnedProcess.destroy(client);
            dead = client == null || !client.isAlive();
        }
        if (!dead) {
            throw new IllegalStateException("owned client is still running");
        }
        String exit = ClientProcesses.exitStatus(client);
        run.client = null;
        run.clientPid = -1L;
        return new ClientEnd(forced, false, false, true, exit, exit);
    }

    private static String awaitGameExit(Path prismLog, Process launcher, long timeoutMs) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        String exit = ClientProcesses.UNAVAILABLE;
        while (ClientProcesses.UNAVAILABLE.equals(exit) && System.nanoTime() < deadline) {
            exit = ClientProcesses.gameExit(readQuiet(prismLog));
            if (!ClientProcesses.UNAVAILABLE.equals(exit) || (launcher != null && !launcher.isAlive())) {
                break;
            }
            try {
                Thread.sleep(200L);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (ClientProcesses.UNAVAILABLE.equals(exit)) {
            exit = ClientProcesses.gameExit(readQuiet(prismLog));
        }
        return exit;
    }

    static boolean ownedClient(ProcessHandle handle, Path instanceDir, Process launcher) {
        String command = handle.info().commandLine().orElse("");
        if (command.contains("gabbro-testkit") || command.contains(instanceDir.toString())) {
            return true;
        }
        if (launcher == null) {
            return false;
        }
        return launcher.toHandle().descendants().anyMatch(child -> child.pid() == handle.pid())
                || launcher.pid() == handle.pid();
    }

    private static ServerEnd stopServer(Run run) {
        Process server = run.server;
        boolean requested = false;
        boolean waited = false;
        boolean forced = false;
        int code = -1;
        try {
            if (server != null && server.isAlive() && run.serverIn != null) {
                writeLine(run.serverIn, "stop");
                requested = true;
                waited = server.waitFor(120, TimeUnit.SECONDS);
            } else if (server != null && !server.isAlive()) {
                waited = true;
            }
        } catch (IOException | InterruptedException exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        } finally {
            closeQuietly(run.serverIn);
            run.serverIn = null;
            if (server != null && server.isAlive()) {
                forced = true;
            }
            ServerLaunch.stopActive();
            run.server = null;
        }
        if (server != null && server.isAlive()) {
            throw new IllegalStateException("owned server is still running");
        }
        if (server != null) {
            code = server.exitValue();
        }
        boolean graceful = requested && waited && !forced && code == 0;
        return new ServerEnd(code, graceful, forced);
    }

    private static void cleanup(Run run) {
        if (run.client != null || run.clientPid > 0) {
            stopClient(
                    run,
                    run.instanceDir == null ? Path.of("gabbro-testkit") : run.instanceDir,
                    run.prismLog == null ? Path.of("client-stderr.log") : run.prismLog);
        }
        stopServer(run);
        if (run.control != null) {
            run.control.close();
        }
    }

    private static void awaitLog(Process process, Path log, String marker, long timeoutMs, String reason)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (System.nanoTime() < deadline) {
            if (process != null && !process.isAlive()) {
                throw new IllegalStateException(reason);
            }
            String text = readQuiet(log);
            if (text.contains("GABBRO_BENCH_REJECTED") || text.contains("GABBRO_PROFILE_REJECTED")
                    || text.contains("GABBRO_PROFILE_FAILED")) {
                throw new IllegalStateException(reason);
            }
            if (text.contains(marker)) {
                return;
            }
            Thread.sleep(200L);
        }
        throw new IllegalStateException(reason);
    }

    private static void awaitWindowClose(Process process, Path log, long timeoutMs) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
        while (System.nanoTime() < deadline) {
            if (process != null && !process.isAlive()) {
                throw new IllegalStateException("server-window");
            }
            String text = readQuiet(log);
            if (BenchEvents.count(text, BenchEvents.BENCH) > 0
                    || text.contains("[Gabbro/INFO]: GABBRO_PROFILE_COMPLETED")) {
                return;
            }
            if (text.contains("GABBRO_PROFILE_FAILED") || text.contains("GABBRO_PROFILE_INCOMPLETE")) {
                throw new IllegalStateException("server-window");
            }
            Thread.sleep(200L);
        }
        throw new IllegalStateException("server-window");
    }

    private static ControlLines.Message awaitClient(Run run, String type, long timeoutMs) throws InterruptedException {
        if (run.control == null) {
            return null;
        }
        if (!run.headless) {
            return run.control.await(message -> type.equals(message.type), timeoutMs);
        }
        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        while (System.nanoTime() < deadline) {
            String problem = HeadlessClientLaunch.startupProblem(run.client, run.instanceDir.getParent());
            if (!problem.isEmpty()) {
                throw new IllegalStateException(problem);
            }
            ControlLines.Message message = run.control.await(candidate -> type.equals(candidate.type), 200L);
            if (message != null) {
                return message;
            }
        }
        return null;
    }

    private static IllegalStateException failed(ControlLines.Message message, String fallback) {
        if (message != null && message.field("reason") != null) {
            return new IllegalStateException(message.field("reason"));
        }
        return new IllegalStateException(fallback);
    }

    private static void writeProgress(Path file, List<ControlLines.Message> messages) {
        StringBuilder text = new StringBuilder();
        for (ControlLines.Message message : messages) {
            text.append(render(message)).append('\n');
        }
        BenchmarkFiles.write(file, text.toString());
    }

    private static String render(ControlLines.Message message) {
        StringBuilder text = new StringBuilder(message.type);
        for (Map.Entry<String, String> field : message.fields.entrySet()) {
            if ("token".equals(field.getKey())) {
                continue;
            }
            text.append(' ').append(field.getKey()).append('=').append(field.getValue());
        }
        return text.toString();
    }

    private static String timings(Map<String, Long> marks) {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, Long> mark : marks.entrySet()) {
            text.append(mark.getKey()).append("OffsetMs=").append(mark.getValue()).append('\n');
        }
        text.append("prepareToStartMs=").append(gap(marks, "prepared", "started")).append('\n');
        text.append("startToOpenMs=").append(gap(marks, "started", "opened")).append('\n');
        text.append("openToCloseMs=").append(gap(marks, "opened", "closed")).append('\n');
        text.append("closeToCompleteMs=").append(gap(marks, "closed", "completed")).append('\n');
        text.append("startSentToClientMoveMs=").append(gap(marks, "started", "clientMoving")).append('\n');
        text.append("note=startedOffsetMs is when START was written. clientMovingOffsetMs is when the client reported its first running tick.\n");
        return text.toString();
    }

    private static String gap(Map<String, Long> marks, String from, String to) {
        Long start = marks.get(from);
        Long end = marks.get(to);
        if (start == null || end == null) {
            return "unavailable";
        }
        return Long.toString(end - start);
    }

    private static String benchLine(String log) {
        try {
            return BenchEvents.benchLine(log, 1);
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private static String preparationDigs(String clientLog) {
        StringBuilder text = new StringBuilder();
        if (clientLog != null) {
            for (String line : clientLog.split("\\R")) {
                if (line.contains("GABBRO_TESTKIT_DIG")) {
                    text.append(line.trim()).append('\n');
                }
            }
        }
        if (text.length() == 0) {
            return "count=0\n";
        }
        return "count=" + digCount(text.toString()) + "\n" + text;
    }

    private static int digCount(String digs) {
        int count = 0;
        for (String line : digs.split("\\R")) {
            if (line.contains("GABBRO_TESTKIT_DIG") && !line.contains("GABBRO_TESTKIT_DIG_CONFIRMED")) {
                count++;
            }
        }
        return count;
    }

    private static int confirmedDigCount(String clientLog) {
        int count = 0;
        if (clientLog == null) {
            return 0;
        }
        for (String line : clientLog.split("\\R")) {
            if (line.contains("GABBRO_TESTKIT_DIG_CONFIRMED")) {
                count++;
            }
        }
        return count;
    }

    private static String preparationEvidence(List<ControlLines.Message> messages, String digs) {
        ControlLines.Message prepared = first(messages, "PREPARED");
        ControlLines.Message completed = first(messages, "COMPLETED");
        return "prepared=" + (prepared != null) + "\n"
                + "preparedY=" + field(prepared, "y") + "\n"
                + "completedY=" + field(completed, "y") + "\n"
                + "digAttempts=" + digCount(digs) + "\n"
                + "digConfirmed=" + confirmedDigCount(digs) + "\n";
    }

    private static String launchArguments(List<String> server, Options options) {
        String client = options.headless()
                ? options.clientJava.toString().replace('\\', '/')
                        + " " + HeadlessClientLaunch.MAIN_CLASS
                        + " --username GabbroTestKit --session 0 --server 127.0.0.1 --port " + PORT
                : options.prismExecutable.toString().replace('\\', '/')
                        + " --launch gabbro-testkit --offline GabbroTestKit --server 127.0.0.1:" + PORT;
        String clientJvm = options.headless()
                ? "-Dgabbro.testkit.headless=true -Dgabbro.testkit.controlHost=127.0.0.1"
                        + " -Dgabbro.testkit.serverHost=127.0.0.1 -Dgabbro.testkit.serverPort=" + PORT
                : "-XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics"
                        + " -Dgabbro.testkit.controlHost=127.0.0.1 -Dgabbro.testkit.serverHost=127.0.0.1"
                        + " -Dgabbro.testkit.serverPort=" + PORT;
        return "server=" + sanitize(String.join(" ", server)) + "\n"
                + "client=" + sanitize(client) + "\n"
                + "clientJvm=" + clientJvm + "\n"
                + "backend=" + options.backend + "\n"
                + "token=omitted\n";
    }

    private static String configProblem(String options) {
        if (options == null || options.isBlank()) {
            return "options";
        }
        if (!options.contains("customFpsLimit:30")
                || !options.contains("pauseOnLostFocus:false")
                || !options.contains("enableVsync:false")
                || !options.contains("clouds:false")
                || !options.contains("renderDistance:10")) {
            return "options";
        }
        return "";
    }

    private static Provenance provenance(Options options) {
        String revision = BenchmarkFiles.command(options.projectDir, 15, "git", "rev-parse", "HEAD");
        String porcelain = BenchmarkFiles.command(options.projectDir, 15, "git", "status", "--porcelain");
        String gitRevision = revision != null && revision.matches("[0-9a-fA-F]{7,64}") ? revision : "unavailable";
        String dirty;
        if ("unavailable".equals(gitRevision) || porcelain == null) {
            dirty = "unavailable";
        } else if (porcelain.isEmpty()) {
            dirty = "false";
        } else {
            dirty = "true";
        }
        Path clientJava = options.clientJava;
        if (clientJava.getFileName().toString().toLowerCase(java.util.Locale.ROOT).startsWith("javaw")) {
            clientJava = clientJava.resolveSibling(clientJava.getFileName().toString().replace("javaw", "java"));
        }
        return new Provenance(
                gitRevision,
                dirty,
                porcelain == null ? "unavailable\n" : porcelain + "\n",
                BenchmarkFiles.sha256(options.upstreamJar),
                BenchmarkFiles.sha256(options.babricZip),
                BenchmarkFiles.javaVersion(options.javaExecutable),
                BenchmarkFiles.javaVersion(clientJava));
    }

    private static ControlLines.Message first(List<ControlLines.Message> messages, String type) {
        for (ControlLines.Message message : messages) {
            if (type.equals(message.type)) {
                return message;
            }
        }
        return null;
    }

    private static String field(ControlLines.Message message, String key) {
        if (message == null || message.field(key) == null) {
            return "unavailable";
        }
        return message.field(key);
    }

    private static String readQuiet(Path file) {
        try {
            return BenchmarkFiles.read(file);
        } catch (RuntimeException exception) {
            return "";
        }
    }

    private static void copyIfPresent(Path source, Path destination) {
        if (!Files.isRegularFile(source)) {
            return;
        }
        try {
            Files.createDirectories(destination.getParent());
            Files.copy(source, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            log("Could not copy " + source);
        }
    }

    private static void resetLogs(Path workDir) throws IOException {
        Path logs = workDir.resolve("logs");
        Files.createDirectories(logs);
        for (String name : List.of("latest.log", "stdout.log", "stderr.log")) {
            Path file = logs.resolve(name);
            if (Files.exists(file)) {
                Files.delete(file);
            }
        }
    }

    private static void writeLine(BufferedWriter writer, String line) throws IOException {
        writer.write(line);
        writer.write('\n');
        writer.flush();
    }

    private static void closeQuietly(BufferedWriter writer) {
        if (writer == null) {
            return;
        }
        try {
            writer.close();
        } catch (IOException exception) {
            // The process is stopped separately.
        }
    }

    private static long windowMillis(Options options) {
        return TimeUnit.SECONDS.toMillis(options.warmupSeconds + options.measureSeconds) + 45_000L;
    }

    private static long millis(long origin) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - origin);
    }

    private static String jvmArgs(String token, int port) {
        return "-XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics"
                + " -Dgabbro.testkit.token=" + token
                + " -Dgabbro.testkit.controlHost=127.0.0.1"
                + " -Dgabbro.testkit.controlPort=" + port
                + " -Dgabbro.testkit.serverHost=127.0.0.1"
                + " -Dgabbro.testkit.serverPort=" + PORT;
    }

    private static String scenarioText(WorkloadCatalog.Workload workload, Options options) {
        StringBuilder text = new StringBuilder();
        text.append("name=").append(workload.name).append('\n');
        text.append("loop=").append(workload.loop).append('\n');
        text.append("warmupSeconds=").append(options.warmupSeconds).append('\n');
        text.append("measureSeconds=").append(options.measureSeconds).append('\n');
        text.append("movement=during-warmup-and-measurement\n");
        text.append("waypoints=");
        for (int index = 0; index < workload.waypoints.size(); index++) {
            if (index > 0) {
                text.append(' ');
            }
            var waypoint = workload.waypoints.get(index);
            text.append(waypoint.blockX).append(',').append(waypoint.blockZ);
        }
        text.append("\nbounds=").append(workload.bounds.minX).append(',').append(workload.bounds.maxX)
                .append(',').append(workload.bounds.minZ).append(',').append(workload.bounds.maxZ).append('\n');
        text.append("progressComparable=laps,waypoints,bounds,distance\n");
        text.append("progressNote=lap count, waypoint order, fence, and distance can be compared. Positions are not required to match.\n");
        return text.toString();
    }

    /**
     * Copies the selected Gabbro JAR to {@code mods/gabbro.jar} and returns the SHA-256 of that
     * installed file. The hash must equal the configuration hash. A mismatch throws before the
     * caller starts a server or a client.
     */
    static String installGabbroJar(Options options, Path workDir) throws IOException {
        Path installed = workDir.resolve("mods").resolve("gabbro.jar");
        Files.createDirectories(installed.getParent());
        Files.copy(options.gabbroJar, installed);
        String installedSha = BenchmarkFiles.sha256(installed);
        String expected = options.expectedGabbroSha256;
        if (expected == null || expected.isBlank()) {
            expected = BenchmarkFiles.sha256(options.gabbroJar);
        }
        if (!installedSha.equals(expected)) {
            throw new IllegalStateException(
                    "Refusing to launch because the installed Gabbro JAR "
                            + installed
                            + " SHA-256 is "
                            + installedSha
                            + " not "
                            + expected
                            + ". No server or client was launched.");
        }
        return installedSha;
    }

    static void recordInstalledGabbroSha256(Path sessionDir, String installedSha256) {
        Path manifest = sessionDir.resolve("client-manifest.properties");
        String text;
        try {
            text = Files.readString(manifest);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read " + manifest);
        }
        String marker = "gabbroJarSha256=";
        int start = text.indexOf(marker);
        if (start < 0) {
            throw new IllegalStateException("Session manifest is missing gabbroJarSha256");
        }
        int end = text.indexOf('\n', start);
        if (end < 0) {
            end = text.length();
        }
        BenchmarkFiles.write(manifest, text.substring(0, start) + marker + installedSha256 + text.substring(end));
    }

    private static String manifest(
            String sessionId,
            Instant started,
            Options options,
            String fixtureHash,
            Provenance provenance,
            String status,
            String installedGabbroSha256) {
        String startedUtc = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
                .withZone(ZoneOffset.UTC)
                .format(started);
        return "session=" + sessionId + "\n"
                + "startedUtc=" + startedUtc + "\n"
                + "workload=" + options.workload + "\n"
                + "warmupSeconds=" + options.warmupSeconds + "\n"
                + "measureSeconds=" + options.measureSeconds + "\n"
                + "runs=" + options.runs + "\n"
                + "jfr=" + options.jfr + "\n"
                + "fixture=" + FIXTURE + "\n"
                + "fixtureLevelDatSha256=" + fixtureHash + "\n"
                + "serverPort=" + PORT + "\n"
                + "gitRevision=" + provenance.revision + "\n"
                + "gitDirty=" + provenance.dirty + "\n"
                + "upstreamJarSha256=" + provenance.upstreamSha + "\n"
                + "babricZipSha256=" + provenance.babricSha + "\n"
                + "clientJarSha256=" + BenchmarkFiles.sha256(options.clientJar) + "\n"
                + "testkitJarSha256=" + BenchmarkFiles.sha256(options.testkitJar) + "\n"
                + "gabbroJarSha256=" + gabbroJarSha256(options, installedGabbroSha256) + "\n"
                + "gabbroArtifact=" + options.artifactReference + "\n"
                + "gabbroArtifactRevision=" + options.artifactRevision + "\n"
                + "serverJavaVersion=" + provenance.serverJava + "\n"
                + "clientJavaVersion=" + provenance.clientJava + "\n"
                + "serverProperties=" + (options.serverProperties == null || options.serverProperties.isBlank()
                        ? "none" : options.serverProperties) + "\n"
                + "optimizationRequested=" + org.gabbromc.gabbro.testkit.OptimizationEvidence.requested(options.serverProperties) + "\n"
                + "hostShared=true\n"
                + "fpsLimit=30\n"
                + "pauseOnLostFocus=false\n"
                + "renderDistance=10\n"
                + "clientJava=" + options.clientJava.toString().replace('\\', '/') + "\n"
                + "backend=" + options.backend + "\n"
                + "windowWidth=854\n"
                + "windowHeight=480\n"
                + "minecraftJarSha256=" + minecraftJarSha256(options) + "\n"
                + "gameJarSha256=" + gameJarSha256(options) + "\n"
                + "diagnosticClientJfr=" + options.clientJfr + "\n"
                + "benchmarkEvidence=" + (!options.clientJfr) + "\n"
                + "status=" + status + "\n";
    }

    private static String minecraftJarSha256(Options options) {
        Path vanilla = options.projectDir.resolve("upstream/jars/minecraft.b1.7.3.client.jar");
        if (!Files.isRegularFile(vanilla)) {
            return "unavailable";
        }
        return BenchmarkFiles.sha256(vanilla);
    }

    private static String gameJarSha256(Options options) {
        if (!options.headless()) {
            return "none";
        }
        Path game = options.projectDir.resolve("run/headless/game/bta-8.0.1.jar");
        if (!Files.isRegularFile(game)) {
            return "unavailable";
        }
        return BenchmarkFiles.sha256(game);
    }

    private static Path diagnosticJfr(Path projectDir, String sessionId) throws IOException {
        Path directory = projectDir.resolve("run/diagnostics/headless-client").resolve(sessionId);
        Files.createDirectories(directory);
        return directory.resolve("client.jfr");
    }

    private static String gabbroJarSha256(Options options, String installedGabbroSha256) {
        if (installedGabbroSha256 != null) {
            return installedGabbroSha256;
        }
        return BenchmarkFiles.sha256(options.gabbroJar);
    }

    private static String header() {
        return "run\tstatus\treason\tworkload\twarmupSeconds\tmeasureSeconds\tjfr\t"
                + "startX\tstartZ\tendX\tendZ\tlaps\tdistance\tticks\tdeviation\t"
                + "prepareToStartMs\tstartToOpenMs\topenToCloseMs\tcloseToCompleteMs\tstartSentToClientMoveMs\t"
                + "generation\tnewRegions\tchangedRegions\tbenchLine\n";
    }

    private static void writeStatus(Path sessionDir, String status) {
        BenchmarkFiles.write(sessionDir.resolve("status.txt"), status + "\n");
    }

    private static String sanitize(String value) {
        return value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
    }

    private static void log(String message) {
        System.out.println(message);
        System.out.flush();
    }

    private static final class ClientEnd {
        final boolean clientForced;
        final boolean launcherForced;
        final boolean stalePid;
        final boolean dead;
        final String clientExit;
        final String launcherExit;

        ClientEnd(
                boolean clientForced,
                boolean launcherForced,
                boolean stalePid,
                boolean dead,
                String clientExit,
                String launcherExit) {
            this.clientForced = clientForced;
            this.launcherForced = launcherForced;
            this.stalePid = stalePid;
            this.dead = dead;
            this.clientExit = clientExit;
            this.launcherExit = launcherExit;
        }

        static ClientEnd unknown() {
            return new ClientEnd(
                    false,
                    false,
                    false,
                    false,
                    ClientProcesses.UNAVAILABLE,
                    ClientProcesses.UNAVAILABLE);
        }
    }

    private static final class ServerEnd {
        final int exitCode;
        final boolean graceful;
        final boolean forced;

        ServerEnd(int exitCode, boolean graceful, boolean forced) {
            this.exitCode = exitCode;
            this.graceful = graceful;
            this.forced = forced;
        }
    }

    private static final class Provenance {
        final String revision;
        final String dirty;
        final String porcelain;
        final String upstreamSha;
        final String babricSha;
        final String serverJava;
        final String clientJava;

        Provenance(
                String revision,
                String dirty,
                String porcelain,
                String upstreamSha,
                String babricSha,
                String serverJava,
                String clientJava) {
            this.revision = revision;
            this.dirty = dirty;
            this.porcelain = porcelain;
            this.upstreamSha = upstreamSha;
            this.babricSha = babricSha;
            this.serverJava = serverJava;
            this.clientJava = clientJava;
        }
    }

    /** Notified after the session directory exists and before any server or client process starts. */
    interface SessionAllocated {
        void allocated(String sessionId, Path sessionDir);
    }

    static final class Allocation {
        final String sessionId;
        final Path sessionDir;
        final Instant started;
        final String fixtureHash;
        final Provenance provenance;
        final Path fixture;
        final Run run;

        private Allocation(
                String sessionId,
                Path sessionDir,
                Instant started,
                String fixtureHash,
                Provenance provenance,
                Path fixture,
                Run run) {
            this.sessionId = sessionId;
            this.sessionDir = sessionDir;
            this.started = started;
            this.fixtureHash = fixtureHash;
            this.provenance = provenance;
            this.fixture = fixture;
            this.run = run;
        }
    }

    private static final class Run {
        Path sessionDir;
        Path instanceDir;
        Process server;
        String installedGabbroSha256;
        BufferedWriter serverIn;
        Process client;
        Path prismLog;
        long clientPid = -1L;
        ControlServer control;
        boolean headless;
    }

    static final class Options {
        final Path projectDir;
        final Path javaExecutable;
        final Path upstreamJar;
        final Path babricZip;
        final Path gabbroJar;
        final Path testkitJar;
        final Path clientJar;
        final Path instanceZip;
        final Path prismExecutable;
        final Path prismData;
        final Path instanceDir;
        final String workload;
        final long warmupSeconds;
        final long measureSeconds;
        final int runs;
        final boolean jfr;
        final String serverProperties;
        final Path clientJava;
        final String artifactReference;
        final String artifactRevision;
        final String expectedGabbroSha256;
        final String backend;
        final boolean clientJfr;

        boolean headless() {
            return "headless".equals(backend);
        }

        private Options(
                Path projectDir,
                Path javaExecutable,
                Path upstreamJar,
                Path babricZip,
                Path gabbroJar,
                Path testkitJar,
                Path clientJar,
                Path instanceZip,
                Path prismExecutable,
                Path prismData,
                Path instanceDir,
                String workload,
                long warmupSeconds,
                long measureSeconds,
                int runs,
                boolean jfr,
                String serverProperties,
                Path clientJava,
                String artifactReference,
                String artifactRevision,
                String expectedGabbroSha256,
                String backend,
                boolean clientJfr) {
            this.projectDir = projectDir;
            this.javaExecutable = javaExecutable;
            this.upstreamJar = upstreamJar;
            this.babricZip = babricZip;
            this.gabbroJar = gabbroJar;
            this.testkitJar = testkitJar;
            this.clientJar = clientJar;
            this.instanceZip = instanceZip;
            this.prismExecutable = prismExecutable;
            this.prismData = prismData;
            this.instanceDir = instanceDir;
            this.workload = workload;
            this.warmupSeconds = warmupSeconds;
            this.measureSeconds = measureSeconds;
            this.runs = runs;
            this.jfr = jfr;
            this.serverProperties = serverProperties;
            this.clientJava = clientJava;
            this.artifactReference = artifactReference;
            this.artifactRevision = artifactRevision;
            this.expectedGabbroSha256 = expectedGabbroSha256;
            this.backend = backend == null || backend.isBlank() ? "prism" : backend;
            this.clientJfr = clientJfr;
        }

        static Options parse(String[] args) {
            Map<String, String> values = pairs(args);
            Path projectDir = Path.of(required(values, "project-dir"));
            String appData = System.getenv("APPDATA");
            String localAppData = System.getenv("LOCALAPPDATA");
            Path prismData = supplied(values, "prism-data")
                    ? Path.of(chosen(values, "prism-data", ""))
                    : Path.of(appData == null ? "" : appData, "PrismLauncher");
            Path prismExecutable = supplied(values, "prism")
                    ? Path.of(chosen(values, "prism", ""))
                    : Path.of(localAppData == null ? "" : localAppData, "Programs", "PrismLauncher", "prismlauncher.exe");
            Path instanceDir = supplied(values, "instance")
                    ? Path.of(chosen(values, "instance", ""))
                    : prismData.resolve("instances").resolve("gabbro-testkit");
            String workload = chosen(values, "workload", "connected-idle");
            long warmup = supplied(values, "warmup")
                    ? DurationLimits.parseSeconds(chosen(values, "warmup", "2"), "warmup", 0L, DurationLimits.MAX_SECONDS)
                    : 2L;
            long measure = supplied(values, "measure")
                    ? DurationLimits.parseSeconds(chosen(values, "measure", "5"), "measure", 1L, DurationLimits.MAX_SECONDS)
                    : 5L;
            DurationLimits.requireNanosSum(warmup, measure);
            int runs = supplied(values, "runs") ? parseRuns(chosen(values, "runs", "1")) : 1;
            boolean jfr = supplied(values, "jfr") ? parseBool(chosen(values, "jfr", "false")) : false;
            String properties = supplied(values, "server-properties") ? chosen(values, "server-properties", "") : "";
            ServerProperties.jvmArguments(properties);
            WorkloadCatalog.require(workload);
            String configuredClient = supplied(values, "client-java") ? chosen(values, "client-java", "") : "";
            Path clientJava = ClientJava.resolve(Path.of(required(values, "java")), configuredClient);
            String backend = supplied(values, "backend") ? chosen(values, "backend", "prism") : "prism";
            if (!"prism".equals(backend) && !"headless".equals(backend)) {
                throw new IllegalArgumentException("backend must be prism or headless");
            }
            boolean clientJfr = supplied(values, "client-jfr") && parseBool(chosen(values, "client-jfr", "false"));
            if (clientJfr && !"headless".equals(backend)) {
                throw new IllegalArgumentException("client JFR is a headless diagnostic and is not a Prism measurement");
            }
            if (clientJfr && jfr) {
                throw new IllegalArgumentException("client JFR cannot share a session with the server profile recording");
            }
            Options options = new Options(
                    projectDir,
                    Path.of(required(values, "java")),
                    Path.of(required(values, "upstream-jar")),
                    Path.of(required(values, "babric-zip")),
                    Path.of(required(values, "gabbro-jar")),
                    Path.of(required(values, "testkit-jar")),
                    Path.of(required(values, "client-jar")),
                    Path.of(required(values, "instance-zip")),
                    prismExecutable,
                    prismData,
                    instanceDir,
                    workload,
                    warmup,
                    measure,
                    runs,
                    jfr,
                    properties,
                    clientJava,
                    "current",
                    "none",
                    null,
                    backend,
                    clientJfr);
            requireFile(options.javaExecutable, "Java executable");
            requireFile(options.upstreamJar, "Upstream JAR");
            requireFile(options.babricZip, "Babric zip");
            requireFile(options.gabbroJar, "Gabbro JAR");
            requireFile(options.testkitJar, "TestKit JAR");
            requireFile(options.clientJar, "Client JAR");
            requireFile(options.instanceZip, "Client instance zip");
            if (!options.headless()) {
                requireFile(options.prismExecutable, "Prism Launcher");
                if (!Files.isDirectory(options.prismData)) {
                    throw new IllegalArgumentException("Prism data directory is missing: " + options.prismData);
                }
            }
            return options;
        }

        Options forCell(String workload, long warmupSeconds, long measureSeconds, boolean jfr, String serverProperties) {
            WorkloadCatalog.require(workload);
            DurationLimits.requireNanosSum(warmupSeconds, measureSeconds);
            if (warmupSeconds < 0L || measureSeconds < 1L) {
                throw new IllegalArgumentException("a matrix cell needs a non-negative warmup and a positive measurement");
            }
            ServerProperties.jvmArguments(serverProperties == null ? "" : serverProperties);
            return copy(workload, warmupSeconds, measureSeconds, 1, jfr, serverProperties == null ? "" : serverProperties);
        }

        /**
         * Builds options for a portable test. It does not launch Prism or require the game JAR.
         * The real client benchmark still enters through {@link #parse}.
         */
        static Options materialize(
                Path projectDir,
                Path javaExecutable,
                Path upstreamJar,
                Path babricZip,
                Path gabbroJar,
                Path testkitJar,
                Path clientJar,
                Path instanceZip,
                Path prismExecutable,
                Path prismData,
                Path instanceDir,
                Path clientJava) {
            return new Options(
                    projectDir,
                    javaExecutable,
                    upstreamJar,
                    babricZip,
                    gabbroJar,
                    testkitJar,
                    clientJar,
                    instanceZip,
                    prismExecutable,
                    prismData,
                    instanceDir,
                    "connected-idle",
                    2L,
                    5L,
                    1,
                    false,
                    "",
                    clientJava,
                    "current",
                    "none",
                    null,
                    "prism",
                    false);
        }

        private Options copy(
                String workload,
                long warmupSeconds,
                long measureSeconds,
                int runs,
                boolean jfr,
                String serverProperties) {
            return new Options(
                    projectDir,
                    javaExecutable,
                    upstreamJar,
                    babricZip,
                    gabbroJar,
                    testkitJar,
                    clientJar,
                    instanceZip,
                    prismExecutable,
                    prismData,
                    instanceDir,
                    workload,
                    warmupSeconds,
                    measureSeconds,
                    runs,
                    jfr,
                    serverProperties,
                    clientJava,
                    artifactReference,
                    artifactRevision,
                    expectedGabbroSha256,
                    backend,
                    clientJfr);
        }

        Options withBackend(String backend) {
            if (!"prism".equals(backend) && !"headless".equals(backend)) {
                throw new IllegalArgumentException("backend must be prism or headless");
            }
            Options selected = new Options(
                    projectDir,
                    javaExecutable,
                    upstreamJar,
                    babricZip,
                    gabbroJar,
                    testkitJar,
                    clientJar,
                    instanceZip,
                    prismExecutable,
                    prismData,
                    instanceDir,
                    workload,
                    warmupSeconds,
                    measureSeconds,
                    runs,
                    jfr,
                    serverProperties,
                    clientJava,
                    artifactReference,
                    artifactRevision,
                    expectedGabbroSha256,
                    backend,
                    clientJfr);
            if (!selected.headless()) {
                requireFile(selected.prismExecutable, "Prism Launcher");
                if (!Files.isDirectory(selected.prismData)) {
                    throw new IllegalArgumentException("Prism data directory is missing: " + selected.prismData);
                }
            }
            return selected;
        }

        Options withServerArtifact(Path gabbroJar, String artifactReference, String artifactRevision, String artifactSha256) {
            if (gabbroJar == null || artifactReference == null || artifactRevision == null || artifactRevision.isBlank()) {
                throw new IllegalArgumentException("a matrix cell needs the selected Gabbro JAR and its revision");
            }
            if (artifactSha256 == null || !artifactSha256.matches("[0-9a-f]{64}")) {
                throw new IllegalArgumentException("a matrix cell needs the SHA-256 of the selected Gabbro JAR");
            }
            return new Options(
                    projectDir,
                    javaExecutable,
                    upstreamJar,
                    babricZip,
                    gabbroJar,
                    testkitJar,
                    clientJar,
                    instanceZip,
                    prismExecutable,
                    prismData,
                    instanceDir,
                    workload,
                    warmupSeconds,
                    measureSeconds,
                    runs,
                    jfr,
                    serverProperties,
                    clientJava,
                    artifactReference,
                    artifactRevision,
                    artifactSha256,
                    backend,
                    clientJfr);
        }

        private static int parseRuns(String raw) {
            long runs = DurationLimits.parseSeconds(raw, "runs", 1L, 20L);
            return (int) runs;
        }

        private static boolean parseBool(String raw) {
            if ("true".equals(raw)) {
                return true;
            }
            if ("false".equals(raw)) {
                return false;
            }
            throw new IllegalArgumentException("jfr must be true or false");
        }

        private static boolean supplied(Map<String, String> values, String name) {
            return "yes".equals(values.get(name + "-supplied"));
        }

        private static String chosen(Map<String, String> values, String name, String fallback) {
            if (!supplied(values, name)) {
                return fallback;
            }
            String value = values.get(name + "-raw");
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(name + " is required");
            }
            return value;
        }

        private static String required(Map<String, String> values, String name) {
            String value = values.get(name);
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(name + " is required");
            }
            return value;
        }

        private static void requireFile(Path path, String label) {
            if (!Files.isRegularFile(path)) {
                throw new IllegalArgumentException(label + " is missing: " + path);
            }
        }

        private static Map<String, String> pairs(String[] args) {
            if (args == null || args.length % 2 != 0) {
                throw new IllegalArgumentException("client benchmark arguments must be --name value pairs");
            }
            Map<String, String> values = new LinkedHashMap<>();
            for (int index = 0; index < args.length; index += 2) {
                String name = args[index];
                if (name == null || !name.startsWith("--") || name.length() < 3) {
                    throw new IllegalArgumentException("Unexpected client benchmark argument " + name);
                }
                values.put(name.substring(2), args[index + 1]);
            }
            return values;
        }
    }
}
