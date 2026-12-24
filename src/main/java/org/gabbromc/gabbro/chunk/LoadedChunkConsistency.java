package org.gabbromc.gabbro.chunk;

import java.util.Map;
import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.pos.ChunkPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.WorldServer;
import net.minecraft.server.world.chunk.provider.ChunkProviderServer;
import org.gabbromc.gabbro.ChunkGenerationCounter;
import org.gabbromc.gabbro.GabbroServer;

/**
 * Opt-in comparison of {@code chunkMap} and the primitive index.
 * Ordinary startup and performance sessions leave it off, so lookups do not walk the map a second time.
 * The check runs only after a mutating redirect, and only when this diagnostic was selected at startup.
 */
public final class LoadedChunkConsistency {
    public static final String PROPERTY = "gabbro.diagnostic.loaded-chunk-consistency";

    private static final Object GATE = new Object();
    private static Boolean effective;
    private static final int PROBE_X = 32;
    private static final int PROBE_Z = 32;

    private LoadedChunkConsistency() {
    }

    public static void select(boolean lookupEnabled) {
        boolean value = parse(System.getProperty(PROPERTY));
        if (value && !lookupEnabled) {
            throw new IllegalStateException(PROPERTY + " requires " + org.gabbromc.gabbro.LoadedChunkLookupFlag.PROPERTY + "=true");
        }
        synchronized (GATE) {
            if (effective == null) {
                effective = value;
                return;
            }
            if (effective.booleanValue() != value) {
                throw new IllegalStateException(PROPERTY + " is already " + effective);
            }
        }
    }

    public static boolean enabled() {
        Boolean value;
        synchronized (GATE) {
            value = effective;
        }
        if (value == null) {
            throw new IllegalStateException(PROPERTY + " has not been selected");
        }
        return value;
    }

    public static void check(Map<?, ?> stored, LoadedChunkTable<?> index) {
        if (stored == null || index == null) {
            throw new IllegalStateException("loaded chunk consistency check is missing a collection");
        }
        int chunkKeys = 0;
        for (Map.Entry<?, ?> entry : stored.entrySet()) {
            if (!(entry.getKey() instanceof ChunkPos pos)) {
                continue;
            }
            chunkKeys++;
            Object indexed = index.get(pos.x, pos.z);
            if (indexed != entry.getValue()) {
                throw new IllegalStateException(
                        "loaded chunk index mismatch at " + pos.x + "," + pos.z);
            }
        }
        if (chunkKeys != index.size()) {
            throw new IllegalStateException(
                    "loaded chunk index size " + index.size() + " does not match map keys " + chunkKeys);
        }
    }

    /**
     * Runs after world init. The ready generation count is logged here, before {@code Done (}.
     * The lifecycle probe runs only when the diagnostic was selected.
     */
    public static void afterWorlds(MinecraftServer server) {
        if (enabled()) {
            exercise(server.getDimensionWorld(0).getChunkProvider());
        }
        ChunkGenerationCounter.log("ready");
    }

    /**
     * Calls {@code unloadAllChunks} on each dimension when the diagnostic is on.
     * That is the upstream clear path. It is not part of a normal shutdown.
     */
    public static void beforeShutdown(MinecraftServer server) {
        if (!enabled()) {
            return;
        }
        for (WorldServer world : server.dimensionWorlds.values()) {
            world.getChunkProvider().unloadAllChunks();
        }
        GabbroServer.LOGGER.info("GABBRO_CHUNK_CONSISTENCY clear=true");
    }

    private static void exercise(ChunkProviderServer chunks) {
        chunks.prepareChunk(new ChunkPos(PROBE_X, PROBE_Z), true);
        if (!chunks.isChunkLoaded(new ChunkPos(PROBE_X, PROBE_Z))) {
            throw new IllegalStateException("consistency probe did not insert chunk " + PROBE_X + "," + PROBE_Z);
        }
        chunks.dropChunk(new ChunkPos(PROBE_X, PROBE_Z));
        for (int attempt = 0; attempt < 20 && chunks.isChunkLoaded(new ChunkPos(PROBE_X, PROBE_Z)); attempt++) {
            chunks.tick();
        }
        if (chunks.isChunkLoaded(new ChunkPos(PROBE_X, PROBE_Z))) {
            throw new IllegalStateException("consistency probe did not remove chunk " + PROBE_X + "," + PROBE_Z);
        }
        chunks.prepareChunk(new ChunkPos(PROBE_X, PROBE_Z), true);
        Chunk reloaded = chunks.provideChunk(new ChunkPos(PROBE_X, PROBE_Z), true);
        if (!chunks.isChunkLoaded(new ChunkPos(PROBE_X, PROBE_Z))) {
            throw new IllegalStateException("consistency probe did not reload chunk " + PROBE_X + "," + PROBE_Z);
        }
        chunks.regenerateChunk(new ChunkPos(PROBE_X, PROBE_Z));
        Chunk regenerated = chunks.provideChunk(new ChunkPos(PROBE_X, PROBE_Z), true);
        if (!chunks.isChunkLoaded(new ChunkPos(PROBE_X, PROBE_Z)) || regenerated == reloaded) {
            throw new IllegalStateException("consistency probe did not regenerate chunk " + PROBE_X + "," + PROBE_Z);
        }
        GabbroServer.LOGGER.info(
                "GABBRO_CHUNK_CONSISTENCY insert=true remove=true reload=true regenerate=true");
    }

    static void resetForTests() {
        synchronized (GATE) {
            effective = null;
        }
    }

    private static boolean parse(String raw) {
        if (raw == null || raw.equals("false")) {
            return false;
        }
        if (raw.equals("true")) {
            return true;
        }
        throw new IllegalArgumentException(PROPERTY + " must be true or false when it is set");
    }
}
