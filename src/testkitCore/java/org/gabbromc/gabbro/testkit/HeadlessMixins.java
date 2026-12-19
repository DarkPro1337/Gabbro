package org.gabbromc.gabbro.testkit;

/**
 * Application-time isolation for headless-only mixins.
 * Common TestKit mixins stay applied on the graphical backend.
 */
public final class HeadlessMixins {
    private HeadlessMixins() {
    }

    public static boolean apply(String mixinClassName, boolean headlessEnabled) {
        if (mixinClassName == null || mixinClassName.isBlank()) {
            return true;
        }
        String simple = mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1);
        if (simple.startsWith("Headless")) {
            return headlessEnabled;
        }
        return true;
    }
}
