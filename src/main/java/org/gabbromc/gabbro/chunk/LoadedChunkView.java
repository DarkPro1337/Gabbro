package org.gabbromc.gabbro.chunk;

import net.minecraft.core.world.chunk.Chunk;

/**
 * Coordinate lookup added to {@code ChunkProviderServer} only while the optimization is applied.
 */
public interface LoadedChunkView {
    Chunk gabbro$loadedOrNull(int chunkX, int chunkZ);

    boolean gabbro$isLoaded(int chunkX, int chunkZ);
}
