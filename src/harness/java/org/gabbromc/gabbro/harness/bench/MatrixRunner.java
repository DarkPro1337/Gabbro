package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.gabbromc.gabbro.harness.SessionPaths;

/**
 * Runs an ordered paired matrix by calling the existing single-session client benchmark.
 * One matrix holds {@code run/benchmarks/benchmark.lock} for its whole lifetime.
 * It does not acquire that lock a second time, and it does not start a second session format.
 */
public final class MatrixRunner {
    private static final Pattern MATRIX_ID = Pattern.compile("[0-9]{8}T[0-9]{9}Z-[0-9a-f]{8}");
    static final SessionExecutor LIVE = new SessionExecutor() {
        @Override
        public ClientBenchmark.Allocation allocate(ClientBenchmark.Options options, ClientBenchmark.SessionAllocated listener)
                throws Exception {
            return ClientBenchmark.allocate(options, listener);
        }

        @Override
        public int run(ClientBenchmark.Options options, ClientBenchmark.Allocation allocation) throws Exception {
            return ClientBenchmark.runAllocated(options, allocation);
        }
    };

    private MatrixRunner() {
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
        Map<String, String> values = pairs(args);
        rejectOverrides(values);
        Path projectDir = Path.of(required(values, "project-dir"));
        Path specFile = supplied(values, "matrix") ? resolveProject(projectDir, required(values, "matrix-raw")) : null;
        String continueId = supplied(values, "matrix-id") ? required(values, "matrix-id-raw") : null;
        if (specFile == null && continueId == null) {
            throw new IllegalArgumentException(
                    "Set gabbro.bench.matrix to a specification file, or gabbro.bench.matrixId to continue one.");
        }
        String suppliedText = specFile == null ? null : Files.readString(specFile, StandardCharsets.UTF_8);
        if (suppliedText != null) {
            MatrixSpecification.parse(suppliedText);
        }
        String identityText = suppliedText;
        if (identityText == null) {
            requireMatrixId(continueId);
            Path stored = projectDir.resolve("run/benchmarks/matrices").resolve(continueId).resolve("specification.matrix");
            if (!Files.isRegularFile(stored)) {
                throw new IllegalStateException(missingMatrix(continueId));
            }
            identityText = Files.readString(stored, StandardCharsets.UTF_8);
        }
        MatrixSpecification spec = MatrixSpecification.parse(identityText);
        String resolvedBackend = resolveBackend(values, spec);
        ClientBenchmark.Options options = ClientBenchmark.Options.parse(withBackend(args, resolvedBackend));
        if (!resolvedBackend.equals(options.backend)) {
            throw new IllegalStateException("Resolved backend " + resolvedBackend + " was not applied");
        }
        if (options.headless()) {
            HeadlessNativeMaps.requireSupportedPlatform();
        }
        Path lockPath = options.projectDir.resolve("run/benchmarks/benchmark.lock");
        BenchmarkLock lock = BenchmarkLock.acquire(lockPath);
        boolean handedOff = false;
        try {
            if (options.headless()) {
                HeadlessLibraries.prepareGameJar(
                        options.projectDir,
                        options.projectDir.resolve("upstream/jars/minecraft.b1.7.3.client.jar"),
                        options.clientJar);
            }
            ExecutionIdentity identity = ExecutionIdentity.capture(options, spec, identityText);
            handedOff = true;
            Outcome outcome = run(options, suppliedText, continueId, LIVE, identity, lock);
            System.out.println("Matrix " + outcome.status + " " + outcome.matrixId + " " + outcome.directory);
            return "completed".equals(outcome.status) ? 0 : 1;
        } finally {
            if (!handedOff) {
                lock.close();
            }
        }
    }

    /**
     * Validates the specification before the lock and before any server or client process.
     * {@code specificationText} is the caller-supplied file. Continuation loads the stored text when it is null.
     */
    static Outcome run(
            ClientBenchmark.Options options,
            String specificationText,
            String continueId,
            SessionExecutor executor,
            ExecutionIdentity identity) throws Exception {
        return run(options, specificationText, continueId, executor, identity, null);
    }

