package org.gabbromc.gabbro.harness.differential;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs each configuration twice or more, then classifies the attempts.
 * A configuration that does not repeat is {@code non-repeating}. That result is not a semantic mismatch.
 * An attempt that does not finish is {@code failed} or {@code incomplete}, not a passed optimization.
 */
public final class DifferentialRunner {
    private DifferentialRunner() {
    }

    public static Verdict run(CaseDefinition definition, AttemptSource source, Path directory) {
        if (definition == null || source == null || directory == null) {
            throw new IllegalArgumentException("case, source, and report directory are required");
        }
        List<Attempt> attempts = new ArrayList<>();
        for (CaseDefinition.Configuration configuration : definition.configurations) {
            for (int repetition = 1; repetition <= definition.repetitions; repetition++) {
                attempts.add(execute(definition, source, configuration, repetition));
            }
        }
        Verdict verdict = classify(definition, attempts);
        write(directory, definition, attempts, verdict);
        return verdict;
    }

    private static Attempt execute(
            CaseDefinition definition,
            AttemptSource source,
            CaseDefinition.Configuration configuration,
            int repetition) {
        try {
            Attempt attempt = source.execute(definition, configuration, repetition);
            if (attempt == null) {
                return Attempt.stopped(
                        Attempt.Execution.INCOMPLETE,
                        configuration.id,
                        repetition,
                        "",
                        definition.fixture,
                        configuration.optimization,
                        "",
                        "attempt produced no result");
            }
            if (!configuration.id.equals(attempt.configurationId) || attempt.repetition != repetition) {
                return Attempt.stopped(
                        Attempt.Execution.FAILED,
                        configuration.id,
                        repetition,
                        attempt.artifactIdentity,
                        attempt.fixtureIdentity,
                        configuration.optimization,
                        attempt.inputs,
                        "attempt identity does not match the requested configuration");
            }
            return attempt;
        } catch (RuntimeException exception) {
            String message = exception.getMessage() == null ? exception.toString() : exception.getMessage();
            return Attempt.stopped(
                    Attempt.Execution.FAILED,
                    configuration.id,
                    repetition,
                    "",
                    definition.fixture,
                    configuration.optimization,
                    "",
                    "malformed observation: " + message);
        }
    }

    static Verdict classify(CaseDefinition definition, List<Attempt> attempts) {
        List<String> mismatches = new ArrayList<>();
        List<String> unsupported = new ArrayList<>();
        Map<String, String> hashes = new LinkedHashMap<>();
        for (Attempt attempt : attempts) {
            if (attempt.execution == Attempt.Execution.FAILED) {
                return new Verdict(Verdict.Status.FAILED, attempt.configurationId + " repetition " + attempt.repetition + ": " + attempt.detail, mismatches, unsupported, hashes);
            }
        }
        for (Attempt attempt : attempts) {
            if (attempt.execution == Attempt.Execution.INCOMPLETE) {
                return new Verdict(
                        Verdict.Status.INCOMPLETE,
                        attempt.configurationId + " repetition " + attempt.repetition + ": " + attempt.detail,
                        mismatches,
                        unsupported,
                        hashes);
            }
        }
        for (CaseDefinition.Configuration configuration : definition.configurations) {
            Attempt first = find(attempts, configuration.id, 1);
            hashes.put(configuration.id, first.observations.sha256());
            for (int repetition = 2; repetition <= definition.repetitions; repetition++) {
                Attempt later = find(attempts, configuration.id, repetition);
                if (!first.observations.canonical().equals(later.observations.canonical())) {
                    return new Verdict(
                            Verdict.Status.NON_REPEATING,
                            configuration.id + " repetition " + repetition + " does not match repetition 1",
                            mismatches,
                            unsupported,
                            hashes);
                }
            }
        }
        List<String> unsupportedByAll = new ArrayList<>();
        List<String> soleWithoutExpectation = new ArrayList<>();
        for (String key : definition.compared) {
            Observation.Kind kind = kindOf(key);
            List<String> values = new ArrayList<>();
            boolean supportedHere = false;
            for (CaseDefinition.Configuration configuration : definition.configurations) {
                if (!configuration.supports(kind)) {
                    unsupported.add(configuration.id + " " + key);
                    continue;
                }
                supportedHere = true;
                Observation observation = find(attempts, configuration.id, 1).observations.get(key);
                if (observation == null) {
                    return new Verdict(
                            Verdict.Status.INCOMPLETE,
                            configuration.id + " is missing " + key,
                            mismatches,
                            unsupported,
                            hashes);
                }
                String value = observation.value;
                String expected = definition.expected.get(key);
                if (expected != null && !expected.equals(value)) {
                    mismatches.add(configuration.id + " " + key + " expected " + expected + " actual " + value);
                }
                values.add(configuration.id + "=" + value);
            }
            if (!supportedHere) {
                unsupportedByAll.add(key);
                continue;
            }
            boolean expectedDeclared = definition.expected.containsKey(key);
            if (values.size() >= 2) {
                String first = null;
                for (String value : values) {
                    String actual = value.substring(value.indexOf('=') + 1);
                    if (first == null) {
                        first = actual;
                    } else if (!first.equals(actual)) {
                        mismatches.add(key + " " + String.join(" ", values));
                        break;
                    }
                }
            } else if (!expectedDeclared) {
                soleWithoutExpectation.add(key);
            }
        }
        if (!mismatches.isEmpty()) {
            return new Verdict(Verdict.Status.SEMANTIC_MISMATCH, mismatches.get(0), mismatches, unsupported, hashes);
        }
        if (!unsupportedByAll.isEmpty()) {
            return new Verdict(
                    Verdict.Status.UNSUPPORTED,
                    "no configuration supports " + unsupportedByAll.get(0),
                    mismatches,
                    unsupported,
                    hashes);
        }
        if (!soleWithoutExpectation.isEmpty()) {
            return new Verdict(
                    Verdict.Status.INCOMPLETE,
                    soleWithoutExpectation.get(0) + " has one configuration and no expected value",
                    mismatches,
                    unsupported,
                    hashes);
        }
        return new Verdict(Verdict.Status.PASSED, "compared observations matched", mismatches, unsupported, hashes);
    }

