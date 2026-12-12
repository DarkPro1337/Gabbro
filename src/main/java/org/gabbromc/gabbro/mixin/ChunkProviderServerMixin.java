package org.gabbromc.gabbro.mixin;

import java.util.Map;
import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.chunk.ChunkLoader;
import net.minecraft.core.world.generate.chunk.ChunkGenerator;
import net.minecraft.core.world.pos.ChunkPos;
import net.minecraft.server.world.WorldServer;
import net.minecraft.server.world.chunk.provider.ChunkProviderServer;
import org.gabbromc.gabbro.GabbroServer;
import org.gabbromc.gabbro.LoadedChunkLookupFlag;
import org.gabbromc.gabbro.chunk.LoadedChunkConsistency;
import org.gabbromc.gabbro.chunk.LoadedChunkTable;
import org.gabbromc.gabbro.chunk.LoadedChunkView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps a primitive index beside {@code chunkMap}. Every get, contains, put, remove, and clear
 * on that map in this class is redirected. The original map remains the stored collection.
 * {@code droppedChunksSet} and {@code chunkList} are untouched.
 */
@Mixin(value = ChunkProviderServer.class, remap = false)
abstract class ChunkProviderServerMixin implements LoadedChunkView {
    private static final String MAP_GET = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;";
    private static final String MAP_CONTAINS = "Ljava/util/Map;containsKey(Ljava/lang/Object;)Z";
    private static final String MAP_PUT =
            "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;";
    private static final String MAP_REMOVE = "Ljava/util/Map;remove(Ljava/lang/Object;)Ljava/lang/Object;";
    private static final String MAP_CLEAR = "Ljava/util/Map;clear()V";

    @Unique
    private static boolean gabbro$announced;

    @Unique
    private LoadedChunkTable<Chunk> gabbro$loaded;

