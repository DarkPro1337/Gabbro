package org.gabbromc.gabbro.harness.differential;

/** One execution of one configuration. A failed or incomplete attempt is not a semantic result. */
public final class Attempt {
    public enum Execution {
        COMPLETED,
        FAILED,
        INCOMPLETE
    }

    public final String configurationId;
    public final int repetition;
    public final Execution execution;
    public final ObservationSet observations;
    public final String artifactIdentity;
    public final String fixtureIdentity;
    public final String optimizationRequested;
    public final String optimizationEffective;
    public final String inputs;
    public final String detail;

    private Attempt(
            String configurationId,
            int repetition,
            Execution execution,
            ObservationSet observations,
            String artifactIdentity,
            String fixtureIdentity,
            String optimizationRequested,
            String optimizationEffective,
            String inputs,
            String detail) {
        this.configurationId = configurationId;
        this.repetition = repetition;
        this.execution = execution;
        this.observations = observations;
        this.artifactIdentity = artifactIdentity == null ? "" : artifactIdentity;
        this.fixtureIdentity = fixtureIdentity == null ? "" : fixtureIdentity;
        this.optimizationRequested = optimizationRequested == null ? "" : optimizationRequested;
        this.optimizationEffective = optimizationEffective == null ? "" : optimizationEffective;
        this.inputs = inputs == null ? "" : inputs;
        this.detail = detail == null ? "" : detail;
    }

    public static Attempt completed(
            String configurationId,
            int repetition,
            ObservationSet observations,
            String artifactIdentity,
            String fixtureIdentity,
            String optimizationRequested,
            String optimizationEffective,
            String inputs) {
        if (observations == null) {
            throw new IllegalArgumentException("completed attempt is missing observations");
        }
        return new Attempt(
                configurationId,
                repetition,
                Execution.COMPLETED,
                observations,
                artifactIdentity,
                fixtureIdentity,
                optimizationRequested,
                optimizationEffective,
                inputs,
                "");
    }

    public static Attempt stopped(
            Execution execution,
            String configurationId,
            int repetition,
            String artifactIdentity,
            String fixtureIdentity,
            String optimizationRequested,
            String inputs,
            String detail) {
        if (execution != Execution.FAILED && execution != Execution.INCOMPLETE) {
            throw new IllegalArgumentException("stopped attempt needs a failure classification");
        }
        if (detail == null || detail.isBlank()) {
            throw new IllegalArgumentException("stopped attempt needs a detail");
        }
        return new Attempt(
                configurationId,
                repetition,
                execution,
                null,
                artifactIdentity,
                fixtureIdentity,
                optimizationRequested,
                "unavailable",
                inputs,
                detail.replace('\r', ' ').replace('\n', ' '));
    }
}