    private static Observation.Kind kindOf(String key) {
        String name = key.substring(0, key.indexOf(' ')).replace('-', '_').toUpperCase();
        try {
            return Observation.Kind.valueOf(name);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("compared observation is malformed");
        }
    }

    private static Attempt find(List<Attempt> attempts, String configurationId, int repetition) {
        for (Attempt attempt : attempts) {
            if (configurationId.equals(attempt.configurationId) && attempt.repetition == repetition) {
                return attempt;
            }
        }
        throw new IllegalStateException("missing attempt " + configurationId + " repetition " + repetition);
    }

    private static void write(Path directory, CaseDefinition definition, List<Attempt> attempts, Verdict verdict) {
        try {
            Files.createDirectories(directory);
            Files.writeString(directory.resolve("case.properties"), caseText(definition), StandardCharsets.UTF_8);
            Files.writeString(directory.resolve("operations.txt"), String.join("\n", definition.operations) + "\n", StandardCharsets.UTF_8);
            Files.writeString(directory.resolve("exclusions.txt"), exclusions(definition), StandardCharsets.UTF_8);
            for (Attempt attempt : attempts) {
                String stem = "attempt-" + attempt.configurationId + "-" + attempt.repetition;
                String observations = attempt.observations == null ? "" : attempt.observations.canonical();
                Files.writeString(directory.resolve(stem + ".observations.txt"), observations, StandardCharsets.UTF_8);
                Files.writeString(directory.resolve(stem + ".context.properties"), context(attempt), StandardCharsets.UTF_8);
            }
            Files.writeString(directory.resolve("mismatches.txt"), lines(verdict.mismatches), StandardCharsets.UTF_8);
            Files.writeString(directory.resolve("unsupported.txt"), lines(verdict.unsupported), StandardCharsets.UTF_8);
            Files.writeString(directory.resolve("verdict.properties"), verdictText(definition, verdict), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not write the differential report under " + directory);
        }
    }

    private static String caseText(CaseDefinition definition) {
        StringBuilder text = new StringBuilder();
        text.append("id=").append(definition.id).append('\n');
        text.append("fixture=").append(definition.fixture).append('\n');
        text.append("seed=").append(definition.seed).append('\n');
        text.append("repetitions=").append(definition.repetitions).append('\n');
        text.append("configurations=");
        for (int index = 0; index < definition.configurations.size(); index++) {
            if (index > 0) {
                text.append(',');
            }
            CaseDefinition.Configuration configuration = definition.configurations.get(index);
            text.append(configuration.id);
        }
        text.append('\n');
        text.append("compared=").append(String.join(",", definition.compared)).append('\n');
        for (CaseDefinition.Configuration configuration : definition.configurations) {
            text.append("configuration.").append(configuration.id).append(".artifact=").append(configuration.artifact).append('\n');
            text.append("configuration.").append(configuration.id).append(".optimization=").append(configuration.optimization).append('\n');
            text.append("configuration.").append(configuration.id).append(".serverProperties=")
                    .append(configuration.serverProperties.isEmpty() ? "none" : configuration.serverProperties)
                    .append('\n');
        }
        return text.toString();
    }

    private static String exclusions(CaseDefinition definition) {
        if (definition.exclusions.isEmpty()) {
            return "none\n";
        }
        StringBuilder text = new StringBuilder();
        for (Exclusion exclusion : definition.exclusions) {
            text.append(exclusion.field).append('\t').append(exclusion.reason).append('\n');
        }
        return text.toString();
    }

    private static String context(Attempt attempt) {
        return "configuration=" + attempt.configurationId + "\n"
                + "repetition=" + attempt.repetition + "\n"
                + "execution=" + attempt.execution.name().toLowerCase() + "\n"
                + "artifact=" + blank(attempt.artifactIdentity) + "\n"
                + "fixture=" + blank(attempt.fixtureIdentity) + "\n"
                + "optimizationRequested=" + blank(attempt.optimizationRequested) + "\n"
                + "optimizationEffective=" + blank(attempt.optimizationEffective) + "\n"
                + "inputs=" + blank(attempt.inputs) + "\n"
                + "semanticSha256=" + (attempt.observations == null ? "unavailable" : attempt.observations.sha256()) + "\n"
                + "detail=" + blank(attempt.detail) + "\n";
    }

    private static String verdictText(CaseDefinition definition, Verdict verdict) {
        StringBuilder text = new StringBuilder();
        text.append("case=").append(definition.id).append('\n');
        text.append("status=").append(verdict.status.name().toLowerCase().replace('_', '-')).append('\n');
        text.append("detail=").append(verdict.detail.replace('\r', ' ').replace('\n', ' ')).append('\n');
        for (Map.Entry<String, String> entry : verdict.semanticSha256.entrySet()) {
            text.append("semanticSha256.").append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
        }
        return text.toString();
    }

    private static String lines(List<String> values) {
        if (values.isEmpty()) {
            return "none\n";
        }
        return String.join("\n", values) + "\n";
    }

    private static String blank(String value) {
        return value == null || value.isEmpty() ? "none" : value;
    }
}
