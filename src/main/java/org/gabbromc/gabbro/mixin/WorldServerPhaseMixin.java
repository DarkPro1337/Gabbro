package org.gabbromc.gabbro.mixin;

import net.minecraft.server.world.WorldServer;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.ServerObservability;
import org.gabbromc.gabbro.TickPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Inclusive dimension tick. Nested {@code World.tick()} work is included. */
@Mixin(value = WorldServer.class, remap = false)
abstract class WorldServerPhaseMixin {
    @Inject(method = "tick()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$beforeWorldTick(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().beginPhase(TickPhase.WORLD_TICK, System.nanoTime());
    }

    @Inject(method = "tick()V", at = @At("RETURN"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$afterWorldTick(CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().endPhase(TickPhase.WORLD_TICK, System.nanoTime());
    }
}