    static Outcome run(
            ClientBenchmark.Options options,
            String specificationText,
            String continueId,
            SessionExecutor executor,
            ExecutionIdentity identity,
            BenchmarkLock heldLock) throws Exception {
        if (identity == null || executor == null) {
            throw new IllegalArgumentException("matrix identity and session executor are required");
        }
        Path lockPath = options.projectDir.resolve("run/benchmarks/benchmark.lock");
        BenchmarkLock lock = heldLock == null ? BenchmarkLock.acquire(lockPath) : heldLock;
        boolean release = true;
        ClientBenchmark.Allocation current = null;
        try {
            identity.requireProven(continueId == null ? "start" : "continue");
            String text = specificationText;
            Path existing = null;
            if (continueId != null) {
                requireMatrixId(continueId);
                existing = matrixDir(options, continueId);
                if (!Files.isDirectory(existing)) {
                    throw new IllegalStateException(missingMatrix(continueId));
                }
                String stored = Files.readString(existing.resolve("specification.matrix"), StandardCharsets.UTF_8);
                if (text != null && !text.equals(stored)) {
                    throw new IllegalStateException(
                            "Refusing to continue matrix "
                                    + continueId
                                    + ". The supplied specification does not match the stored specification. "
                                    + "Continuation keeps the original cells and pairs. Start a new matrix to change them. "
                                    + "No server or client was launched.");
                }
                text = stored;
                ExecutionIdentity storedIdentity = ExecutionIdentity.parse(
                        Files.readString(existing.resolve("identity.properties"), StandardCharsets.UTF_8));
                identity.requireSame(continueId, storedIdentity);
            }
            MatrixSpecification spec = MatrixSpecification.parse(text);
            options = applyBackend(options, spec);
            System.out.println("Benchmark lock acquired " + lockPath);
            Path directory;
            String matrixId;
            if (continueId == null) {
                matrixId = ClientBenchmark.newId(Instant.now());
                directory = matrixDir(options, matrixId);
                SessionPaths.createFresh(directory.toString());
                Files.writeString(directory.resolve("specification.matrix"), text, StandardCharsets.UTF_8);
                writeAtomic(directory.resolve("identity.properties"), identity.text());
                writeAtomic(directory.resolve("plan.properties"), MatrixSpecification.plan(spec, options.backend));
                writeAtomic(directory.resolve("state.properties"), state(matrixId, "running", 0, spec));
                log(directory, "started matrix " + matrixId);
            } else {
                matrixId = continueId;
                directory = existing;
                ExecutionIdentity storedIdentity = ExecutionIdentity.parse(
                        Files.readString(directory.resolve("identity.properties"), StandardCharsets.UTF_8));
                identity.requireSame(matrixId, storedIdentity);
                log(directory, "continuing matrix " + matrixId);
            }
            List<MatrixEvidence.Observation> observations = new ArrayList<>();
            for (String cellId : spec.order) {
                AllocationRef ref = new AllocationRef();
                try {
                    observations.add(cell(directory, spec, cellId, options, executor, identity, ref));
                } finally {
                    current = ref.allocation;
                    if (current != null) {
                        ClientBenchmark.release(current);
                        ref.allocation = null;
                        current = null;
                    }
                }
            }
            List<MatrixEvidence.PairResult> pairs = MatrixEvidence.pairs(spec, byCell(observations));
            writeAtomic(directory.resolve("cells.tsv"), MatrixEvidence.cellsTable(observations));
            writeAtomic(directory.resolve("pairs.tsv"), MatrixEvidence.pairsTable(pairs));
            writeAtomic(directory.resolve("summary.properties"), MatrixEvidence.summary(pairs, spec.crossArtifact()));
            boolean complete = observations.stream().allMatch(observation -> observation.accepted)
                    && pairs.stream().allMatch(pair -> "comparable".equals(pair.status));
            String status = complete ? "completed" : "incomplete";
            writeAtomic(directory.resolve("state.properties"), state(matrixId, status, acceptedCount(observations), spec));
            log(directory, "matrix " + status);
            return new Outcome(matrixId, directory, status);
        } catch (Exception failure) {
            if (ServerLaunch.serverRunning()) {
                release = false;
            }
            throw failure;
        } finally {
            try {
                if (current != null) {
                    ClientBenchmark.release(current);
                }
            } catch (RuntimeException stopFailure) {
                release = false;
                throw stopFailure;
            } finally {
                if (release && !ServerLaunch.serverRunning() && !ClientBenchmark.clientAlive(current)) {
                    lock.close();
                }
            }
        }
    }

