package org.gabbromc.gabbro;

/**
 * Packed chunk coordinates. Each signed 32-bit pair maps to one long and back:
 * the high 32 bits are {@code x} and the low 32 bits are {@code z}.
 */
public final class ChunkKeys {
    private ChunkKeys() {
    }

    public static long pack(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    public static int x(long key) {
        return (int) (key >> 32);
    }

    public static int z(long key) {
        return (int) key;
    }

    /**
     * Block coordinate to chunk coordinate. {@code ChunkPos(TilePosc)} arithmetic-shifts
     * the block coordinates by 4, which is floor division by 16 for every {@code int}.
     */
    public static int blockToChunk(int block) {
        return block >> 4;
    }
}
