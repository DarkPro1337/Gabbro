package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.gabbromc.gabbro.LoadedChunkLookupFlag;
import org.gabbromc.gabbro.ObservabilityFlags;
import org.gabbromc.gabbro.harness.BenchmarkConfig;
import org.gabbromc.gabbro.harness.GcLogSummary;
import org.gabbromc.gabbro.harness.PreparedWorld;
import org.gabbromc.gabbro.harness.RunChecks;
import org.gabbromc.gabbro.harness.SessionManifest;
import org.gabbromc.gabbro.harness.SessionPaths;

/**
 * Sequential benchmark sessions. Formal comparisons keep one JVM per run and one automatic
 * window. {@code gabbro.bench.windows} arms several windows in one interactive Gabbro JVM
 * and is not a formal comparison.
 */
public final class BenchmarkDriver {
    static final String SEED = "gabbro-m2";
    static final String VIEW_DISTANCE = "10";
    static final String DIFFICULTY = "2";
    static final String SPAWN_MONSTERS = "true";
    private static final String HOST = "127.0.0.1";
    private static final Pattern DONE_NS = Pattern.compile("Done \\((\\d+)ns\\)");
    private static final List<String> ARGUMENTS = List.of(
            "--project-dir",
            "--java",
            "--upstream-jar",
            "--babric-zip",
            "--gabbro-jar",
            "--mod-version",
            "--game-version",
            "--warmup-raw",
            "--warmup-supplied",
            "--measure-raw",
            "--measure-supplied",
            "--runs-raw",
            "--runs-supplied",
            "--scenario-raw",
            "--scenario-supplied",
            "--jfr-raw",
            "--jfr-supplied",
            "--configs-raw",
            "--configs-supplied",
            "--windows-raw",
            "--windows-supplied",
            "--manual-raw",
            "--manual-supplied");
    private static final Set<String> OPTIONAL = Set.of(
            "--profile-probe-raw",
            "--profile-probe-supplied",
            "--loaded-chunk-lookup-raw",
            "--loaded-chunk-lookup-supplied",
            "--observability-loop-raw",
            "--observability-phases-raw",
            "--observability-periodic-raw",
            "--observability-report-seconds-raw");

    private BenchmarkDriver() {
    }

    public static void main(String[] args) {
        try {
            execute(args);
        } catch (IllegalArgumentException | IllegalStateException exception) {
            System.err.println(exception.getMessage() == null ? exception.toString() : exception.getMessage());
            System.exit(1);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            System.err.println("Benchmark run was interrupted");
            System.exit(1);
        } catch (Exception exception) {
            String message = exception.getMessage() == null ? exception.toString() : exception.getMessage();
            System.err.println(message);
            exception.printStackTrace(System.err);
            System.exit(1);
        }
    }

    static void execute(String[] args) throws Exception {
        Options options = Options.from(parseArguments(args));
        Settings settings = Settings.parse(options);
        requireFile(options.javaExecutable, "Java executable");
        requireFile(options.upstreamJar, "Upstream JAR");
        requireFile(options.babricZip, "Babric zip");
        requireFile(options.gabbroJar, "Gabbro JAR");
        Path lockPath = options.projectDir.resolve("run/benchmarks/benchmark.lock");
        BenchmarkLock lock = BenchmarkLock.acquire(lockPath);
        boolean release = true;
        try {
            log("Benchmark lock acquired " + lockPath);
            Session session = Session.open(options, settings);
            try {
                session.execute();
            } catch (Exception failure) {
                session.fail();
                throw failure;
            }
        } finally {
            try {
                ServerLaunch.stopActive();
            } catch (RuntimeException stopFailure) {
                release = false;
                throw stopFailure;
            } finally {
                if (release && !ServerLaunch.serverRunning()) {
                    lock.close();
                }
            }
        }
    }