    private static MatrixEvidence.Observation cell(
            Path directory,
            MatrixSpecification spec,
            String cellId,
            ClientBenchmark.Options options,
            SessionExecutor executor,
            ExecutionIdentity identity,
            AllocationRef ref) throws Exception {
        MatrixSpecification.Cell cell = spec.cells.get(cellId);
        Attempt latest = latest(directory, cellId);
        if (latest != null && latest.accepted) {
            if (!Files.isDirectory(latest.sessionDir)) {
                throw new IllegalStateException(
                        "Refusing to continue. Accepted cell "
                                + cellId
                                + " session "
                                + latest.sessionId
                                + " is missing at "
                                + latest.sessionDir
                                + ". The runner will not invent that evidence and will not rerun an accepted cell.");
            }
            MatrixEvidence.Observation again = MatrixEvidence.judge(
                    latest.sessionDir, latest.sessionId, latest.number, spec, cell, identity);
            if (!again.accepted) {
                throw new IllegalStateException(
                        "Refusing to continue. Accepted cell "
                                + cellId
                                + " no longer meets acceptance ("
                                + again.reason
                                + "). The runner will not rerun it or replace its result.");
            }
            log(directory, "skip accepted cell " + cellId + " session " + latest.sessionId);
            return again;
        }
        if (latest != null && !latest.hasResult) {
            MatrixEvidence.Observation reconciled = MatrixEvidence.judge(
                    latest.sessionDir, latest.sessionId, latest.number, spec, cell, identity);
            writeResult(directory, reconciled);
            log(directory, "reconciled cell " + cellId + " session " + latest.sessionId + " " + reconciled.reason);
            if (reconciled.accepted) {
                return reconciled;
            }
            latest = latest(directory, cellId);
        }
        return launch(directory, spec, cell, latest == null ? 1 : latest.number + 1, options, executor, identity, ref);
    }

    private static MatrixEvidence.Observation launch(
            Path directory,
            MatrixSpecification spec,
            MatrixSpecification.Cell cell,
            int attempt,
            ClientBenchmark.Options options,
            SessionExecutor executor,
            ExecutionIdentity identity,
            AllocationRef ref) throws Exception {
        MatrixSpecification.Configuration configuration = spec.configurations.get(cell.configurationId);
        MatrixSpecification.Resolved selected = MatrixSpecification.ArtifactReference.resolve(
                configuration, options.projectDir, options.gabbroJar);
        ClientBenchmark.Options cellOptions = options.forCell(
                cell.workload, spec.warmupSeconds, spec.measureSeconds, spec.jfr, configuration.serverProperties)
                .withServerArtifact(selected.path, selected.reference, selected.revision, selected.sha256);
        String[] sessionId = new String[1];
        Path[] sessionDir = new Path[1];
        try {
            ref.allocation = executor.allocate(cellOptions, (id, dir) -> {
                sessionId[0] = id;
                sessionDir[0] = dir;
                if (!dir.getFileName().toString().equals(id)) {
                    throw new IllegalStateException("allocated session directory does not match session " + id);
                }
                writeAssociation(directory, cell, configuration, selected, attempt, id, dir);
                log(directory, "allocated cell " + cell.id + " attempt " + attempt + " session " + id);
            });
            executor.run(cellOptions, ref.allocation);
            MatrixEvidence.Observation judged = MatrixEvidence.judge(
                    ref.allocation.sessionDir, ref.allocation.sessionId, attempt, spec, cell, identity);
            writeResult(directory, judged);
            log(directory, "finished cell " + cell.id + " session " + judged.sessionId + " " + judged.reason);
            return judged;
        } catch (Exception failure) {
            if (ref.allocation != null) {
                try {
                    ClientBenchmark.mark(ref.allocation.sessionDir, "failed");
                } catch (RuntimeException ignored) {
                    // The session status is best-effort after a launch failure.
                }
            }
            if (sessionId[0] != null) {
                MatrixEvidence.Observation judged = MatrixEvidence.judge(
                        sessionDir[0], sessionId[0], attempt, spec, cell, identity);
                if (judged.accepted) {
                    judged = new MatrixEvidence.Observation(
                            judged.cellId,
                            attempt,
                            judged.sessionId,
                            false,
                            "launch",
                            judged.sessionStatus,
                            judged.workload,
                            judged.configurationId,
                            judged.jfr,
                            judged.warmupSeconds,
                            judged.measureSeconds,
                            judged.gabbroJarSha256,
                            judged.fixtureHash,
                            judged.backend,
                            judged.metrics);
                }
                writeResult(directory, judged);
                if (ServerLaunch.serverRunning()) {
                    throw failure;
                }
                return judged;
            }
            throw failure;
        }
    }

