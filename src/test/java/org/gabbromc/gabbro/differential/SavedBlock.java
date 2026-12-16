package org.gabbromc.gabbro.differential;

import com.mojang.nbt.NbtIo;
import com.mojang.nbt.tags.CompoundTag;
import java.io.DataInputStream;
import java.nio.file.Path;
import net.minecraft.core.world.chunk.ChunkSection;
import net.minecraft.core.world.pos.ChunkSectionTilePos;
import net.minecraft.core.world.chunk.reader.ChunkReader;
import net.minecraft.core.world.chunk.reader.ChunkReaderLegacy;
import net.minecraft.core.world.chunk.reader.ChunkReaderVersion1;
import net.minecraft.core.world.chunk.reader.ChunkReaderVersion2;
import net.minecraft.core.world.chunk.reader.ChunkReaderVersion3;
import net.minecraft.core.world.data.ChunkUnsignedByteArray;
import net.minecraft.core.world.save.mcregion.RegionFile;
import org.gabbromc.gabbro.ChunkKeys;

/**
 * Reads one saved block with the server JAR's region and chunk readers.
 * A missing section is air, id 0 and metadata 0, which is the section reader's empty result.
 * Light, biomes, entities, and timestamps are not read.
 */
public final class SavedBlock {
    public final int id;
    public final int metadata;

    private SavedBlock(int id, int metadata) {
        this.id = id;
        this.metadata = metadata;
    }

    public static SavedBlock read(Path world, int x, int y, int z) {
        if (y < 0 || y >= 256) {
            throw new IllegalArgumentException("saved block y is outside a section");
        }
        int chunkX = ChunkKeys.blockToChunk(x);
        int chunkZ = ChunkKeys.blockToChunk(z);
        Path region = world.resolve("dimensions/0/region")
                .resolve("r." + (chunkX >> 5) + "." + (chunkZ >> 5) + ".mcr");
        if (!region.toFile().isFile()) {
            throw new IllegalStateException("saved region is missing at " + region);
        }
        RegionFile file = new RegionFile(region.toFile());
        try {
            DataInputStream input = file.getChunkDataInputStream(chunkX & 31, chunkZ & 31);
            if (input == null) {
                throw new IllegalStateException("saved chunk is missing at " + chunkX + "," + chunkZ);
            }
            try (DataInputStream stream = input) {
                CompoundTag root = NbtIo.read(stream);
                if (root == null || !root.containsKey("Level")) {
                    throw new IllegalStateException("saved chunk has no Level tag");
                }
                CompoundTag level = root.getCompound("Level");
                int version = level.getIntegerOrDefault("Version", -1);
                ChunkReader reader = reader(level, version);
                int section = y >> 4;
                short[] blocks = reader.getBlocks(section);
                if (blocks == null) {
                    return new SavedBlock(0, 0);
                }
                int localX = x & 15;
                int localY = y & 15;
                int localZ = z & 15;
                int index = ChunkSection.makeBlockIndex(new ChunkSectionTilePos(localX, localY, localZ));
                if (index < 0 || index >= blocks.length) {
                    throw new IllegalStateException("saved block index is outside the section");
                }
                ChunkUnsignedByteArray data = reader.getData(section);
                if (data == null) {
                    throw new IllegalStateException("saved section has blocks and no metadata");
                }
                return new SavedBlock(blocks[index] & 16383, data.get(localX, localY, localZ));
            }
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("saved chunk could not be read at " + region);
        } finally {
            try {
                file.close();
            } catch (java.io.IOException exception) {
                throw new IllegalStateException("saved region could not be closed at " + region);
            }
        }
    }

    private static ChunkReader reader(CompoundTag level, int version) {
        return switch (version) {
            case 1 -> new ChunkReaderVersion1(level);
            case 2 -> new ChunkReaderVersion2(level);
            case 3 -> new ChunkReaderVersion3(level);
            default -> new ChunkReaderLegacy(level);
        };
    }
}
