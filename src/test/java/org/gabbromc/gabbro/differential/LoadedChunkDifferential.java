package org.gabbromc.gabbro.differential;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.gabbromc.gabbro.harness.RunChecks;
import org.gabbromc.gabbro.harness.bench.ServerSessions;
import org.gabbromc.gabbro.harness.bench.ServerWorkspaces;
import org.gabbromc.gabbro.harness.differential.Attempt;
import org.gabbromc.gabbro.harness.differential.CaseDefinition;
import org.gabbromc.gabbro.harness.differential.DifferentialRunner;
import org.gabbromc.gabbro.harness.differential.LoadedChunkCases;
import org.gabbromc.gabbro.harness.differential.Observation;
import org.gabbromc.gabbro.harness.differential.ObservationSet;
import org.gabbromc.gabbro.SectionBlockReadPoints;
import org.gabbromc.gabbro.harness.differential.SectionBlockReadCases;
import org.gabbromc.gabbro.harness.differential.Verdict;

/**
 * Runs the loaded-chunk differential cases. Portable cases do not start a server.
 * Server cases reuse {@link ServerSessions} and disposable copies of the prepared fixture.
 */
public final class LoadedChunkDifferential {
    static final String PORT = "35590";

    private final Path project;
    private final Path javaExecutable;
    private final Path upstreamJar;
    private final Path babricZip;
    private final Path gabbroJar;
    private final Path fixtureWorld;
    private final Path reportRoot;
    private final String artifactGabbro;
    private final String artifactOriginal;
    private final String fixtureHash;
    private final Map<Integer, Path> placedWorlds = new LinkedHashMap<>();

    private LoadedChunkDifferential(Map<String, String> arguments) {
        project = Path.of(required(arguments, "project")).toAbsolutePath().normalize();
        javaExecutable = Path.of(required(arguments, "java"));
        upstreamJar = Path.of(required(arguments, "upstream"));
        babricZip = Path.of(required(arguments, "babric"));
        gabbroJar = Path.of(required(arguments, "gabbro"));
        fixtureWorld = Path.of(required(arguments, "fixture")).toAbsolutePath().normalize();
        reportRoot = project.resolve("run/differential").resolve(required(arguments, "report"));
        artifactGabbro = "upstream=" + ServerWorkspaces.sha256(upstreamJar) + " gabbro=" + ServerWorkspaces.sha256(gabbroJar);
        artifactOriginal = "upstream=" + ServerWorkspaces.sha256(upstreamJar) + " gabbro=none";
        fixtureHash = ServerWorkspaces.sha256(fixtureWorld.resolve("level.dat"));
    }

    public static void main(String[] args) {
        try {
            int exit = execute(args);
            System.out.println("Differential " + (exit == 0 ? "passed" : "failed"));
            System.exit(exit);
        } catch (Exception exception) {
            String message = exception.getMessage() == null ? exception.toString() : exception.getMessage();
            System.err.println(message);
            exception.printStackTrace(System.err);
            System.exit(1);
        }
    }