    private static Attempt latest(Path directory, String cellId) {
        Path cellDir = directory.resolve("cells").resolve(cellId);
        if (!Files.isDirectory(cellDir)) {
            return null;
        }
        List<Integer> numbers = new ArrayList<>();
        try (var listing = Files.list(cellDir)) {
            listing.filter(path -> path.getFileName().toString().matches("attempt-[0-9]+\\.association\\.properties"))
                    .forEach(path -> numbers.add(attemptNumber(path.getFileName().toString())));
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read attempts for cell " + cellId);
        }
        numbers.sort(Comparator.naturalOrder());
        for (int index = 0; index < numbers.size(); index++) {
            if (numbers.get(index) != index + 1) {
                throw new IllegalStateException(
                        "Cell " + cellId + " is missing attempt " + (index + 1) + ". The runner will not invent it.");
            }
        }
        if (numbers.isEmpty()) {
            return null;
        }
        int latest = numbers.get(numbers.size() - 1);
        for (int number = 1; number < latest; number++) {
            if (!Files.isRegularFile(resultFile(cellDir, number))) {
                throw new IllegalStateException(
                        "Cell " + cellId + " attempt " + number + " has no result. The runner will not guess that attempt.");
            }
        }
        Map<String, String> association = properties(associationFile(cellDir, latest));
        String sessionId = association.get("session");
        Path sessionDir = Path.of(association.getOrDefault("sessionDir", ""));
        if (sessionId == null || !sessionDir.getFileName().toString().equals(sessionId)) {
            throw new IllegalStateException("Cell " + cellId + " association does not name its session directory.");
        }
        boolean hasResult = Files.isRegularFile(resultFile(cellDir, latest));
        boolean accepted = false;
        if (hasResult) {
            Map<String, String> result = properties(resultFile(cellDir, latest));
            accepted = "accepted".equals(result.get("acceptance")) && sessionId.equals(result.get("session"));
            if (!sessionId.equals(result.get("session"))) {
                throw new IllegalStateException(
                        "Cell " + cellId + " result does not match association session " + sessionId + ".");
            }
        }
        return new Attempt(latest, sessionId, sessionDir, hasResult, accepted);
    }

    private static void writeAssociation(
            Path directory,
            MatrixSpecification.Cell cell,
            MatrixSpecification.Configuration configuration,
            MatrixSpecification.Resolved selected,
            int attempt,
            String sessionId,
            Path sessionDir) {
        Path file = associationFile(directory.resolve("cells").resolve(cell.id), attempt);
        if (Files.exists(file)) {
            throw new IllegalStateException("Refusing to replace cell association " + file);
        }
        String text = "cell=" + cell.id + "\n"
                + "attempt=" + attempt + "\n"
                + "session=" + sessionId + "\n"
                + "sessionDir=" + sessionDir.toAbsolutePath() + "\n"
                + "status=allocated\n"
                + "configuration=" + cell.configurationId + "\n"
                + "workload=" + cell.workload + "\n"
                + "artifact=" + configuration.artifact + "\n"
                + "artifactSha256=" + selected.sha256 + "\n"
                + "artifactRevision=" + selected.revision + "\n"
                + "artifactPath=" + selected.path.toAbsolutePath() + "\n"
                + "serverProperties=" + (configuration.serverProperties.isEmpty() ? "none" : configuration.serverProperties) + "\n";
        writeAtomic(file, text);
    }

