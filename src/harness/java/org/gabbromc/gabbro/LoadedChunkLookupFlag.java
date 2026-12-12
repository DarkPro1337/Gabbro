package org.gabbromc.gabbro;

/**
 * Startup switch for the loaded-chunk lookup. Absent means disabled.
 * The value is read before Mixin applies the optimization and is not consulted again.
 */
public final class LoadedChunkLookupFlag {
    public static final String ID = "loaded-chunk-lookup";
    public static final String PROPERTY = "gabbro.optimization.loaded-chunk-lookup";

    private LoadedChunkLookupFlag() {
    }

    public static boolean enabled() {
        return parse(System.getProperty(PROPERTY));
    }

    public static boolean parse(String raw) {
        if (raw == null) {
            return false;
        }
        if (raw.equals("true")) {
            return true;
        }
        if (raw.equals("false")) {
            return false;
        }
        throw new IllegalArgumentException(PROPERTY + " must be true or false when it is set");
    }

    /**
     * Gradle passes {@code supplied=no} when the property is omitted. The raw placeholder is ignored.
     * An explicit value must already be {@code true} or {@code false}.
     */
    public static boolean selected(String raw, String supplied) {
        if (supplied == null || supplied.equals("no")) {
            return false;
        }
        if (!supplied.equals("yes")) {
            throw new IllegalArgumentException(PROPERTY + " presence must be yes or no");
        }
        return parse(raw);
    }
}
