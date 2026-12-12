package org.gabbromc.gabbro;

/**
 * Startup switch for the loaded-chunk lookup. Absent means disabled.
 * {@link #select()} reads the property once, when the mixin plugin chooses transformations.
 * Later calls return that choice. Changing the property afterwards does not retarget loaded classes.
 */
public final class LoadedChunkLookupFlag {
    public static final String ID = "loaded-chunk-lookup";
    public static final String PROPERTY = "gabbro.optimization.loaded-chunk-lookup";

    private static final Object GATE = new Object();
    private static Boolean effective;

    private LoadedChunkLookupFlag() {
    }

    public static boolean select() {
        boolean value = parse(System.getProperty(PROPERTY));
        synchronized (GATE) {
            if (effective == null) {
                effective = value;
                return value;
            }
            if (effective.booleanValue() != value) {
                throw new IllegalStateException(PROPERTY + " is already " + effective);
            }
            return effective;
        }
    }

    /**
     * The value {@link #select()} stored. Fails when the mixin plugin has not selected yet,
     * so a log or a profile file cannot report a different choice.
     */
    public static boolean enabled() {
        Boolean value;
        synchronized (GATE) {
            value = effective;
        }
        if (value == null) {
            throw new IllegalStateException(PROPERTY + " has not been selected");
        }
        return value;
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

    public static void resetForTests() {
        synchronized (GATE) {
            effective = null;
        }
    }
}