    @Inject(
            method = "<init>(Lnet/minecraft/server/world/WorldServer;Lnet/minecraft/core/world/chunk/ChunkLoader;Lnet/minecraft/core/world/generate/chunk/ChunkGenerator;)V",
            at = @At("RETURN"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$createIndex(WorldServer world, ChunkLoader loader, ChunkGenerator generator, CallbackInfo callback) {
        gabbro$loaded = new LoadedChunkTable<>();
        if (!gabbro$announced) {
            gabbro$announced = true;
            GabbroServer.LOGGER.info("GABBRO_OPTIMIZATION id={} applied=true", LoadedChunkLookupFlag.ID);
        }
    }

    @Override
    public Chunk gabbro$loadedOrNull(int chunkX, int chunkZ) {
        return gabbro$loaded.get(chunkX, chunkZ);
    }

    @Override
    public boolean gabbro$isLoaded(int chunkX, int chunkZ) {
        return gabbro$loaded.contains(chunkX, chunkZ);
    }

    @Redirect(method = "isChunkLoaded(Lnet/minecraft/core/world/pos/ChunkPosc;)Z",
            at = @At(value = "INVOKE", target = MAP_CONTAINS), require = 1, expect = 1, allow = 1, remap = false)
    private boolean gabbro$isChunkLoadedContains(Map<?, ?> map, Object key) {
        return gabbro$contains(map, key);
    }

    @Redirect(method = "chunkExists(Lnet/minecraft/core/world/pos/ChunkPosc;)Z",
            at = @At(value = "INVOKE", target = MAP_CONTAINS), require = 1, expect = 1, allow = 1, remap = false)
    private boolean gabbro$chunkExistsContains(Map<?, ?> map, Object key) {
        return gabbro$contains(map, key);
    }

    @Redirect(method = "dropChunk(Lnet/minecraft/core/world/pos/ChunkPos;)V",
            at = @At(value = "INVOKE", target = MAP_CONTAINS), require = 1, expect = 1, allow = 1, remap = false)
    private boolean gabbro$dropChunkContains(Map<?, ?> map, Object key) {
        return gabbro$contains(map, key);
    }

    @Redirect(method = "ensureDecorated(Lnet/minecraft/core/world/pos/ChunkPosc;)V",
            at = @At(value = "INVOKE", target = MAP_CONTAINS), require = 1, expect = 1, allow = 1, remap = false)
    private boolean gabbro$ensureDecoratedContains(Map<?, ?> map, Object key) {
        return gabbro$contains(map, key);
    }

    @Redirect(method = "prepareChunk(Lnet/minecraft/core/world/pos/ChunkPosc;Z)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At(value = "INVOKE", target = MAP_GET), require = 1, expect = 1, allow = 1, remap = false)
    private Object gabbro$prepareGet(Map<?, ?> map, Object key) {
        return gabbro$get(map, key);
    }

    @Redirect(method = "regenerateChunk(Lnet/minecraft/core/world/pos/ChunkPosc;)V",
            at = @At(value = "INVOKE", target = MAP_GET), require = 1, expect = 1, allow = 1, remap = false)
    private Object gabbro$regenerateGet(Map<?, ?> map, Object key) {
        return gabbro$get(map, key);
    }

    @Redirect(method = "provideChunk(Lnet/minecraft/core/world/pos/ChunkPosc;Z)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At(value = "INVOKE", target = MAP_GET), require = 1, expect = 1, allow = 1, remap = false)
    private Object gabbro$provideGet(Map<?, ?> map, Object key) {
        return gabbro$get(map, key);
    }

    @Redirect(method = "ensureDecorated(Lnet/minecraft/core/world/pos/ChunkPosc;)V",
            at = @At(value = "INVOKE", target = MAP_GET), require = 1, expect = 1, allow = 1, remap = false)
    private Object gabbro$ensureDecoratedGet(Map<?, ?> map, Object key) {
        return gabbro$get(map, key);
    }

    @Redirect(method = "tick()Z",
            at = @At(value = "INVOKE", target = MAP_GET), require = 1, expect = 1, allow = 1, remap = false)
    private Object gabbro$tickGet(Map<?, ?> map, Object key) {
        return gabbro$get(map, key);
    }

    @Redirect(method = "prepareChunk(Lnet/minecraft/core/world/pos/ChunkPosc;Z)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At(value = "INVOKE", target = MAP_PUT), require = 1, expect = 1, allow = 1, remap = false)
    private Object gabbro$preparePut(Map<Object, Object> map, Object key, Object value) {
        return gabbro$put(map, key, value);
    }

    @Redirect(method = "regenerateChunk(Lnet/minecraft/core/world/pos/ChunkPosc;)V",
            at = @At(value = "INVOKE", target = MAP_PUT), require = 1, expect = 1, allow = 1, remap = false)
    private Object gabbro$regeneratePut(Map<Object, Object> map, Object key, Object value) {
        return gabbro$put(map, key, value);
    }

    @Redirect(method = "regenerateChunk(Lnet/minecraft/core/world/pos/ChunkPosc;)V",
            at = @At(value = "INVOKE", target = MAP_REMOVE), require = 1, expect = 1, allow = 1, remap = false)
    private Object gabbro$regenerateRemove(Map<?, ?> map, Object key) {
        return gabbro$remove(map, key);
    }

    @Redirect(method = "tick()Z",
            at = @At(value = "INVOKE", target = MAP_REMOVE), require = 1, expect = 1, allow = 1, remap = false)
    private Object gabbro$tickRemove(Map<?, ?> map, Object key) {
        return gabbro$remove(map, key);
    }

    @Redirect(method = "unloadAllChunks()V",
            at = @At(value = "INVOKE", target = MAP_CLEAR), require = 1, expect = 1, allow = 1, remap = false)
    private void gabbro$unloadClear(Map<?, ?> map) {
        map.clear();
        gabbro$loaded.clear();
        gabbro$check(map);
    }

    @Unique
    private boolean gabbro$contains(Map<?, ?> map, Object key) {
        if (key instanceof ChunkPos) {
            ChunkPos pos = (ChunkPos) key;
            return gabbro$loaded.contains(pos.x, pos.z);
        }
        return map.containsKey(key);
    }

    @Unique
    private Object gabbro$get(Map<?, ?> map, Object key) {
        if (key instanceof ChunkPos) {
            ChunkPos pos = (ChunkPos) key;
            return gabbro$loaded.get(pos.x, pos.z);
        }
        return map.get(key);
    }

    @Unique
    private Object gabbro$put(Map<Object, Object> map, Object key, Object value) {
        if (key instanceof ChunkPos && !(value instanceof Chunk)) {
            throw new IllegalArgumentException("loaded chunk value");
        }
        Object previous = map.put(key, value);
        if (key instanceof ChunkPos) {
            ChunkPos pos = (ChunkPos) key;
            gabbro$loaded.put(pos.x, pos.z, (Chunk) value);
        }
        gabbro$check(map);
        return previous;
    }

    @Unique
    private Object gabbro$remove(Map<?, ?> map, Object key) {
        Object previous = map.remove(key);
        if (key instanceof ChunkPos) {
            ChunkPos pos = (ChunkPos) key;
            gabbro$loaded.remove(pos.x, pos.z);
        }
        gabbro$check(map);
        return previous;
    }

    @Unique
    private void gabbro$check(Map<?, ?> map) {
        if (LoadedChunkConsistency.enabled()) {
            LoadedChunkConsistency.check(map, gabbro$loaded);
        }
    }
}
