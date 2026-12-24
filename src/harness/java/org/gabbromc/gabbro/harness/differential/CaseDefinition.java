package org.gabbromc.gabbro.harness.differential;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A differential case. Each configuration is executed {@code repetitions} times.
 * Two repetitions are the minimum, so a single lucky run cannot be reported as passed.
 */
public final class CaseDefinition {
    public final String id;
    public final String fixture;
    public final String seed;
    public final List<String> operations;
    public final List<Configuration> configurations;
    public final List<String> compared;
    public final Map<String, String> expected;
    public final List<Exclusion> exclusions;
    public final int repetitions;

    private CaseDefinition(
            String id,
            String fixture,
            String seed,
            List<String> operations,
            List<Configuration> configurations,
            List<String> compared,
            Map<String, String> expected,
            List<Exclusion> exclusions,
            int repetitions) {
        this.id = id;
        this.fixture = fixture;
        this.seed = seed;
        this.operations = operations;
        this.configurations = configurations;
        this.compared = compared;
        this.expected = expected;
        this.exclusions = exclusions;
        this.repetitions = repetitions;
    }

    public static CaseDefinition create(
            String id,
            String fixture,
            String seed,
            List<String> operations,
            List<Configuration> configurations,
            List<String> compared,
            Map<String, String> expected,
            List<Exclusion> exclusions,
            int repetitions) {
        if (id == null || !id.matches("[a-z0-9-]{1,80}")) {
            throw new IllegalArgumentException("case id is malformed");
        }
        if (fixture == null || !fixture.matches("[A-Za-z0-9._-]{1,80}")) {
            throw new IllegalArgumentException("fixture id is malformed");
        }
        if (seed == null || !seed.matches("[A-Za-z0-9._-]{1,64}")) {
            throw new IllegalArgumentException("seed is malformed");
        }
        if (operations == null || operations.isEmpty()) {
            throw new IllegalArgumentException("case operations are required");
        }
        if (configurations == null || configurations.isEmpty()) {
            throw new IllegalArgumentException("case configurations are required");
        }
        if (compared == null || compared.isEmpty()) {
            throw new IllegalArgumentException("compared observations are required");
        }
        if (repetitions < 2) {
            throw new IllegalArgumentException("a differential case repeats each configuration");
        }
        List<String> operationCopy = List.copyOf(operations);
        for (String operation : operationCopy) {
            if (operation == null || operation.isBlank() || operation.indexOf('\n') >= 0) {
                throw new IllegalArgumentException("case operation is malformed");
            }
        }
        List<Configuration> configurationCopy = List.copyOf(configurations);
        Set<String> ids = new LinkedHashSet<>();
        for (Configuration configuration : configurationCopy) {
            if (!ids.add(configuration.id)) {
                throw new IllegalArgumentException("duplicate configuration " + configuration.id);
            }
        }
        List<String> comparedCopy = List.copyOf(compared);
        Set<String> seen = new LinkedHashSet<>();
        for (String key : comparedCopy) {
            if (key == null || !key.matches("[a-z0-9-]+ [A-Za-z0-9._-]{1,80}") || !seen.add(key)) {
                throw new IllegalArgumentException("compared observation is malformed");
            }
        }
        Map<String, String> expectedCopy = Collections.unmodifiableMap(new LinkedHashMap<>(expected == null ? Map.of() : expected));
        for (Map.Entry<String, String> entry : expectedCopy.entrySet()) {
            if (!seen.contains(entry.getKey()) || entry.getValue() == null || entry.getValue().isBlank()) {
                throw new IllegalArgumentException("expected observation is malformed");
            }
        }
        List<Exclusion> exclusionCopy = List.copyOf(exclusions == null ? List.of() : exclusions);
        Set<String> fields = new LinkedHashSet<>();
        for (Exclusion exclusion : exclusionCopy) {
            if (!fields.add(exclusion.field)) {
                throw new IllegalArgumentException("duplicate exclusion " + exclusion.field);
            }
        }
        return new CaseDefinition(
                id, fixture, seed, operationCopy, configurationCopy, comparedCopy, expectedCopy, exclusionCopy, repetitions);
    }

    public static final class Configuration {
        public final String id;
        public final String artifact;
        public final String optimization;
        public final String serverProperties;
        public final Set<Observation.Kind> supported;

        public Configuration(
                String id,
                String artifact,
                String optimization,
                String serverProperties,
                Set<Observation.Kind> supported) {
            if (id == null || !id.matches("[a-z0-9-]{1,40}")) {
                throw new IllegalArgumentException("configuration id is malformed");
            }
            if (artifact == null || !artifact.matches("[a-z0-9-]{1,40}")) {
                throw new IllegalArgumentException("artifact role is malformed");
            }
            if (optimization == null || !optimization.matches("[a-z0-9-]{1,40}")) {
                throw new IllegalArgumentException("optimization state is malformed");
            }
            if (serverProperties == null) {
                throw new IllegalArgumentException("server properties are required");
            }
            if (supported == null || supported.isEmpty()) {
                throw new IllegalArgumentException("supported observations are required");
            }
            this.id = id;
            this.artifact = artifact;
            this.optimization = optimization;
            this.serverProperties = serverProperties;
            this.supported = Collections.unmodifiableSet(new LinkedHashSet<>(supported));
        }

        public boolean supports(Observation.Kind kind) {
            return supported.contains(kind);
        }
    }
}
