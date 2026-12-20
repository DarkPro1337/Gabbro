package org.gabbromc.gabbro.mixin;

import net.minecraft.core.world.ProgressListener;
import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.pos.ChunkPosc;
import net.minecraft.server.world.chunk.provider.ChunkProviderServer;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.ServerObservability;
import org.gabbromc.gabbro.TickPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Chunk preparation, disk load, unload saves, and provider-level chunk writes.
 * {@code prepareChunk} can nest through decoration.
 */
@Mixin(value = ChunkProviderServer.class, remap = false)
abstract class ChunkProviderServerPhaseMixin {
    @Inject(
            method = "prepareChunk(Lnet/minecraft/core/world/pos/ChunkPosc;Z)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$beforePrepare(ChunkPosc pos, boolean generate, CallbackInfoReturnable<Chunk> callback) {
        begin(TickPhase.PREPARE_CHUNK);
    }

    @Inject(
            method = "prepareChunk(Lnet/minecraft/core/world/pos/ChunkPosc;Z)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At("RETURN"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$afterPrepare(ChunkPosc pos, boolean generate, CallbackInfoReturnable<Chunk> callback) {
        end(TickPhase.PREPARE_CHUNK);
    }

    @Inject(
            method = "loadChunkFromFile(Lnet/minecraft/core/world/pos/ChunkPosc;)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$beforeLoad(ChunkPosc pos, CallbackInfoReturnable<Chunk> callback) {
        begin(TickPhase.LOAD_CHUNK);
    }

    @Inject(
            method = "loadChunkFromFile(Lnet/minecraft/core/world/pos/ChunkPosc;)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At("RETURN"),
            require = 3,
            expect = 3,
            allow = 3,
            remap = false)
    private void gabbro$afterLoad(ChunkPosc pos, CallbackInfoReturnable<Chunk> callback) {
        end(TickPhase.LOAD_CHUNK);
    }

    @Inject(method = "tick()Z", at = @At("HEAD"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$beforeUnloadSave(CallbackInfoReturnable<Boolean> callback) {
        begin(TickPhase.UNLOAD_SAVE);
    }

    @Inject(method = "tick()Z", at = @At("RETURN"), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$afterUnloadSave(CallbackInfoReturnable<Boolean> callback) {
        end(TickPhase.UNLOAD_SAVE);
    }

    @Inject(
            method = "saveChunks(ZLnet/minecraft/core/world/ProgressListener;)Z",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$beforeSaveChunks(
            boolean saveAll, ProgressListener listener, CallbackInfoReturnable<Boolean> callback) {
        begin(TickPhase.SAVE_CHUNKS);
    }

    @Inject(
            method = "saveChunks(ZLnet/minecraft/core/world/ProgressListener;)Z",
            at = @At("RETURN"),
            require = 2,
            expect = 2,
            allow = 2,
            remap = false)
    private void gabbro$afterSaveChunks(
            boolean saveAll, ProgressListener listener, CallbackInfoReturnable<Boolean> callback) {
        end(TickPhase.SAVE_CHUNKS);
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
