package org.gabbromc.gabbro.harness.differential;

/**
 * One declared semantic fact. Identity observations are the in-process result
 * {@code same-reference} or {@code different-reference}. They are not hash codes or addresses,
 * and they cannot be stored as cross-process facts.
 */
public final class Observation {
    public enum Kind {
        BLOCK_ID,
        BLOCK_METADATA,
        BOUNDS,
        MEMBERSHIP,
        IDENTITY,
        PERSISTENCE,
        SCENARIO
    }

    public enum Scope {
        IN_PROCESS,
        CROSS_PROCESS
    }

    public final Kind kind;
    public final Scope scope;
    public final String key;
    public final String value;

    private Observation(Kind kind, Scope scope, String key, String value) {
        this.kind = kind;
        this.scope = scope;
        this.key = key;
        this.value = value;
    }

    public static Observation of(Kind kind, Scope scope, String key, String value) {
        if (kind == null || scope == null) {
            throw new IllegalArgumentException("observation kind and scope are required");
        }
        if (key == null || !key.matches("[A-Za-z0-9._-]{1,80}")) {
            throw new IllegalArgumentException("observation key is malformed");
        }
        if (value == null || value.isEmpty() || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("observation value is malformed");
        }
        if (kind == Kind.IDENTITY) {
            if (scope != Scope.IN_PROCESS) {
                throw new IllegalArgumentException("identity observations stay inside one JVM");
            }
            if (!value.equals("same-reference") && !value.equals("different-reference")) {
                throw new IllegalArgumentException("identity observation is malformed");
            }
        }
        if (kind == Kind.BOUNDS && !value.equals("inside") && !value.equals("outside")) {
            throw new IllegalArgumentException("bounds observation is malformed");
        }
        if (kind == Kind.MEMBERSHIP && !value.equals("present") && !value.equals("absent")) {
            throw new IllegalArgumentException("membership observation is malformed");
        }
        return new Observation(kind, scope, key, value);
    }

    public String id() {
        return kind.name().toLowerCase().replace('_', '-') + " " + key;
    }

    String canonical() {
        return id() + " " + scope.name().toLowerCase().replace('_', '-') + "=" + value;
    }
}
