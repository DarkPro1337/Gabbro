package org.gabbromc.gabbro.mixin;

import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.generate.chunk.ChunkGenerator;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.ServerObservability;
import org.gabbromc.gabbro.TickPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Times the same {@code generate(II)} method that {@link ChunkGeneratorMixin} counts.
 * Loading a chunk from a region file does not enter this method.
 */
@Mixin(value = ChunkGenerator.class, remap = false)
abstract class ChunkGeneratorPhaseMixin {
    @Inject(
            method = "generate(II)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$beforeGenerate(int chunkX, int chunkZ, CallbackInfoReturnable<Chunk> callback) {
        begin(TickPhase.GENERATE);
    }

    @Inject(
            method = "generate(II)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At("RETURN"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$afterGenerate(int chunkX, int chunkZ, CallbackInfoReturnable<Chunk> callback) {
        end(TickPhase.GENERATE);
    }

    @Inject(
            method = "decorate(Lnet/minecraft/core/world/chunk/Chunk;)V",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$beforeDecorate(Chunk chunk, CallbackInfo callback) {
        begin(TickPhase.DECORATE);
    }

    @Inject(
            method = "decorate(Lnet/minecraft/core/world/chunk/Chunk;)V",
            at = @At("RETURN"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$afterDecorate(Chunk chunk, CallbackInfo callback) {
        end(TickPhase.DECORATE);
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
