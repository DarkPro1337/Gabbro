package org.gabbromc.gabbro.mixin;

import net.minecraft.core.world.World;
import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.chunk.ChunkLoaderRegion;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.ServerObservability;
import org.gabbromc.gabbro.TickPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dedicated-server {@code LevelStorageServer.getChunkLoader} constructs {@code ChunkLoaderRegion},
 * not the async loader. {@code saveChunk} writes NBT through a region stream that deflates.
 */
@Mixin(value = ChunkLoaderRegion.class, remap = false)
abstract class ChunkLoaderRegionPhaseMixin {
    @Inject(
            method = "saveChunk(Lnet/minecraft/core/world/World;Lnet/minecraft/core/world/chunk/Chunk;)V",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$beforeSaveChunk(World world, Chunk chunk, CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().beginPhase(TickPhase.SAVE_CHUNK, System.nanoTime());
    }

    @Inject(
            method = "saveChunk(Lnet/minecraft/core/world/World;Lnet/minecraft/core/world/chunk/Chunk;)V",
            at = @At("RETURN"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$afterSaveChunk(World world, Chunk chunk, CallbackInfo callback) {
        if (!GabbroServer.onServerThread()) {
            return;
        }
        ServerObservability.current().endPhase(TickPhase.SAVE_CHUNK, System.nanoTime());
    }
}