    static Map<String, String> parseArguments(String[] args) {
        if (args == null || args.length % 2 != 0) {
            throw new IllegalArgumentException("benchmark arguments must be --name value pairs");
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (int index = 0; index < args.length; index += 2) {
            String name = args[index];
            if (name == null || !name.startsWith("--") || name.length() < 3) {
                throw new IllegalArgumentException("Unexpected benchmark argument " + name);
            }
            if (values.containsKey(name)) {
                throw new IllegalArgumentException("Duplicate benchmark argument " + name);
            }
            values.put(name, args[index + 1] == null ? "" : args[index + 1]);
        }
        for (String name : values.keySet()) {
            if (!ARGUMENTS.contains(name) && !OPTIONAL.contains(name)) {
                throw new IllegalArgumentException("Unexpected benchmark argument " + name);
            }
        }
        for (String name : ARGUMENTS) {
            if (!values.containsKey(name)) {
                throw new IllegalArgumentException("Missing benchmark argument " + name);
            }
        }
        return values;
    }

    private static void requireFile(Path path, String label) {
        if (!Files.isRegularFile(path)) {
            throw new IllegalStateException(label + " not found at " + path);
        }
    }

    private static void log(String line) {
        System.out.println(line);
        System.out.flush();
    }

    private static String port(String config) {
        return switch (config) {
            case "original" -> "35581";
            case "babric" -> "35582";
            case "gabbro" -> "35583";
            default -> throw new IllegalArgumentException("config is not a benchmark configuration");
        };
    }

    private static final class Options {
        final Path projectDir;
        final Path javaExecutable;
        final Path upstreamJar;
        final Path babricZip;
        final Path gabbroJar;
        final String modVersion;
        final String gameVersion;
        final String warmupRaw;
        final String warmupSupplied;
        final String measureRaw;
        final String measureSupplied;
        final String runsRaw;
        final String runsSupplied;
        final String scenarioRaw;
        final String scenarioSupplied;
        final String jfrRaw;
        final String jfrSupplied;
        final String configsRaw;
        final String configsSupplied;
        final String windowsRaw;
        final String windowsSupplied;
        final String manualRaw;
        final String manualSupplied;
        final boolean profileProbe;
        final boolean loadedChunkLookup;
        final ObservabilityFlags.Snapshot observability;

        private Options(Map<String, String> arguments) {
            projectDir = Path.of(required(arguments, "--project-dir")).toAbsolutePath().normalize();
            javaExecutable = Path.of(required(arguments, "--java"));
            upstreamJar = Path.of(required(arguments, "--upstream-jar"));
            babricZip = Path.of(required(arguments, "--babric-zip"));
            gabbroJar = Path.of(required(arguments, "--gabbro-jar"));
            modVersion = required(arguments, "--mod-version");
            gameVersion = required(arguments, "--game-version");
            warmupRaw = arguments.get("--warmup-raw");
            warmupSupplied = presence(arguments, "--warmup-supplied");
            measureRaw = arguments.get("--measure-raw");
            measureSupplied = presence(arguments, "--measure-supplied");
            runsRaw = arguments.get("--runs-raw");
            runsSupplied = presence(arguments, "--runs-supplied");
            scenarioRaw = arguments.get("--scenario-raw");
            scenarioSupplied = presence(arguments, "--scenario-supplied");
            jfrRaw = arguments.get("--jfr-raw");
            jfrSupplied = presence(arguments, "--jfr-supplied");
            configsRaw = arguments.get("--configs-raw");
            configsSupplied = presence(arguments, "--configs-supplied");
            windowsRaw = arguments.get("--windows-raw");
            windowsSupplied = presence(arguments, "--windows-supplied");
            manualRaw = arguments.get("--manual-raw");
            manualSupplied = presence(arguments, "--manual-supplied");
            profileProbe = "true".equals(arguments.get("--profile-probe-raw"));
            loadedChunkLookup = LoadedChunkLookupFlag.selected(
                    arguments.get("--loaded-chunk-lookup-raw"),
                    arguments.get("--loaded-chunk-lookup-supplied"));
            observability = ObservabilityFlags.parse(
                    arguments.get("--observability-loop-raw"),
                    arguments.get("--observability-phases-raw"),
                    arguments.get("--observability-periodic-raw"),
                    arguments.get("--observability-report-seconds-raw"));
        }

        static Options from(Map<String, String> arguments) {
            return new Options(arguments);
        }

        private static String required(Map<String, String> arguments, String name) {
            String value = arguments.get(name);
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(name + " is blank");
            }
            return value;
        }

        private static String presence(Map<String, String> arguments, String name) {
            String value = arguments.get(name);
            if (!"yes".equals(value) && !"no".equals(value)) {
                throw new IllegalArgumentException(name + " must be yes or no");
            }
            return value;
        }
    }

    private static final class Settings {
        final long warmupSeconds;
        final long measureSeconds;
        final int runs;
        final String scenario;
        final boolean jfr;
        final String configs;
        final String mode;
        final String windows;
        final List<String> configList;
        final List<String> scenarios;
        final List<long[]> windowList;
        final boolean manual;
        final boolean loadedChunkLookup;
        final ObservabilityFlags.Snapshot observability;

