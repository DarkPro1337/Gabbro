package org.gabbromc.gabbro.mixin;

import net.minecraft.core.world.ProgressListener;
import net.minecraft.core.world.World;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.ServerObservability;
import org.gabbromc.gabbro.TickPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * World save, lighting drain, and entity updates. Autosave calls {@code saveWorld} from
 * {@code World.tick()} when {@code autosaveInterval * 20} is non-zero.
 */
@Mixin(value = World.class, remap = false)
abstract class WorldPhaseMixin {
    @Inject(
            method = "saveWorld(ZLnet/minecraft/core/world/ProgressListener;Z)V",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$beforeSaveWorld(boolean saveAll, ProgressListener listener, boolean saveLevel, CallbackInfo callback) {
        begin(TickPhase.SAVE_WORLD);
    }

    @Inject(
            method = "saveWorld(ZLnet/minecraft/core/world/ProgressListener;Z)V",
            at = @At("RETURN"),
            require = 2,
            expect = 2,
            allow = 2,
            remap = false)
    private void gabbro$afterSaveWorld(boolean saveAll, ProgressListener listener, boolean saveLevel, CallbackInfo callback) {
        end(TickPhase.SAVE_WORLD);
    }

    @Inject(method = "updatingLighting()Z", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$beforeLighting(CallbackInfoReturnable<Boolean> callback) {
        begin(TickPhase.LIGHTING);
    }

    @Inject(method = "updatingLighting()Z", at = @At("RETURN"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$afterLighting(CallbackInfoReturnable<Boolean> callback) {
        end(TickPhase.LIGHTING);
    }

    @Inject(method = "updateEntities()V", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$beforeEntities(CallbackInfo callback) {
        begin(TickPhase.ENTITIES);
    }

    @Inject(method = "updateEntities()V", at = @At("RETURN"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$afterEntities(CallbackInfo callback) {
        end(TickPhase.ENTITIES);
    }

    private static void begin(TickPhase phase) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().beginPhase(phase, System.nanoTime());
    }

    private static void end(TickPhase phase) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().endPhase(phase, System.nanoTime());
    }
}
