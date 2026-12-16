package org.gabbromc.gabbro.chunk;

import net.minecraft.core.world.WorldSource;
import net.minecraft.core.world.pos.TilePosc;
import org.gabbromc.gabbro.ChunkKeys;

/**
 * Loaded-chunk answer for {@code World.isBlockLoaded(TilePosc)} when the provider
 * implements {@link LoadedChunkView}. Bounds stay on {@link TilePosc#inBounds}.
 * Chunk coordinates stay on {@link ChunkKeys#blockToChunk}, the arithmetic shift of 4.
 */
public final class BlockLoadedAnswer {
    private BlockLoadedAnswer() {
    }

    public static boolean fromView(LoadedChunkView view, TilePosc position, WorldSource world) {
        if (!position.inBounds(world)) {
            return false;
        }
        return view.gabbro$isLoaded(ChunkKeys.blockToChunk(position.x()), ChunkKeys.blockToChunk(position.z()));
    }
}