        private Settings(Map<String, String> values, boolean loadedChunkLookup, ObservabilityFlags.Snapshot observability) {
            manual = Boolean.parseBoolean(values.get("manual"));
            warmupSeconds = manual ? 0L : Long.parseLong(values.get("warmupSeconds"));
            measureSeconds = manual ? 0L : Long.parseLong(values.get("measureSeconds"));
            runs = Integer.parseInt(values.get("runs"));
            scenario = values.get("scenario");
            jfr = Boolean.parseBoolean(values.get("jfr"));
            configs = values.get("configs");
            mode = values.get("mode");
            windows = values.get("windows");
            configList = BenchmarkConfig.parseConfigs(configs);
            scenarios = switch (scenario) {
                case "warm" -> List.of("warm");
                case "cold" -> List.of("cold");
                case "both" -> List.of("cold", "warm");
                default -> throw new IllegalArgumentException("gabbro.bench.scenario must be warm, cold, or both");
            };
            windowList = "interactive".equals(mode) ? BenchmarkConfig.parseWindows(windows) : List.of();
            this.loadedChunkLookup = loadedChunkLookup;
            this.observability = observability;
        }

        static Settings parse(Options options) {
            String text = BenchmarkConfig.resolve(
                    options.warmupRaw,
                    options.warmupSupplied,
                    options.measureRaw,
                    options.measureSupplied,
                    options.runsRaw,
                    options.runsSupplied,
                    options.scenarioRaw,
                    options.scenarioSupplied,
                    options.jfrRaw,
                    options.jfrSupplied,
                    options.configsRaw,
                    options.configsSupplied,
                    options.windowsRaw,
                    options.windowsSupplied,
                    options.manualRaw,
                    options.manualSupplied);
            Map<String, String> values = new LinkedHashMap<>();
            for (String line : text.split("\\R")) {
                int split = line.indexOf('=');
                if (split > 0) {
                    values.put(line.substring(0, split), line.substring(split + 1));
                }
            }
            return new Settings(values, options.loadedChunkLookup, options.observability);
        }

        boolean interactive() {
            return "interactive".equals(mode);
        }

        boolean manual() {
            return manual;
        }
    }

    private static final class Session {
        final Options options;
        final Settings settings;
        final Path directory;
        final String sessionId;
        final String startedUtc;
        final String gitRevision;
        final String gitDirty;
        final String upstreamSha;
        final String babricSha;
        final String jvmVersion;
        final Path summaryFile;
        String fixtureName;
        String fixtureHash = "unavailable";
        long fixtureSetupMs;
        Path publishedFixture;

        private Session(Options options, Settings settings, Path directory, String sessionId, String startedUtc) {
            this.options = options;
            this.settings = settings;
            this.directory = directory;
            this.sessionId = sessionId;
            this.startedUtc = startedUtc;
            String revision = BenchmarkFiles.command(options.projectDir, 15, "git", "rev-parse", "HEAD");
            String porcelain = BenchmarkFiles.command(options.projectDir, 15, "git", "status", "--porcelain");
            gitRevision = revision != null && revision.matches("[0-9a-fA-F]{7,64}") ? revision : "unavailable";
            if ("unavailable".equals(gitRevision) || porcelain == null) {
                gitDirty = "unavailable";
            } else if (porcelain.isEmpty()) {
                gitDirty = "false";
            } else {
                gitDirty = "true";
            }
            BenchmarkFiles.write(directory.resolve("git-status.txt"), porcelain == null ? "unavailable\n" : porcelain + "\n");
            upstreamSha = BenchmarkFiles.sha256(options.upstreamJar);
            babricSha = BenchmarkFiles.sha256(options.babricZip);
            jvmVersion = BenchmarkFiles.javaVersion(options.javaExecutable);
            summaryFile = directory.resolve(summaryName(settings));
            fixtureName = settings.scenarios.contains("warm") ? "pending" : "not-used";
        }

        static Session open(Options options, Settings settings) {
            Instant now = Instant.now();
            String startedUtc = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'")
                    .withZone(ZoneOffset.UTC)
                    .format(now);
            String sessionId = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmssSSS'Z'")
                    .withZone(ZoneOffset.UTC)
                    .format(now)
                    + "-"
                    + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
            Path directory = options.projectDir.resolve("run/benchmarks/sessions").resolve(sessionId);
            SessionPaths.createFresh(directory.toString());
            Session session = new Session(options, settings, directory, sessionId, startedUtc);
            session.publish("incomplete");
            BenchmarkFiles.write(session.summaryFile, RunResult.SUMMARY_HEADER);
            log("Benchmark session " + directory);
            log("Benchmark configs=" + settings.configs
                    + " mode=" + settings.mode
                    + " scenario=" + settings.scenario
                    + " runs=" + settings.runs
                    + " windows=" + settings.windows);
            return session;
        }

