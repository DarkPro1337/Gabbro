package org.gabbromc.gabbro.harness.differential;

/** Produces one attempt. The runner does not launch a server itself. */
public interface AttemptSource {
    Attempt execute(CaseDefinition definition, CaseDefinition.Configuration configuration, int repetition);
}
