package org.gabbromc.gabbro;

/**
 * Startup switch for the section block read. Absent means disabled.
 * {@link #select()} reads the property once, when the mixin plugin chooses transformations.
 * Later calls return that choice. Changing the property afterwards does not retarget loaded classes.
 * This gate is not the loaded-chunk lookup gate.
 */
public final class SectionBlockReadFlag {
    public static final String ID = "section-block-read";
    public static final String PROPERTY = "gabbro.optimization.section-block-read";

    private static final Object GATE = new Object();
    private static Boolean effective;

    private SectionBlockReadFlag() {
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
     * so a log cannot report a different choice.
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

    public static void resetForTests() {
        synchronized (GATE) {
            effective = null;
        }
    }
}
