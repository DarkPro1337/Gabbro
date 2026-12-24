package org.gabbromc.gabbro.harness.differential;

import java.util.List;
import java.util.Map;

/**
 * The classification of one case. {@code NON_REPEATING}, {@code FAILED}, and {@code INCOMPLETE}
 * are not semantic mismatches and are not passed.
 */
public final class Verdict {
    public enum Status {
        PASSED,
        SEMANTIC_MISMATCH,
        NON_REPEATING,
        FAILED,
        INCOMPLETE,
        UNSUPPORTED
    }

    public final Status status;
    public final String detail;
    public final List<String> mismatches;
    public final List<String> unsupported;
    public final Map<String, String> semanticSha256;

    Verdict(
            Status status,
            String detail,
            List<String> mismatches,
            List<String> unsupported,
            Map<String, String> semanticSha256) {
        this.status = status;
        this.detail = detail == null ? "" : detail;
        this.mismatches = List.copyOf(mismatches);
        this.unsupported = List.copyOf(unsupported);
        this.semanticSha256 = Map.copyOf(semanticSha256);
    }
}