    private static void writeResult(Path directory, MatrixEvidence.Observation observation) {
        Path file = resultFile(directory.resolve("cells").resolve(observation.cellId), observation.attempt);
        String text = "cell=" + observation.cellId + "\n"
                + "attempt=" + observation.attempt + "\n"
                + "session=" + observation.sessionId + "\n"
                + "acceptance=" + (observation.accepted ? "accepted" : "rejected") + "\n"
                + "reason=" + observation.reason + "\n"
                + "sessionStatus=" + observation.sessionStatus + "\n";
        writeAtomic(file, text);
    }

    private static Path associationFile(Path cellDir, int attempt) {
        return cellDir.resolve("attempt-" + attempt + ".association.properties");
    }

    private static Path resultFile(Path cellDir, int attempt) {
        return cellDir.resolve("attempt-" + attempt + ".result.properties");
    }

    private static int attemptNumber(String name) {
        String digits = name.substring("attempt-".length(), name.indexOf('.'));
        return Integer.parseInt(digits);
    }

    private static Map<String, MatrixEvidence.Observation> byCell(List<MatrixEvidence.Observation> observations) {
        Map<String, MatrixEvidence.Observation> values = new LinkedHashMap<>();
        for (MatrixEvidence.Observation observation : observations) {
            values.put(observation.cellId, observation);
        }
        return values;
    }

    private static int acceptedCount(List<MatrixEvidence.Observation> observations) {
        int count = 0;
        for (MatrixEvidence.Observation observation : observations) {
            if (observation.accepted) {
                count++;
            }
        }
        return count;
    }

    private static String state(String matrixId, String status, int accepted, MatrixSpecification spec) {
        return "matrixId=" + matrixId + "\n"
                + "status=" + status + "\n"
                + "cells=" + spec.cells.size() + "\n"
                + "acceptedCells=" + accepted + "\n"
                + "pairs=" + spec.pairs.size() + "\n";
    }

    private static Path matrixDir(ClientBenchmark.Options options, String matrixId) {
        requireMatrixId(matrixId);
        return options.projectDir.resolve("run").resolve("benchmarks").resolve("matrices").resolve(matrixId);
    }

    private static void requireMatrixId(String matrixId) {
        if (matrixId == null || !MATRIX_ID.matcher(matrixId).matches()) {
            throw new IllegalArgumentException(
                    "matrix id must be a session-style id such as 20261214T120000000Z-0123abcd");
        }
    }

    private static String missingMatrix(String matrixId) {
        return "Matrix "
                + matrixId
                + " has no directory under run/benchmarks/matrices. "
                + "Continuation does not create a matrix and does not search for the newest directory.";
    }

