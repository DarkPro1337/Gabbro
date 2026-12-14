package org.gabbromc.gabbro.chunk;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import org.gabbromc.gabbro.ChunkKeys;

/**
 * Loaded chunks keyed by packed coordinates. One table belongs to one chunk provider.
 * The map is not thread-safe. Callers use the same thread that owns that provider.
 * Iteration order is not the save order; saves walk the provider's chunk list.
 */
public final class LoadedChunkTable<T> {
    private final Long2ObjectOpenHashMap<T> chunks = new Long2ObjectOpenHashMap<>();

    public T get(int x, int z) {
        return chunks.get(ChunkKeys.pack(x, z));
    }

    public boolean contains(int x, int z) {
        return chunks.containsKey(ChunkKeys.pack(x, z));
    }

    public T put(int x, int z, T chunk) {
        if (chunk == null) {
            throw new NullPointerException("loaded chunk");
        }
        return chunks.put(ChunkKeys.pack(x, z), chunk);
    }

    public T remove(int x, int z) {
        return chunks.remove(ChunkKeys.pack(x, z));
    }

    public void clear() {
        chunks.clear();
    }

    public int size() {
        return chunks.size();
    }

    public List<T> values() {
        return new ArrayList<>(chunks.values());
    }
}
