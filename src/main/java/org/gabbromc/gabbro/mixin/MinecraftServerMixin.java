package org.gabbromc.gabbro.mixin;

import net.minecraft.server.MinecraftServer;
import org.gabbromc.gabbro.GabbroBenchmark;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.TickStats;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MinecraftServer.class, remap = false)
abstract class MinecraftServerMixin {
    @Inject(method = "doTick()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$beforeTick(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        long now = System.nanoTime();
        TickStats.SERVER.begin(now);
        GabbroBenchmark.onBegin(now);
    }

    @Inject(method = "doTick()V", at = @At("RETURN"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$afterTick(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        long now = System.nanoTime();
        TickStats.SERVER.end(now);
        GabbroBenchmark.onEnd(now);
    }

    @Inject(method = "stopServer()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$shutdownBegin(CallbackInfo callback) {
        GabbroServer.onShutdownBegin();
    }

    @Inject(method = "stopServer()V", at = @At("RETURN"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$shutdownComplete(CallbackInfo callback) {
        GabbroServer.onShutdownComplete();
    }
}