        void execute() throws InterruptedException {
            for (String scenario : settings.scenarios) {
                for (String config : settings.configList) {
                    for (int run = 1; run <= settings.runs; run++) {
                        runOne(scenario, config, run);
                    }
                }
            }
            publish("complete");
            log("Benchmark summary: " + summaryFile);
        }

        void fail() {
            if ("pending".equals(fixtureName)) {
                fixtureName = "failed";
            }
            try {
                publish("failed");
            } catch (RuntimeException exception) {
                System.err.println("Could not record the failed session manifest: " + exception.getMessage());
            }
        }

        private void runOne(String scenario, String config, int run) throws InterruptedException {
            Path world = null;
            if ("warm".equals(scenario)) {
                world = resolveFixture().resolve("baseline");
            }
            long setupStart = System.nanoTime();
            Path workDir = directory.resolve(config).resolve(scenario).resolve(Integer.toString(run));
            SessionPaths.createFresh(workDir.toString());
            long runtimeSetupMs = 0L;
            long worldCopyMs = 0L;
            if (!"original".equals(config)) {
                long runtimeStart = System.nanoTime();
                BenchmarkFiles.extractRuntime(options.babricZip, workDir);
                try {
                    Files.copy(options.upstreamJar, workDir.resolve("server.jar"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    Files.createDirectories(workDir.resolve("mods"));
                    if ("gabbro".equals(config)) {
                        Files.copy(
                                options.gabbroJar,
                                workDir.resolve("mods").resolve("gabbro.jar"),
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    }
                } catch (IOException exception) {
                    throw new IllegalStateException("Could not prepare the runtime in " + workDir);
                }
                runtimeSetupMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - runtimeStart);
            }
            String serverPort = port(config);
            BenchmarkFiles.writeServerProperties(workDir, serverPort);
            if (world != null) {
                long copyStart = System.nanoTime();
                BenchmarkFiles.copyWorld(world, workDir.resolve("baseline"));
                worldCopyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - copyStart);
            }
            long setupMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - setupStart);
            boolean automaticWindow = "gabbro".equals(config) && !settings.interactive() && !settings.manual();
            Path profileDirectory = settings.manual() ? workDir.resolve("profiles") : null;
            List<String> command = command(config, serverPort, automaticWindow, profileDirectory);
            log("Benchmark " + config + " " + scenario + " run " + run + " on " + HOST + ":" + serverPort);
            ServerLaunch.Observation observation;
            try {
                if (options.profileProbe) {
                    if (!settings.manual()) {
                        throw new IllegalStateException("profile probe requires a manual session");
                    }
                    observation = ServerLaunch.runProfileProbe(workDir, command);
                    log("Profile evidence " + profileDirectory);
                } else if (settings.manual()) {
                    observation = ServerLaunch.runManual(workDir, command);
                } else if (settings.interactive()) {
                    observation = ServerLaunch.runInteractive(workDir, command, settings.windowList);
                } else if ("gabbro".equals(config)) {
                    observation = ServerLaunch.runGabbro(workDir, command, settings.warmupSeconds, settings.measureSeconds);
                } else {
                    observation = ServerLaunch.runPlain(workDir, command, settings.warmupSeconds, settings.measureSeconds);
                }
            } catch (RuntimeException failure) {
                throw explained(workDir.resolve("logs/latest.log"), failure);
            }
            record(
                    workDir,
                    observation,
                    scenario,
                    config,
                    run,
                    serverPort,
                    setupMs,
                    runtimeSetupMs,
                    worldCopyMs,
                    profileDirectory);
        }

