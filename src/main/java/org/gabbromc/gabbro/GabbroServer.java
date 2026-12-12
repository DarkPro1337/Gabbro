package org.gabbromc.gabbro;

import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Global;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class GabbroServer implements DedicatedServerModInitializer {
    public static final String MOD_ID = "gabbro";
    public static final String SUPPORTED_BTA_VERSION = "8.0.1";
    public static final Logger LOGGER = LoggerFactory.getLogger("Gabbro");

    private static Thread serverThread;
    private static boolean mismatchLogged;
    private static boolean shutdownBegan;
    private static boolean shutdownCompleted;

    @Override
    public void onInitializeServer() {
        String version = FabricLoader.getInstance()
                .getModContainer(MOD_ID)
                .orElseThrow()
                .getMetadata()
                .getVersion()
                .getFriendlyString();
        if (!SUPPORTED_BTA_VERSION.equals(Global.VERSION)) {
            throw new IllegalStateException(
                    "Gabbro supports BTA version string " + SUPPORTED_BTA_VERSION
                            + " and this process reports " + Global.VERSION
                            + ". This is a version-string check, not a JAR hash.");
        }
        LOGGER.info("GABBRO_INITIALIZED version={} bta={}", version, Global.VERSION);
    }

    public static void checkServerThread() {
        Thread actual = Thread.currentThread();
        Thread expected = serverThread;
        if (expected == null) {
            serverThread = actual;
            return;
        }
        if (expected == actual || mismatchLogged) {
            return;
        }
        mismatchLogged = true;
        LOGGER.error("GABBRO_THREAD_MISMATCH expected={} actual={}", expected.getName(), actual.getName());
    }

    public static void onShutdownBegin() {
        checkServerThread();
        if (shutdownBegan) {
            return;
        }
        shutdownBegan = true;
        LOGGER.info("GABBRO_SHUTDOWN_BEGIN");
    }

    public static void onShutdownComplete() {
        checkServerThread();
        if (shutdownCompleted) {
            return;
        }
        shutdownCompleted = true;
        LOGGER.info("GABBRO_SHUTDOWN_COMPLETE");
        LOGGER.info(TickStats.SERVER.snapshot().toLogLine());
    }
}
