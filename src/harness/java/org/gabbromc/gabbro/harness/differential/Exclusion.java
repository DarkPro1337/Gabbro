package org.gabbromc.gabbro.harness.differential;

/** A field left out of the semantic hash, with the reason it is not part of the case. */
public final class Exclusion {
    public final String field;
    public final String reason;

    public Exclusion(String field, String reason) {
        if (field == null || !field.matches("[A-Za-z0-9._-]{1,80}")) {
            throw new IllegalArgumentException("excluded field name is malformed");
        }
        if (reason == null || reason.isBlank() || reason.indexOf('\n') >= 0 || reason.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("exclusion reason is malformed");
        }
        this.field = field;
        this.reason = reason.trim();
    }
}