        private void record(
                Path workDir,
                ServerLaunch.Observation observation,
                String scenario,
                String config,
                int run,
                String serverPort,
                long setupMs,
                long runtimeSetupMs,
                long worldCopyMs,
                Path profileDirectory) {
            long processingStart = System.nanoTime();
            Path logFile = observation.logFile;
            String logText = observation.logText;
            try {
                if ("gabbro".equals(config)) {
                    RunChecks.requireGabbroRun(
                            Integer.toString(observation.exitCode),
                            logText,
                            HOST,
                            serverPort,
                            options.modVersion,
                            options.gameVersion,
                            Boolean.toString(settings.loadedChunkLookup));
                    RunChecks.requireWorkloadFlags(
                            profileDirectory, Boolean.toString(settings.loadedChunkLookup));
                    int expected = settings.manual()
                            ? BenchEvents.count(logText, BenchEvents.BENCH)
                            : settings.interactive() ? settings.windowList.size() : 1;
                    BenchEvents.requireOrder(logText, expected, settings.interactive() || settings.manual());
                } else if ("babric".equals(config)) {
                    RunChecks.requirePlainBabric(Integer.toString(observation.exitCode), logText, HOST, serverPort);
                } else {
                    RunChecks.requireRun(Integer.toString(observation.exitCode), logText, HOST, serverPort);
                }
            } catch (RuntimeException failure) {
                throw explained(logFile, failure);
            }
            String doneNs = "n/a";
            Matcher done = DONE_NS.matcher(logText);
            if (done.find()) {
                doneNs = done.group(1);
            }
            Path gcFile = workDir.resolve("gc.log");
            String availability = gcAvailability(gcFile);
            String gcText = "present".equals(availability) ? BenchmarkFiles.read(gcFile) : "";
            long processingMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - processingStart);
            List<RunResult> rows = new ArrayList<>();
            for (int index = 0; index < observation.spans.size(); index++) {
                ServerLaunch.Span span = observation.spans.get(index);
                long warmupSeconds = settings.interactive()
                        ? settings.windowList.get(index)[0]
                        : settings.warmupSeconds;
                long measureSeconds = settings.interactive()
                        ? settings.windowList.get(index)[1]
                        : settings.measureSeconds;
                RunResult result = new RunResult();
                result.config = config;
                result.scenario = scenario;
                result.run = run;
                result.windowIndex = span.index;
                result.setupMs = setupMs;
                result.startupMs = observation.startupMs;
                result.warmupMs = span.warmupMs;
                result.measurementMs = span.measurementMs;
                result.shutdownMs = observation.shutdownMs;
                result.processingMs = processingMs;
                result.runtimeSetupMs = runtimeSetupMs;
                result.worldCopyMs = worldCopyMs;
                result.readyMs = observation.startupMs;
                result.javaVersion = BenchmarkFiles.sanitize(jvmVersion);
                result.warmupSeconds = Long.toString(warmupSeconds);
                result.measureSeconds = Long.toString(measureSeconds);
                result.jfr = Boolean.toString(settings.jfr);
                result.loadedChunkLookup = "gabbro".equals(config)
                        ? RunChecks.effectiveLoadedChunkLookup(logText)
                        : "false";
                result.doneNs = doneNs;
                fillGc(result, availability, gcText, warmupSeconds, measureSeconds, span);
                if ("gabbro".equals(config)) {
                    fillGabbro(result, logText, index + 1);
                }
                rows.add(result);
            }
            for (int index = 0; index < rows.size(); index++) {
                RunResult result = rows.get(index);
                String text = result.properties();
                Path resultFile = rows.size() == 1
                        ? workDir.resolve("result.properties")
                        : workDir.resolve("result-" + result.windowIndex + ".properties");
                BenchmarkFiles.write(resultFile, text);
                BenchmarkFiles.append(summaryFile, result.summaryRow());
                log("Phases config=" + result.config
                        + " scenario=" + result.scenario
                        + " run=" + result.run
                        + " window=" + result.windowIndex
                        + " setupMs=" + result.setupMs
                        + " runtimeSetupMs=" + result.runtimeSetupMs
                        + " worldCopyMs=" + result.worldCopyMs
                        + " startupMs=" + result.startupMs
                        + " warmupMs=" + result.warmupMs
                        + " measurementMs=" + result.measurementMs
                        + " shutdownMs=" + result.shutdownMs
                        + " processingMs=" + result.processingMs
                        + " openOffsetMs=" + observation.spans.get(index).openOffsetMs
                        + " closeOffsetMs=" + observation.spans.get(index).closeOffsetMs);
                log("Recorded " + resultFile);
            }
        }

