package org.gabbromc.gabbro.mixin;

import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.generate.chunk.ChunkGenerator;
import org.gabbromc.gabbro.ChunkGenerationCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Counts terrain generation. Loading a chunk from a region file does not enter this method. */
@Mixin(value = ChunkGenerator.class, remap = false)
abstract class ChunkGeneratorMixin {
    @Inject(
            method = "generate(II)Lnet/minecraft/core/world/chunk/Chunk;",
            at = @At("HEAD"),
            require = 1,
            expect = 1,
            allow = 1,
            remap = false)
    private void gabbro$countGeneration(int chunkX, int chunkZ, CallbackInfoReturnable<Chunk> callback) {
        ChunkGenerationCounter.record();
    }
}
