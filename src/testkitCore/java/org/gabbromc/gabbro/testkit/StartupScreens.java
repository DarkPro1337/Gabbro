package org.gabbromc.gabbro.testkit;

/**
 * Startup screen failures that can happen before a player exists.
 */
public final class StartupScreens {
    private StartupScreens() {
    }

    public static String failure(String screenClass, boolean playerPresent, boolean readySent) {
        if (screenClass == null || screenClass.isBlank()) {
            return "";
        }
        if (screenClass.endsWith("ScreenMissingMinecraft") || screenClass.endsWith(".ScreenMissingMinecraft")) {
            return "missing-minecraft";
        }
        if (screenClass.endsWith("ScreenBadJavaArch") || screenClass.endsWith(".ScreenBadJavaArch")) {
            return "java-arch";
        }
        if (!readySent && !playerPresent && (screenClass.endsWith("ScreenMainMenu") || screenClass.endsWith(".ScreenMainMenu"))) {
            return "menu";
        }
        if (screenClass.endsWith("ScreenConnectFailed") || screenClass.endsWith(".ScreenConnectFailed")) {
            return "connection";
        }
        return "";
    }
}