        private void fillGc(
                RunResult result,
                String availability,
                String gcText,
                long warmupSeconds,
                long measureSeconds,
                ServerLaunch.Span span) {
            double from;
            double to;
            if (settings.interactive()) {
                double[] cut = GcCuts.interactive(span.openOffsetMs, span.closeOffsetMs);
                from = cut[0];
                to = cut[1];
            } else {
                double[] cut = GcCuts.formal(result.readyMs, warmupSeconds, measureSeconds);
                from = cut[0];
                to = cut[1];
            }
            String report = GcLogSummary.report(availability, gcText, Double.toString(from), Double.toString(to));
            String[] parts = report.split(" ");
            if (parts.length != 3) {
                throw new IllegalStateException("GC report is incomplete: " + report);
            }
            result.gcPauses = parts[0];
            result.gcPauseMs = parts[1];
            result.gcMaxPauseMs = parts[2];
        }

        private static void fillGabbro(RunResult result, String logText, int occurrence) {
            String line = BenchEvents.benchLine(logText, occurrence);
            String index = BenchmarkFiles.optionalField(line, "index");
            int parsedIndex = index == null ? occurrence : Integer.parseInt(index);
            if (parsedIndex != occurrence || parsedIndex != result.windowIndex) {
                throw new IllegalStateException("Benchmark window index is out of order");
            }
            result.elapsedMs = BenchmarkFiles.field(line, "elapsedMs");
            result.count = BenchmarkFiles.field(line, "count");
            result.meanMspt = BenchmarkFiles.field(line, "meanMspt");
            result.p50 = BenchmarkFiles.field(line, "p50");
            result.p95 = BenchmarkFiles.field(line, "p95");
            result.p99 = BenchmarkFiles.field(line, "p99");
            result.max = BenchmarkFiles.field(line, "max");
            result.over50ms = BenchmarkFiles.field(line, "over50ms");
            result.tps = BenchmarkFiles.field(line, "tps");
            result.window = BenchmarkFiles.field(line, "window");
            result.meanIntervalMs = BenchmarkFiles.field(line, "meanIntervalMs");
            result.intervalMinusMeanMs = BenchmarkFiles.field(line, "intervalMinusMeanMs");
            result.wallMs = BenchmarkFiles.field(line, "wallMs");
            result.nominalMs = BenchmarkFiles.field(line, "nominalMs");
            result.overshootMs = BenchmarkFiles.field(line, "overshootMs");
            result.lastReturnMs = BenchmarkFiles.field(line, "lastReturnMs");
            result.effectiveTps = BenchmarkFiles.field(line, "effectiveTps");
        }

        private List<String> command(String config, String serverPort, boolean automaticWindow, Path profileDirectory) {
            List<String> command = JvmFlags.prefix(
                    options.javaExecutable,
                    automaticWindow,
                    settings.warmupSeconds,
                    settings.measureSeconds,
                    settings.jfr);
            if ("gabbro".equals(config) && settings.loadedChunkLookup) {
                command.add("-D" + LoadedChunkLookupFlag.PROPERTY + "=true");
            }
            if ("gabbro".equals(config)) {
                addObservabilityArguments(command, settings.observability);
            }
            if (profileDirectory != null) {
                command.add("-D" + org.gabbromc.gabbro.ProfileSession.DIRECTORY_PROPERTY + "="
                        + profileDirectory.toAbsolutePath());
            }
            if ("original".equals(config)) {
                command.add("-jar");
                command.add(options.upstreamJar.toString());
                command.add("--nogui");
            } else {
                command.add("-jar");
                command.add("fabric-server-launch.jar");
                command.add("nogui");
            }
            command.add("--offline");
            command.add("--world");
            command.add("baseline");
            command.add("--port");
            command.add(serverPort);
            return command;
        }

        private Path resolveFixture() {
            if (publishedFixture != null) {
                return publishedFixture;
            }
            long started = System.nanoTime();
            Path root = options.projectDir.resolve("run/benchmarks/fixtures");
            Path found = findFixture(root);
            Path selected = found == null ? prepareFixture(root) : found;
            fixtureSetupMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
            publishedFixture = selected;
            fixtureName = selected.getFileName().toString();
            fixtureHash = BenchmarkFiles.sha256(selected.resolve("baseline/level.dat"));
            publish("incomplete");
            return selected;
        }

