package org.gabbromc.gabbro.testkit.client.headless;

/**
 * Headless mixins stay inactive unless the orchestrator set this property.
 * The graphical TestKit backend does not set it.
 */
public final class HeadlessMode {
    public static final String PROPERTY = "gabbro.testkit.headless";
    public static final int WIDTH = 854;
    public static final int HEIGHT = 480;
    public static final int FPS_LIMIT = 30;

    private HeadlessMode() {
    }

    public static boolean enabled() {
        return Boolean.parseBoolean(System.getProperty(PROPERTY, "false"));
    }
}
