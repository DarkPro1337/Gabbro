package org.gabbromc.gabbro.mixin;

import net.minecraft.server.entity.player.PlayerServer;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.ServerObservability;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code tickSendChunks()} runs on the server thread from {@code MinecraftServer.run()}, outside
 * {@code doTick()}. It prepares chunks and constructs compressed chunk packets.
 */
@Mixin(value = PlayerServer.class, remap = false)
abstract class PlayerServerLoopMixin {
    @Inject(method = "tickSendChunks()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$beforeSendChunks(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().onSendChunksBegin(System.nanoTime());
    }

    @Inject(method = "tickSendChunks()V", at = @At("RETURN"), require = 2, expect = 2, allow = 2, remap = false)
    private void gabbro$afterSendChunks(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().onSendChunksEnd(System.nanoTime());
    }
}
