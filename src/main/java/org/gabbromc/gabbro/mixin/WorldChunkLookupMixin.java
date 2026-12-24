package org.gabbromc.gabbro.mixin;

import net.minecraft.core.world.World;
import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.chunk.provider.ChunkProvider;
import net.minecraft.core.world.pos.TilePosc;
import org.gabbromc.gabbro.ChunkKeys;
import org.gabbromc.gabbro.chunk.LoadedChunkView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skips the temporary {@code ChunkPos} on a loaded-chunk hit. A miss falls through to the
 * original method, which still loads or generates. Chunk coordinates are not shifted;
 * block coordinates use the same arithmetic shift as {@code ChunkPos(TilePosc)}.
 */
@Mixin(value = World.class, remap = false)
abstract class WorldChunkLookupMixin {
    @Shadow
    private ChunkProvider chunkProvider;

    @Inject(method = "getChunk(Lnet/minecraft/core/world/pos/TilePosc;)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At("HEAD"), cancellable = true, require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$getChunkFromBlock(TilePosc tilePos, CallbackInfoReturnable<Chunk> callback) {
        Chunk loaded = gabbro$hit(ChunkKeys.blockToChunk(tilePos.x()), ChunkKeys.blockToChunk(tilePos.z()));
        if (loaded != null) {
            callback.setReturnValue(loaded);
        }
    }

    @Inject(method = "getChunkFromBlockCoords(II)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At("HEAD"), cancellable = true, require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$getChunkFromBlockCoords(int x, int z, CallbackInfoReturnable<Chunk> callback) {
        Chunk loaded = gabbro$hit(ChunkKeys.blockToChunk(x), ChunkKeys.blockToChunk(z));
        if (loaded != null) {
            callback.setReturnValue(loaded);
        }
    }

    @Inject(method = "getChunkFromChunkCoords(II)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At("HEAD"), cancellable = true, require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$getChunkFromChunkCoords(int x, int z, CallbackInfoReturnable<Chunk> callback) {
        Chunk loaded = gabbro$hit(x, z);
        if (loaded != null) {
            callback.setReturnValue(loaded);
        }
    }

    @Inject(method = "isChunkLoaded(II)Z",
            at = @At("HEAD"), cancellable = true, require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$isChunkLoaded(int x, int z, CallbackInfoReturnable<Boolean> callback) {
        if (chunkProvider instanceof LoadedChunkView) {
            callback.setReturnValue(((LoadedChunkView) chunkProvider).gabbro$isLoaded(x, z));
        }
    }

    @Inject(method = "isBlockLoaded(Lnet/minecraft/core/world/pos/TilePosc;)Z",
            at = @At("HEAD"), cancellable = true, require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$isBlockLoaded(TilePosc tilePos, CallbackInfoReturnable<Boolean> callback) {
        if (!(chunkProvider instanceof LoadedChunkView)) {
            return;
        }
        if (!tilePos.inBounds((World) (Object) this)) {
            callback.setReturnValue(false);
            return;
        }
        callback.setReturnValue(((LoadedChunkView) chunkProvider).gabbro$isLoaded(
                ChunkKeys.blockToChunk(tilePos.x()), ChunkKeys.blockToChunk(tilePos.z())));
    }

    private Chunk gabbro$hit(int chunkX, int chunkZ) {
        if (!(chunkProvider instanceof LoadedChunkView)) {
            return null;
        }
        return ((LoadedChunkView) chunkProvider).gabbro$loadedOrNull(chunkX, chunkZ);
    }
}