        private Path findFixture(Path root) {
            if (!Files.isDirectory(root)) {
                BenchmarkFiles.write(directory.resolve("fixture-rejections.txt"), "none\n");
                return null;
            }
            StringBuilder rejections = new StringBuilder();
            Path match = null;
            List<Path> directories = new ArrayList<>();
            try (Stream<Path> listing = Files.list(root)) {
                listing.filter(Files::isDirectory).forEach(directories::add);
            } catch (IOException exception) {
                throw new IllegalStateException("Could not read fixtures under " + root);
            }
            directories.sort(Comparator.comparing((Path path) -> path.getFileName().toString()).reversed());
            for (Path candidate : directories) {
                Path record = candidate.resolve("fixture.properties");
                Path level = candidate.resolve("baseline/level.dat");
                String text = Files.isRegularFile(record) ? BenchmarkFiles.read(record) : "status=missing";
                String hash = "missing";
                String bytes = "0";
                if (Files.isRegularFile(level)) {
                    try {
                        if (Files.size(level) > 0L) {
                            hash = BenchmarkFiles.sha256(level);
                            bytes = Long.toString(Files.size(level));
                        }
                    } catch (IOException exception) {
                        hash = "missing";
                        bytes = "0";
                    }
                }
                String decision = PreparedWorld.acceptance(
                        text,
                        upstreamSha,
                        SEED,
                        VIEW_DISTANCE,
                        DIFFICULTY,
                        SPAWN_MONSTERS,
                        hash,
                        bytes);
                if ("ok".equals(decision) && match == null) {
                    match = candidate;
                } else if (!"ok".equals(decision)) {
                    rejections.append(candidate.getFileName()).append(": ").append(decision).append('\n');
                }
            }
            BenchmarkFiles.write(
                    directory.resolve("fixture-rejections.txt"),
                    rejections.length() == 0 ? "none\n" : rejections.toString());
            return match;
        }

        private Path prepareFixture(Path root) {
            Path staging = root.resolve(sessionId + "-prep");
            SessionPaths.createFresh(staging.toString());
            BenchmarkFiles.writeServerProperties(staging, "35580");
            log("Preparing warm-world fixture " + staging.getFileName() + " with seed " + SEED);
            List<String> command = JvmFlags.prefix(options.javaExecutable, false, 0, 0, false);
            command.add("-jar");
            command.add(options.upstreamJar.toString());
            command.add("--nogui");
            command.add("--offline");
            command.add("--world");
            command.add("baseline");
            command.add("--port");
            command.add("35580");
            ServerLaunch.Observation observation;
            try {
                observation = ServerLaunch.runSettle(staging, command, 8);
                RunChecks.requireRun(Integer.toString(observation.exitCode), observation.logText, HOST, "35580");
                requireLevel(staging);
            } catch (RuntimeException failure) {
                throw explained(staging.resolve("logs/latest.log"), failure);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw explained(staging.resolve("logs/latest.log"), new IllegalStateException("Benchmark run was interrupted"));
            }
            Path level = staging.resolve("baseline/level.dat");
            String hash = BenchmarkFiles.sha256(level);
            String bytes;
            try {
                bytes = Long.toString(Files.size(level));
            } catch (IOException exception) {
                throw new IllegalStateException("World save is missing at " + level);
            }
            String draft = "status=published\n"
                    + "upstreamSha256=" + upstreamSha + "\n"
                    + "seed=" + SEED + "\n"
                    + "viewDistance=" + VIEW_DISTANCE + "\n"
                    + "difficulty=" + DIFFICULTY + "\n"
                    + "spawnMonsters=" + SPAWN_MONSTERS + "\n"
                    + "levelDatSha256=" + hash + "\n"
                    + "levelDatBytes=" + bytes + "\n";
            String decision = PreparedWorld.acceptance(
                    draft,
                    upstreamSha,
                    SEED,
                    VIEW_DISTANCE,
                    DIFFICULTY,
                    SPAWN_MONSTERS,
                    hash,
                    bytes);
            if (!"ok".equals(decision)) {
                throw new IllegalStateException("Prepared world failed provenance check: " + decision);
            }
            BenchmarkFiles.write(staging.resolve("fixture.properties"), draft);
            return staging;
        }

        private static void requireLevel(Path workDir) {
            Path level = workDir.resolve("baseline/level.dat");
            try {
                if (!Files.isRegularFile(level) || Files.size(level) == 0L) {
                    throw new IllegalStateException("World save is missing at " + level);
                }
            } catch (IOException exception) {
                throw new IllegalStateException("World save is missing at " + level);
            }
        }