    static int execute(String[] args) throws IOException {
        Map<String, String> arguments = pairs(args);
        String reportId = arguments.get("report");
        if (reportId == null || reportId.isBlank()) {
            reportId = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).format(Instant.now());
        }
        if (!reportId.matches("[A-Za-z0-9._-]{1,80}")) {
            throw new IllegalArgumentException("report id is malformed");
        }
        arguments.put("report", reportId);
        Path report = Path.of(required(arguments, "project")).resolve("run/differential").resolve(reportId);
        Files.createDirectories(report);
        System.out.println("Differential report " + report);
        Verdict coordinates = DifferentialRunner.run(
                LoadedChunkCases.coordinates(), LoadedChunkCases.coordinateSource(), report.resolve("loaded-chunk-coordinates"));
        Verdict bounds = DifferentialRunner.run(
                LoadedChunkCases.bounds(), LoadedChunkCases.boundsSource(), report.resolve("loaded-chunk-bounds"));
        print(coordinates);
        print(bounds);
        LoadedChunkDifferential live = new LoadedChunkDifferential(arguments);
        Verdict probe = DifferentialRunner.run(
                LoadedChunkCases.consistencyProbe(), live::probe, report.resolve("loaded-chunk-consistency"));
        print(probe);
        Verdict block = DifferentialRunner.run(
                LoadedChunkCases.blockState(), live::block, report.resolve("loaded-chunk-block-state"));
        print(block);
        Verdict section = DifferentialRunner.run(
                SectionBlockReadCases.reads(), live::section, report.resolve("section-block-read"));
        print(section);
        return coordinates.status == Verdict.Status.PASSED
                && bounds.status == Verdict.Status.PASSED
                && probe.status == Verdict.Status.PASSED
                && block.status == Verdict.Status.PASSED
                && section.status == Verdict.Status.PASSED
                ? 0
                : 1;
    }

    private Attempt probe(CaseDefinition definition, CaseDefinition.Configuration configuration, int repetition) {
        Path work = reportRoot.resolve("servers/consistency-" + repetition);
        return launch(
                configuration,
                repetition,
                work,
                fixtureWorld,
                LoadedChunkCases.FIXTURE + " " + fixtureHash,
                artifactGabbro,
                true,
                "true",
                List.of(),
                List.of(LoadedChunkCases.PROBE_LINE),
                "consistency probe on a fixture copy",
                log -> {
                    if (!log.contains(LoadedChunkCases.PROBE_CLEAR)) {
                        return null;
                    }
                    return ObservationSet.of(LoadedChunkCases.probeObservations());
                });
    }

    private Attempt section(CaseDefinition definition, CaseDefinition.Configuration configuration, int repetition) {
        Path work = reportRoot.resolve("servers/section-" + configuration.id + "-" + repetition);
        String fixtureIdentity = LoadedChunkCases.FIXTURE + " " + fixtureHash;
        String inputs = "section block read on a fixture copy";
        try {
            prepare(work, fixtureWorld, true);
            ServerSessions.Result result = ServerSessions.run(
                    work,
                    command(true, configuration.serverProperties),
                    List.of(),
                    List.of("GABBRO_SECTION_BLOCK_READ key=" + SectionBlockReadPoints.SPAWN_CHUNK_KEY));
            if (result.exitCode != 0) {
                return stop(Attempt.Execution.FAILED, configuration, repetition, artifactGabbro, fixtureIdentity, inputs,
                        "exit " + result.exitCode + " log " + result.logFile);
            }
            if (!result.logText.contains("Done (") || !result.logText.contains("Saving chunks")) {
                return stop(Attempt.Execution.INCOMPLETE, configuration, repetition, artifactGabbro, fixtureIdentity, inputs,
                        "server finished without a ready save log " + result.logFile);
            }
            if (!"false".equals(RunChecks.effectiveLoadedChunkLookup(result.logText))) {
                return stop(Attempt.Execution.FAILED, configuration, repetition, artifactGabbro, fixtureIdentity, inputs,
                        "loaded-chunk lookup was not left off");
            }
            ObservationSet observations = sectionObservations(result.logText, configuration.optimization);
            if (observations == null) {
                return stop(Attempt.Execution.INCOMPLETE, configuration, repetition, artifactGabbro, fixtureIdentity, inputs,
                        "section block read log is missing at " + result.logFile);
            }
            return Attempt.completed(
                    configuration.id,
                    repetition,
                    observations,
                    artifactGabbro,
                    fixtureIdentity,
                    configuration.optimization,
                    configuration.optimization,
                    inputs);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return stop(Attempt.Execution.FAILED, configuration, repetition, artifactGabbro, fixtureIdentity, inputs, "interrupted");
        } catch (RuntimeException exception) {
            String message = exception.getMessage() == null ? exception.toString() : exception.getMessage();
            return stop(Attempt.Execution.FAILED, configuration, repetition, artifactGabbro, fixtureIdentity, inputs, message);
        }
    }

    private static ObservationSet sectionObservations(String log, String requested) {
        String marker = "GABBRO_OPTIMIZATION id=section-block-read enabled=";
        int at = log.indexOf(marker);
        if (at < 0 || !log.startsWith(requested, at + marker.length())) {
            throw new IllegalStateException("section-block-read flag was not " + requested);
        }
        boolean enabled = "true".equals(requested);
        boolean applied = log.contains("GABBRO_OPTIMIZATION id=section-block-read applied=true");
        if (enabled != applied) {
            throw new IllegalStateException("section-block-read applied=" + applied + " does not match enabled=" + requested);
        }
        if (enabled) {
            int bytecode = log.indexOf("GABBRO_SECTION_BLOCK_READ bytecode=");
            if (bytecode < 0) {
                throw new IllegalStateException("transformed getBlockId bytecode was not logged");
            }
            int end = log.indexOf('\n', bytecode);
            String shape = end < 0 ? log.substring(bytecode) : log.substring(bytecode, end);
            if (shape.contains("NEW ") || shape.contains("CallbackInfo") || shape.contains("valueOf")) {
                throw new IllegalStateException("transformed getBlockId still allocates: " + shape);
            }
        }
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("GABBRO_SECTION_BLOCK_READ key=(\\S+) id=(\\S+)")
                .matcher(log);
        while (matcher.find()) {
            values.put(matcher.group(1), matcher.group(2));
        }
        java.util.List<Observation> observations = new java.util.ArrayList<>();
        for (String compared : SectionBlockReadPoints.compared()) {
            String key = compared.substring("scenario ".length());
            String value = values.get(key);
            if (value == null) {
                return null;
            }
            observations.add(Observation.of(Observation.Kind.SCENARIO, Observation.Scope.CROSS_PROCESS, key, value));
        }
        return ObservationSet.of(observations);
    }

    private Attempt block(CaseDefinition definition, CaseDefinition.Configuration configuration, int repetition) {
        boolean producer = "gabbro-on".equals(configuration.id);
        boolean original = "original-bta".equals(configuration.id);
        Path source = producer ? fixtureWorld : placedWorlds.get(repetition);
        if (source == null) {
            return Attempt.stopped(
                    Attempt.Execution.FAILED,
                    configuration.id,
                    repetition,
                    original ? artifactOriginal : artifactGabbro,
                    LoadedChunkCases.FIXTURE,
                    configuration.optimization,
                    "load saved world",
                    "gabbro-on repetition " + repetition + " did not save a world");
        }
        SavedBlock before = null;
        if (producer) {
            try {
                before = SavedBlock.read(
                        fixtureWorld, LoadedChunkCases.BLOCK_X, LoadedChunkCases.BLOCK_Y, LoadedChunkCases.BLOCK_Z);
            } catch (RuntimeException exception) {
                return failedBlock(configuration, repetition, artifactGabbro, LoadedChunkCases.FIXTURE + " " + fixtureHash,
                        "read fixture block", exception.getMessage());
            }
            if (!LoadedChunkCases.blockChanged(
                    before.id,
                    before.metadata,
                    Integer.parseInt(LoadedChunkCases.BLOCK_ID),
                    Integer.parseInt(LoadedChunkCases.BLOCK_METADATA))) {
                return failedBlock(
                        configuration,
                        repetition,
                        artifactGabbro,
                        LoadedChunkCases.FIXTURE + " " + fixtureHash,
                        "read fixture block",
                        "fixture block " + before.id + " metadata " + before.metadata + " is already the placed state");
            }
        }
        String fixtureIdentity = producer
                ? LoadedChunkCases.FIXTURE + " " + fixtureHash
                : "saved-by-gabbro-on-" + repetition + " " + ServerWorkspaces.sha256(source.resolve("level.dat"));
        Path work = reportRoot.resolve("servers/" + configuration.id + "-" + repetition);
        List<String> lines = producer ? List.of(LoadedChunkCases.SETBLOCK) : List.of();
        List<String> markers = producer ? List.of(LoadedChunkCases.SETBLOCK_MARKER) : List.of();
        String requested = original ? "unavailable" : configuration.optimization;
        String inputs = producer
                ? "before-id=" + before.id + " before-metadata=" + before.metadata + " " + LoadedChunkCases.SETBLOCK
                : "load " + fixtureIdentity;
        Attempt attempt = launch(
                configuration,
                repetition,
                work,
                source,
                fixtureIdentity,
                original ? artifactOriginal : artifactGabbro,
                !original,
                requested,
                lines,
                markers,
                inputs,
                log -> blockObservations(work.resolve("baseline")));
        if (producer && attempt.execution == Attempt.Execution.COMPLETED) {
            SavedBlock after;
            try {
                after = SavedBlock.read(
                        work.resolve("baseline"), LoadedChunkCases.BLOCK_X, LoadedChunkCases.BLOCK_Y, LoadedChunkCases.BLOCK_Z);
            } catch (RuntimeException exception) {
                return failedBlock(configuration, repetition, artifactGabbro, fixtureIdentity, inputs, exception.getMessage());
            }
            if (!LoadedChunkCases.blockChanged(before.id, before.metadata, after.id, after.metadata)) {
                return failedBlock(
                        configuration,
                        repetition,
                        artifactGabbro,
                        fixtureIdentity,
                        inputs,
                        "placement left block " + after.id + " metadata " + after.metadata);
            }
            placedWorlds.put(repetition, work.resolve("baseline"));
        }
        return attempt;
    }

    private static Attempt failedBlock(
            CaseDefinition.Configuration configuration,
            int repetition,
            String artifact,
            String fixtureIdentity,
            String inputs,
            String detail) {
        String message = detail == null || detail.isBlank() ? "block placement failed" : detail;
        return Attempt.stopped(
                Attempt.Execution.FAILED, configuration.id, repetition, artifact, fixtureIdentity,
                configuration.optimization, inputs, message);
    }

    private Attempt launch(
            CaseDefinition.Configuration configuration,
            int repetition,
            Path work,
            Path world,
            String fixtureIdentity,
            String artifact,
            boolean gabbro,
            String requestedOptimization,
            List<String> lines,
            List<String> markers,
            String inputs,
            LogReader reader) {
        try {
            prepare(work, world, gabbro);
            List<String> command = command(gabbro, configuration.serverProperties);
            ServerSessions.Result result = ServerSessions.run(work, command, lines, markers);
            if (result.exitCode != 0) {
                return stop(Attempt.Execution.FAILED, configuration, repetition, artifact, fixtureIdentity, inputs,
                        "exit " + result.exitCode + " log " + result.logFile);
            }
            if (!result.logText.contains("Done (") || !result.logText.contains("Saving chunks")) {
                return stop(Attempt.Execution.INCOMPLETE, configuration, repetition, artifact, fixtureIdentity, inputs,
                        "server finished without a ready save log " + result.logFile);
            }
            String effective = "unavailable";
            if (gabbro) {
                try {
                    effective = RunChecks.effectiveLoadedChunkLookup(result.logText);
                } catch (RuntimeException exception) {
                    return stop(Attempt.Execution.FAILED, configuration, repetition, artifact, fixtureIdentity, inputs,
                            exception.getMessage() + " log " + result.logFile);
                }
                if (!effective.equals(requestedOptimization)) {
                    return stop(Attempt.Execution.FAILED, configuration, repetition, artifact, fixtureIdentity, inputs,
                            "effective optimization " + effective + " does not match " + requestedOptimization);
                }
            }
            ObservationSet observations = reader.read(result.logText);
            if (observations == null) {
                return stop(Attempt.Execution.INCOMPLETE, configuration, repetition, artifact, fixtureIdentity, inputs,
                        "required log observation is missing at " + result.logFile);
            }
            return Attempt.completed(
                    configuration.id,
                    repetition,
                    observations,
                    artifact,
                    fixtureIdentity,
                    configuration.optimization,
                    effective,
                    inputs);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return stop(Attempt.Execution.FAILED, configuration, repetition, artifact, fixtureIdentity, inputs, "interrupted");
        } catch (RuntimeException exception) {
            String message = exception.getMessage() == null ? exception.toString() : exception.getMessage();
            return stop(Attempt.Execution.FAILED, configuration, repetition, artifact, fixtureIdentity, inputs, message);
        }
    }

    private static ObservationSet blockObservations(Path world) {
        SavedBlock block = SavedBlock.read(world, LoadedChunkCases.BLOCK_X, LoadedChunkCases.BLOCK_Y, LoadedChunkCases.BLOCK_Z);
        return ObservationSet.of(List.of(
                Observation.of(
                        Observation.Kind.BLOCK_ID,
                        Observation.Scope.CROSS_PROCESS,
                        "block.-9.140.48",
                        Integer.toString(block.id)),
                Observation.of(
                        Observation.Kind.BLOCK_METADATA,
                        Observation.Scope.CROSS_PROCESS,
                        "block.-9.140.48",
                        Integer.toString(block.metadata)),
                Observation.of(
                        Observation.Kind.PERSISTENCE,
                        Observation.Scope.CROSS_PROCESS,
                        "block.-9.140.48",
                        "saved")));
    }

    private void prepare(Path work, Path world, boolean gabbro) {
        if (Files.exists(work)) {
            throw new IllegalStateException("refusing to replace " + work);
        }
        try {
            Files.createDirectories(work);
        } catch (IOException exception) {
            throw new IllegalStateException("could not create " + work);
        }
        if (gabbro) {
            ServerWorkspaces.extractRuntime(babricZip, work);
            try {
                Files.copy(upstreamJar, work.resolve("server.jar"));
                Files.createDirectories(work.resolve("mods"));
                Files.copy(gabbroJar, work.resolve("mods").resolve("gabbro.jar"));
            } catch (IOException exception) {
                throw new IllegalStateException("could not install the server runtime in " + work);
            }
        }
        ServerWorkspaces.writeServerProperties(work, PORT);
        ServerWorkspaces.copyWorld(world, work.resolve("baseline"));
    }

    private List<String> command(boolean gabbro, String properties) {
        List<String> command = new ArrayList<>();
        command.add(javaExecutable.toString());
        command.add("-XX:+UnlockDiagnosticVMOptions");
        command.add("-XX:-UseBASE64Intrinsics");
        command.add("-Xms512M");
        command.add("-Xmx1G");
        if (!properties.isEmpty()) {
            for (String property : properties.split(",", -1)) {
                command.add("-D" + property);
            }
        }
        command.add("-jar");
        if (gabbro) {
            command.add("fabric-server-launch.jar");
            command.add("nogui");
        } else {
            command.add(upstreamJar.toString());
            command.add("--nogui");
        }
        command.add("--offline");
        command.add("--world");
        command.add("baseline");
        command.add("--port");
        command.add(PORT);
        return command;
    }

    private static Attempt stop(
            Attempt.Execution execution,
            CaseDefinition.Configuration configuration,
            int repetition,
            String artifact,
            String fixtureIdentity,
            String inputs,
            String detail) {
        return Attempt.stopped(execution, configuration.id, repetition, artifact, fixtureIdentity, configuration.optimization, inputs, detail);
    }

    private static void print(Verdict verdict) {
        System.out.println("case status=" + verdict.status.name().toLowerCase().replace('_', '-') + " detail=" + verdict.detail);
    }

    private static Map<String, String> pairs(String[] args) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int index = 0; index < args.length; index += 2) {
            if (index + 1 >= args.length || !args[index].startsWith("--")) {
                throw new IllegalArgumentException("differential arguments are --name value pairs");
            }
            values.put(args[index].substring(2), args[index + 1]);
        }
        return values;
    }

    private static String required(Map<String, String> arguments, String name) {
        String value = arguments.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("missing --" + name);
        }
        return value;
    }

    @FunctionalInterface
    private interface LogReader {
        ObservationSet read(String log);
    }
}
