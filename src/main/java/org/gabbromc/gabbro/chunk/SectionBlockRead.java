package org.gabbromc.gabbro.chunk;

import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.chunk.ChunkSection;
import net.minecraft.core.world.pos.ChunkTilePosc;

/**
 * The block id {@code Chunk.getBlockId(ChunkTilePosc)} returns, without allocating a section position.
 * Call order matches the pinned method: {@code inBounds}, then {@code getSection(ChunkTilePosc)},
 * then {@code x}, {@code y}, and {@code z}.
 */
public final class SectionBlockRead {
    public static final int BLOCK_ID_MASK = 16383;
    public static final int SECTION_EDGE = 16;

    private SectionBlockRead() {
    }

    public static int blockId(Chunk chunk, ChunkTilePosc pos) {
        if (!pos.inBounds()) {
            return 0;
        }
        ChunkSection section = chunk.getSection(pos);
        return blockId(section, pos.x(), pos.y(), pos.z());
    }

    /**
     * A null section throws {@link NullPointerException}, as the original {@code invokevirtual} does.
     * A null {@code blocks} array returns 0. The id is the stored short masked with {@code 16383}.
     */
    public static int blockId(ChunkSection section, int x, int y, int z) {
        short[] blocks = section.blocks;
        if (blocks == null) {
            return 0;
        }
        return blocks[index(local(x), local(y), local(z))] & BLOCK_ID_MASK;
    }

    /**
     * Low four bits. For a divisor of 16 this is {@link Integer#remainderUnsigned(int, int)}.
     */
    public static int local(int component) {
        return component & (SECTION_EDGE - 1);
    }

    public static int index(int x, int y, int z) {
        return y * SECTION_EDGE * SECTION_EDGE + z * SECTION_EDGE + x;
    }
}
