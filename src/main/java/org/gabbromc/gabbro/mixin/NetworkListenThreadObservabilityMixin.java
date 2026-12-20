package org.gabbromc.gabbro.mixin;

import net.minecraft.server.net.NetworkListenThread;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.ServerObservability;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code handleNetworkListenThread()} is called once from {@code run()} before catch-up, and
 * again from inside {@code doTick()}. The two sites are recorded separately.
 */
@Mixin(value = NetworkListenThread.class, remap = false)
abstract class NetworkListenThreadObservabilityMixin {
    @Inject(
            method = "handleNetworkListenThread()V",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$beforeNetwork(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().onNetworkBegin(System.nanoTime());
    }

    @Inject(
            method = "handleNetworkListenThread()V",
            at = @At("RETURN"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$afterNetwork(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().onNetworkEnd(System.nanoTime());
    }
}
