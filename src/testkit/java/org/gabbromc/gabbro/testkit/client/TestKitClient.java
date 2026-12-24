package org.gabbromc.gabbro.testkit.client;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.core.Global;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Client entrypoint. It does nothing unless the orchestrator passed a session token. */
public final class TestKitClient implements ClientModInitializer {
    public static final Logger LOGGER = LoggerFactory.getLogger("GabbroTestKit");
    public static final String VERSION = "8.0.1";

    @Override
    public void onInitializeClient() {
        if (!VERSION.equals(Global.VERSION)) {
            throw new IllegalStateException(
                    "Gabbro TestKit supports BTA " + VERSION + " and this client reports " + Global.VERSION);
        }
        if (!TestKitRuntime.enabled()) {
            return;
        }
        LOGGER.info("GABBRO_TESTKIT_INITIALIZED");
        TestKitRuntime.startControl();
    }
}
