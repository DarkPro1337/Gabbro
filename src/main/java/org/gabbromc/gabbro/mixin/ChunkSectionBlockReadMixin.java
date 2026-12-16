package org.gabbromc.gabbro.mixin;

import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.pos.ChunkTilePosc;
import org.gabbromc.gabbro.chunk.SectionBlockRead;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/**
 * Replaces {@code Chunk.getBlockId(ChunkTilePosc)} when the section-block-read flag is on.
 * The original body is one bounds check, one section lookup, and one {@code ChunkSectionTilePos}.
 * An inject would allocate a callback. A constructor redirect must still return a section position.
 * The overwrite forwards to {@link SectionBlockRead}, which keeps the original call order.
 * {@code GabbroMixinPlugin} refuses to apply it when the pinned instruction shape has changed.
 */
@Mixin(value = Chunk.class, remap = false)
abstract class ChunkSectionBlockReadMixin {
    @Overwrite(remap = false)
    public int getBlockId(ChunkTilePosc pos) {
        return SectionBlockRead.blockId((Chunk) (Object) this, pos);
    }
}
