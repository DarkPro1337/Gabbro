package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Portable source checks for the two Mixin rules that failed enabled runtime verification.
 * The bytecode audit in {@code check} still compares descriptors and return counts to the JAR.
 */
class ObservabilityMixinContractTest {
    @Test
    void saveChunksHandlersCaptureProgressListener() throws Exception {
        String mixin = Files.readString(Path.of(
                "src/main/java/org/gabbromc/gabbro/mixin/ChunkProviderServerPhaseMixin.java"));
        assertTrue(mixin.contains("method = \"saveChunks(ZLnet/minecraft/core/world/ProgressListener;)Z\""));
        assertTrue(mixin.contains("boolean saveAll, ProgressListener listener, CallbackInfoReturnable<Boolean> callback"));
        assertFalse(mixin.contains("gabbro$beforeSaveChunks(boolean saveAll, CallbackInfoReturnable<Boolean> callback)"));
        assertFalse(mixin.contains("gabbro$afterSaveChunks(boolean saveAll, CallbackInfoReturnable<Boolean> callback)"));
        assertTrue(mixin.contains("require = 1"));
        assertTrue(mixin.contains("require = 2"));
        assertTrue(mixin.contains("require = 3"));
    }

    @Test
    void packetConstructorHeadHandlerIsStatic() throws Exception {
        String mixin = Files.readString(Path.of(
                "src/main/java/org/gabbromc/gabbro/mixin/PacketBlockRegionUpdateMixin.java"));
        assertTrue(mixin.contains("method = \"<init>(IIIIIILnet/minecraft/core/world/World;)V\""));
        assertTrue(mixin.contains("at = @At(\"HEAD\")"));
        assertTrue(mixin.contains("private static void gabbro$beforeCompress("));
        assertTrue(mixin.contains("require = 1"));
        assertTrue(mixin.contains("expect = 1"));
        assertTrue(mixin.contains("allow = 1"));
        String plugin = Files.readString(Path.of("src/main/java/org/gabbromc/gabbro/mixin/GabbroMixinPlugin.java"));
        assertTrue(plugin.contains("PacketBlockRegionUpdateMixin"));
        String json = Files.readString(Path.of("src/main/resources/gabbro.mixins.json"));
        assertTrue(json.contains("\"required\": true"));
        assertTrue(json.contains("\"defaultRequire\": 1"));
        assertTrue(json.contains("\"PacketBlockRegionUpdateMixin\""));
        assertTrue(json.contains("\"ChunkProviderServerPhaseMixin\""));
    }
}