    static void writeAtomic(Path target, String text) {
        try {
            Path parent = target.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temporary = parent.resolve(target.getFileName().toString() + ".tmp");
            Files.writeString(temporary, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Could not write " + target);
        }
    }

    private static void log(Path directory, String message) {
        System.out.println(message);
        System.out.flush();
        try {
            Files.writeString(
                    directory.resolve("matrix.log"),
                    message + "\n",
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not write matrix log");
        }
    }

    private static Map<String, String> properties(Path file) {
        Map<String, String> values = new LinkedHashMap<>();
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            for (String line : text.split("\\R")) {
                int split = line.indexOf('=');
                if (split > 0) {
                    values.put(line.substring(0, split), line.substring(split + 1));
                }
            }
            return values;
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read " + file);
        }
    }

    private static void rejectOverrides(Map<String, String> values) {
        for (String name : List.of("workload", "warmup", "measure", "runs", "jfr", "server-properties")) {
            if ("yes".equals(values.get(name + "-supplied"))) {
                throw new IllegalArgumentException(
                        "clientBenchmarkMatrix reads "
                                + name
                                + " from the matrix specification. Remove gabbro.bench."
                                + name.replace("-", ""));
            }
        }
    }

    private static boolean supplied(Map<String, String> values, String name) {
        return "yes".equals(values.get(name + "-supplied"));
    }

    private static String required(Map<String, String> values, String name) {
        String value = values.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
        return value;
    }

    static String resolveBackend(Map<String, String> values, MatrixSpecification spec) {
        boolean requested = supplied(values, "backend");
        String gradleBackend = requested ? required(values, "backend-raw") : null;
        if (gradleBackend != null && !"prism".equals(gradleBackend) && !"headless".equals(gradleBackend)) {
            throw new IllegalArgumentException("backend must be prism or headless");
        }
        if (spec.backendDeclared && requested && !spec.backend.equals(gradleBackend)) {
            throw new IllegalArgumentException(
                    "Matrix backend "
                            + spec.backend
                            + " does not match gabbro.bench.backend="
                            + gradleBackend
                            + ". No server or client was launched.");
        }
        if (spec.backendDeclared) {
            return spec.backend;
        }
        return gradleBackend == null ? "prism" : gradleBackend;
    }

    static ClientBenchmark.Options applyBackend(ClientBenchmark.Options options, MatrixSpecification spec) {
        if (!spec.backendDeclared) {
            return options;
        }
        if (spec.backend.equals(options.backend)) {
            return options;
        }
        return options.withBackend(spec.backend);
    }

    private static String[] withBackend(String[] args, String backend) {
        List<String> rewritten = new ArrayList<>();
        boolean replacedRaw = false;
        boolean replacedSupplied = false;
        for (int index = 0; index < args.length; index += 2) {
            String name = args[index];
            String value = args[index + 1];
            if ("--backend-raw".equals(name)) {
                rewritten.add(name);
                rewritten.add(backend);
                replacedRaw = true;
            } else if ("--backend-supplied".equals(name)) {
                rewritten.add(name);
                rewritten.add("yes");
                replacedSupplied = true;
            } else {
                rewritten.add(name);
                rewritten.add(value);
            }
        }
        if (!replacedRaw) {
            rewritten.add("--backend-raw");
            rewritten.add(backend);
        }
        if (!replacedSupplied) {
            rewritten.add("--backend-supplied");
            rewritten.add("yes");
        }
        return rewritten.toArray(String[]::new);
    }

    private static Path resolveProject(Path projectDir, String raw) {
        Path path = Path.of(raw);
        return path.isAbsolute() ? path : projectDir.resolve(path);
    }

    private static Path resolve(ClientBenchmark.Options options, String raw) {
        Path path = Path.of(raw);
        return path.isAbsolute() ? path : options.projectDir.resolve(path);
    }

    private static Map<String, String> pairs(String[] args) {
        if (args == null || args.length % 2 != 0) {
            throw new IllegalArgumentException("matrix arguments must be --name value pairs");
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (int index = 0; index < args.length; index += 2) {
            String name = args[index];
            if (name == null || !name.startsWith("--") || name.length() < 3) {
                throw new IllegalArgumentException("Unexpected matrix argument " + name);
            }
            values.put(name.substring(2), args[index + 1]);
        }
        return values;
    }

    interface SessionExecutor {
        ClientBenchmark.Allocation allocate(ClientBenchmark.Options options, ClientBenchmark.SessionAllocated listener)
                throws Exception;

        int run(ClientBenchmark.Options options, ClientBenchmark.Allocation allocation) throws Exception;
    }

    static final class Outcome {
        final String matrixId;
        final Path directory;
        final String status;

        Outcome(String matrixId, Path directory, String status) {
            this.matrixId = matrixId;
            this.directory = directory;
            this.status = status;
        }
    }

    private static final class AllocationRef {
        private ClientBenchmark.Allocation allocation;
    }

    private static final class Attempt {
        final int number;
        final String sessionId;
        final Path sessionDir;
        final boolean hasResult;
        final boolean accepted;

        Attempt(int number, String sessionId, Path sessionDir, boolean hasResult, boolean accepted) {
            this.number = number;
            this.sessionId = sessionId;
            this.sessionDir = sessionDir;
            this.hasResult = hasResult;
            this.accepted = accepted;
        }
    }
}

final class ExecutionIdentity {
    static final List<String> KEYS = List.of(
            "gitRevision",
            "gitDirty",
            "gitPorcelainSha256",
            "gabbroJarSha256",
            "artifactPlan",
            "testkitJarSha256",
            "upstreamJarSha256",
            "babricZipSha256",
            "clientJarSha256",
            "minecraftJarSha256",
            "gameJarSha256",
            "fixture",
            "fixtureLevelDatSha256",
            "serverJavaVersion",
            "clientJavaVersion",
            "serverJvmArguments",
            "specSha256",
            "warmupSeconds",
            "measureSeconds",
            "jfr",
            "backend",
            "windowWidth",
            "windowHeight",
            "fpsLimit",
            "comparisonMode");

    private final Map<String, String> fields;

    private ExecutionIdentity(Map<String, String> fields) {
        this.fields = Map.copyOf(fields);
    }

    static ExecutionIdentity capture(ClientBenchmark.Options options, MatrixSpecification spec, String specificationText) {
        Path fixture = options.projectDir.resolve("run/benchmarks/fixtures")
                .resolve(ClientBenchmark.FIXTURE)
                .resolve("baseline")
                .resolve("level.dat");
        if (!Files.isRegularFile(fixture)) {
            throw new IllegalStateException(
                    "Refusing to start the matrix because fixture "
                            + ClientBenchmark.FIXTURE
                            + " is missing at "
                            + fixture
                            + ". Client benchmarks copy this fixture. Restore it before launching a server.");
        }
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
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("gitRevision", gitRevision);
        fields.put("gitDirty", dirty);
        fields.put("gitPorcelainSha256", porcelain == null ? "unavailable" : sha256(porcelain));
        fields.put("gabbroJarSha256", hash(options.gabbroJar));
        fields.put("artifactPlan", artifactPlan(options, spec));
        fields.put("testkitJarSha256", hash(options.testkitJar));
        fields.put("upstreamJarSha256", hash(options.upstreamJar));
        fields.put("babricZipSha256", hash(options.babricZip));
        fields.put("clientJarSha256", hash(options.clientJar));
        fields.put("minecraftJarSha256", minecraftJarSha256(options));
        fields.put("gameJarSha256", gameJarSha256(options));
        fields.put("fixture", ClientBenchmark.FIXTURE);
        fields.put("fixtureLevelDatSha256", hash(fixture));
        fields.put("serverJavaVersion", BenchmarkFiles.javaVersion(options.javaExecutable));
        fields.put("clientJavaVersion", BenchmarkFiles.javaVersion(options.clientJava));
        fields.put("serverJvmArguments", JvmFlags.manifestArguments(spec.jfr));
        fields.put("specSha256", sha256(specificationText));
        fields.put("warmupSeconds", Long.toString(spec.warmupSeconds));
        fields.put("measureSeconds", Long.toString(spec.measureSeconds));
        fields.put("jfr", Boolean.toString(spec.jfr));
        fields.put("backend", options.backend);
        fields.put("windowWidth", "854");
        fields.put("windowHeight", "480");
        fields.put("fpsLimit", "30");
        fields.put("comparisonMode", spec.crossArtifact() ? "cross-artifact" : "same-artifact");
        return new ExecutionIdentity(fields);
    }

    private static String artifactPlan(ClientBenchmark.Options options, MatrixSpecification spec) {
        List<String> ids = new ArrayList<>(spec.configurations.keySet());
        ids.sort(Comparator.naturalOrder());
        StringBuilder plan = new StringBuilder();
        for (String id : ids) {
            MatrixSpecification.Configuration configuration = spec.configurations.get(id);
            MatrixSpecification.Resolved resolved = MatrixSpecification.ArtifactReference.resolve(
                    configuration, options.projectDir, options.gabbroJar);
            plan.append(id)
                    .append('=')
                    .append(resolved.reference)
                    .append(':')
                    .append(resolved.sha256)
                    .append(':')
                    .append(resolved.revision)
                    .append(';');
        }
        return plan.toString();
    }

    static ExecutionIdentity parse(String text) {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String line : text.split("\\R")) {
            int split = line.indexOf('=');
            if (split > 0) {
                fields.put(line.substring(0, split), line.substring(split + 1));
            }
        }
        for (String key : KEYS) {
            if (!fields.containsKey(key)) {
                throw new IllegalStateException(
                        "Stored matrix identity is missing "
                                + key
                                + ". Refusing to continue, because the runner will not fill in a missing environment field.");
            }
        }
        return new ExecutionIdentity(fields);
    }

    String text() {
        StringBuilder body = new StringBuilder();
        for (String key : KEYS) {
            body.append(key).append('=').append(fields.get(key)).append('\n');
        }
        return body.toString();
    }

    String value(String key) {
        return fields.getOrDefault(key, "");
    }

    void requireProven(String action) {
        if (!value("gitRevision").matches("[0-9a-fA-F]{7,64}") || "unavailable".equals(value("gitDirty"))) {
            throw new IllegalStateException(
                    "Refusing to "
                            + action
                            + " the matrix because the Git revision or dirty state is unavailable. "
                            + "Run it from a Git checkout so continuation can prove it is the same implementation. "
                            + "No server or client was launched.");
        }
        for (String key : List.of(
                "gitPorcelainSha256",
                "gabbroJarSha256",
                "testkitJarSha256",
                "upstreamJarSha256",
                "babricZipSha256",
                "clientJarSha256",
                "fixtureLevelDatSha256",
                "specSha256")) {
            if (!value(key).matches("[0-9a-f]{64}")) {
                throw new IllegalStateException(
                        "Refusing to "
                                + action
                                + " the matrix because "
                                + key
                                + " is missing or not a SHA-256. Check that the corresponding file exists and is readable. "
                                + "No server or client was launched.");
            }
        }
        if ("headless".equals(value("backend"))) {
            for (String key : List.of("minecraftJarSha256", "gameJarSha256")) {
                if (!value(key).matches("[0-9a-f]{64}")) {
                    throw new IllegalStateException(
                            "Refusing to "
                                    + action
                                    + " the matrix because "
                                    + key
                                    + " is missing or not a SHA-256. Headless identity requires the vanilla and merged game JARs. "
                                    + "No server or client was launched.");
                }
            }
        }
        if ("unavailable".equals(value("serverJavaVersion")) || "unavailable".equals(value("clientJavaVersion"))) {
            throw new IllegalStateException(
                    "Refusing to "
                            + action
                            + " the matrix because the server or client JVM version could not be read. "
                            + "Point gabbro.server.java and gabbro.bench.clientJava at the runtimes this comparison uses. "
                            + "No server or client was launched.");
        }
        String mode = value("comparisonMode");
        String plan = value("artifactPlan");
        boolean explicit = plan.contains("=explicit:");
        if (!plan.matches("([a-z][a-z0-9-]{0,40}=(current|explicit):[0-9a-f]{64}:(none|[0-9a-f]{7,64});)+")) {
            throw new IllegalStateException(
                    "Refusing to "
                            + action
                            + " the matrix because artifactPlan does not name a verified Gabbro JAR for every configuration. "
                            + "No server or client was launched.");
        }
        if ("same-artifact".equals(mode) && !explicit) {
            return;
        }
        if ("cross-artifact".equals(mode) && explicit) {
            return;
        }
        throw new IllegalStateException(
                "Refusing to "
                        + action
                        + " the matrix because comparisonMode "
                        + mode
                        + " does not match the planned artifacts. "
                        + "A same-artifact matrix cannot swap JARs, and a cross-artifact matrix must name each explicit JAR. "
                        + "No server or client was launched.");
    }

    void requireSame(String matrixId, ExecutionIdentity stored) {
        for (String key : KEYS) {
            String before = stored.value(key);
            String now = value(key);
            if (!before.equals(now)) {
                throw new IllegalStateException(
                        "Refusing to continue matrix "
                                + matrixId
                                + " because "
                                + key
                                + " changed from "
                                + before
                                + " to "
                                + now
                                + ". Start a new matrix for this environment. "
                                + "No server or client was launched.");
            }
        }
    }

    private static String minecraftJarSha256(ClientBenchmark.Options options) {
        Path vanilla = options.projectDir.resolve("upstream/jars/minecraft.b1.7.3.client.jar");
        if (!Files.isRegularFile(vanilla)) {
            return "unavailable";
        }
        return hash(vanilla);
    }

    private static String gameJarSha256(ClientBenchmark.Options options) {
        if (!options.headless()) {
            return "none";
        }
        Path game = options.projectDir.resolve("run/headless/game/bta-8.0.1.jar");
        if (!Files.isRegularFile(game)) {
            return "unavailable";
        }
        return hash(game);
    }

    private static String hash(Path file) {
        try {
            return BenchmarkFiles.sha256(file);
        } catch (RuntimeException exception) {
            return "unavailable";
        }
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable");
        }
    }
}