        private void publish(String status) {
            String jvmArguments = JvmFlags.manifestArguments(settings.jfr);
            if (settings.loadedChunkLookup) {
                jvmArguments = jvmArguments + " -D" + LoadedChunkLookupFlag.PROPERTY + "=true";
            }
            jvmArguments = jvmArguments + observabilityArguments(settings.observability);
            String draft = "status=" + status + "\n"
                    + "startedUtc=" + startedUtc + "\n"
                    + "gitRevision=" + gitRevision + "\n"
                    + "gitDirty=" + gitDirty + "\n"
                    + "upstreamSha256=" + upstreamSha + "\n"
                    + "babricSha256=" + babricSha + "\n"
                    + "jvmVersion=" + BenchmarkFiles.sanitize(jvmVersion) + "\n"
                    + "jvmArguments=" + BenchmarkFiles.sanitize(jvmArguments) + "\n"
                    + "warmupSeconds=" + scheduleText(settings, true) + "\n"
                    + "measureSeconds=" + scheduleText(settings, false) + "\n"
                    + "runs=" + settings.runs + "\n"
                    + "scenario=" + settings.scenario + "\n"
                    + "jfr=" + settings.jfr + "\n"
                    + "configs=" + settings.configs + "\n"
                    + "mode=" + settings.mode + "\n"
                    + "windows=" + settings.windows + "\n"
                    + "loadedChunkLookup=" + settings.loadedChunkLookup + "\n"
                    + "observabilityLoop=" + settings.observability.loop() + "\n"
                    + "observabilityPhases=" + settings.observability.phases() + "\n"
                    + "observabilityPeriodic=" + settings.observability.periodic() + "\n"
                    + "observabilityReportSeconds=" + settings.observability.reportSeconds() + "\n"
                    + "fixtureSetupMs=" + fixtureSetupMs + "\n"
                    + "seed=" + SEED + "\n"
                    + "viewDistance=" + VIEW_DISTANCE + "\n"
                    + "difficulty=" + DIFFICULTY + "\n"
                    + "spawnMonsters=" + SPAWN_MONSTERS + "\n"
                    + "fixture=" + fixtureName + "\n"
                    + "fixtureLevelDatSha256=" + fixtureHash + "\n";
            BenchmarkFiles.write(directory.resolve("manifest.properties"), SessionManifest.render(draft));
        }

        private static String scheduleText(Settings settings, boolean warmup) {
            if (settings.manual()) {
                return "unscheduled";
            }
            if (settings.interactive()) {
                return "per-window";
            }
            return Long.toString(warmup ? settings.warmupSeconds : settings.measureSeconds);
        }

        private static String summaryName(Settings settings) {
            if (settings.interactive() && settings.jfr) {
                return "summary-interactive-jfr.tsv";
            }
            if (settings.interactive()) {
                return "summary-interactive.tsv";
            }
            if (settings.jfr) {
                return "summary-jfr.tsv";
            }
            return "summary.tsv";
        }

        private static void addObservabilityArguments(List<String> command, ObservabilityFlags.Snapshot flags) {
            if (flags.loop()) {
                command.add("-D" + ObservabilityFlags.LOOP_PROPERTY + "=true");
            }
            if (flags.phases()) {
                command.add("-D" + ObservabilityFlags.PHASES_PROPERTY + "=true");
            }
            if (flags.periodic()) {
                command.add("-D" + ObservabilityFlags.PERIODIC_PROPERTY + "=true");
            }
            if (flags.reportSeconds() != ObservabilityFlags.DEFAULT_REPORT_SECONDS) {
                command.add("-D" + ObservabilityFlags.REPORT_SECONDS_PROPERTY + "=" + flags.reportSeconds());
            }
        }

        private static String observabilityArguments(ObservabilityFlags.Snapshot flags) {
            StringBuilder text = new StringBuilder();
            if (flags.loop()) {
                text.append(" -D").append(ObservabilityFlags.LOOP_PROPERTY).append("=true");
            }
            if (flags.phases()) {
                text.append(" -D").append(ObservabilityFlags.PHASES_PROPERTY).append("=true");
            }
            if (flags.periodic()) {
                text.append(" -D").append(ObservabilityFlags.PERIODIC_PROPERTY).append("=true");
            }
            if (flags.reportSeconds() != ObservabilityFlags.DEFAULT_REPORT_SECONDS) {
                text.append(" -D").append(ObservabilityFlags.REPORT_SECONDS_PROPERTY).append("=")
                        .append(flags.reportSeconds());
            }
            return text.toString();
        }

        private static String gcAvailability(Path file) {
            if (!Files.exists(file)) {
                return "missing";
            }
            if (!Files.isRegularFile(file) || !Files.isReadable(file)) {
                return "unreadable";
            }
            return "present";
        }

        private static IllegalStateException explained(Path logFile, RuntimeException failure) {
            return new IllegalStateException(BenchmarkFiles.explain(logFile, failure), failure);
        }
    }
}
