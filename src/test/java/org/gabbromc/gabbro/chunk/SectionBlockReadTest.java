package org.gabbromc.gabbro.chunk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.util.helper.Direction;
import net.minecraft.core.world.chunk.Chunk;
import net.minecraft.core.world.chunk.ChunkSection;
import net.minecraft.core.world.pos.ChunkPos;
import net.minecraft.core.world.pos.ChunkSectionTilePos;
import net.minecraft.core.world.pos.ChunkTilePos;
import net.minecraft.core.world.pos.ChunkTilePosc;
import org.joml.Vector3ic;
import org.junit.jupiter.api.Test;

/**
 * Compares {@link SectionBlockRead} with the untransformed server methods.
 * The unit-test classpath does not apply the mixin, so {@code Chunk.getBlockId} here is the original.
 * The mixin forwards to the same {@link SectionBlockRead} method.
 */
class SectionBlockReadTest {
    private static final int LCG_INCREMENT = 1013904223;
    private static final int SECTIONS = 16;
    private static final int SPEED = 3;

    @Test
    void maskedLocalCoordinatesMatchRemainderUnsigned() {
        assertEquals(Integer.remainderUnsigned(0, 16), SectionBlockRead.local(0));
        assertEquals(Integer.remainderUnsigned(15, 16), SectionBlockRead.local(15));
        assertEquals(Integer.remainderUnsigned(16, 16), SectionBlockRead.local(16));
        assertEquals(Integer.remainderUnsigned(-1, 16), SectionBlockRead.local(-1));
        assertEquals(Integer.remainderUnsigned(-16, 16), SectionBlockRead.local(-16));
        assertEquals(Integer.remainderUnsigned(-17, 16), SectionBlockRead.local(-17));
        assertEquals(Integer.remainderUnsigned(Integer.MIN_VALUE, 16), SectionBlockRead.local(Integer.MIN_VALUE));
        assertEquals(Integer.remainderUnsigned(Integer.MAX_VALUE, 16), SectionBlockRead.local(Integer.MAX_VALUE));
        for (int value = -4096; value <= 4096; value++) {
            assertEquals(Integer.remainderUnsigned(value, 16), SectionBlockRead.local(value), Integer.toString(value));
        }
        for (int value = Integer.MIN_VALUE; value < Integer.MIN_VALUE + 64; value++) {
            assertEquals(Integer.remainderUnsigned(value, 16), SectionBlockRead.local(value), Integer.toString(value));
        }
        for (int value = Integer.MAX_VALUE - 64; value >= 0 && value <= Integer.MAX_VALUE; value++) {
            assertEquals(Integer.remainderUnsigned(value, 16), SectionBlockRead.local(value), Integer.toString(value));
            if (value == Integer.MAX_VALUE) {
                break;
            }
        }
        for (int value = -1_048_576; value <= 1_048_576; value += 16) {
            assertEquals(0, SectionBlockRead.local(value));
            assertEquals(Integer.remainderUnsigned(value - 1, 16), SectionBlockRead.local(value - 1));
            assertEquals(Integer.remainderUnsigned(value + 1, 16), SectionBlockRead.local(value + 1));
        }
    }

    @Test
    @SuppressWarnings("deprecation")
    void sectionReadsMatchTheOriginalMethod() throws Exception {
        Chunk chunk = paintedChunk();
        int[][] points = {
                {0, 0, 0},
                {15, 15, 15},
                {0, 16, 0},
                {15, 31, 15},
                {1, 17, 2},
                {8, 128, 8},
                {0, 255, 15},
                {7, 140, 0},
                {0, -1, 0},
                {0, 256, 0},
                {0, Integer.MIN_VALUE, 0},
                {Integer.MIN_VALUE, 64, Integer.MAX_VALUE},
                {-1, 64, -17},
                {16, 16, 16}
        };
        for (int[] point : points) {
            ChunkTilePos pos = new ChunkTilePos(point[0], point[1], point[2]);
            assertEquals(chunk.getBlockId(pos), SectionBlockRead.blockId(chunk, pos), pos.x + "," + pos.y + "," + pos.z);
            assertEquals(chunk.getBlockID(point[0], point[1], point[2]), chunk.getBlockId(pos));
        }
        assertEquals(0, SectionBlockRead.blockId(chunk, new ChunkTilePos(0, -1, 0)));
        assertEquals(0, SectionBlockRead.blockId(chunk, new ChunkTilePos(0, 256, 0)));

        RawPos outside = new RawPos(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, false, 99);
        assertEquals(0, chunk.getBlockId(outside));
        assertEquals(0, SectionBlockRead.blockId(chunk, outside));

        RawPos negative = new RawPos(-1, -17, 16, true, 0);
        assertEquals(chunk.getBlockId(negative), SectionBlockRead.blockId(chunk, negative));
        RawPos extremes = new RawPos(Integer.MIN_VALUE, Integer.MAX_VALUE, -16, true, 0);
        assertEquals(chunk.getBlockId(extremes), SectionBlockRead.blockId(chunk, extremes));

        ChunkSection section = chunk.getSection(0);
        assertEquals(0, section.blocks[0] & SectionBlockRead.BLOCK_ID_MASK);
        assertEquals(51, section.getBlockId(new ChunkSectionTilePos(1, 0, 0)));
        assertEquals(51, SectionBlockRead.blockId(section, 1, 0, 0));
        assertEquals(16383, section.getBlockId(new ChunkSectionTilePos(15, 15, 15)));
        assertEquals(16383, SectionBlockRead.blockId(section, 15, 15, 15));
        assertEquals(0, section.getBlockId(new ChunkSectionTilePos(2, 0, 0)));
        assertEquals(0, SectionBlockRead.blockId(section, 2, 16, -16));

        short[] saved = section.blocks;
        section.blocks = null;
        ChunkTilePos air = new ChunkTilePos(3, 4, 5);
        assertEquals(0, chunk.getBlockId(air));
        assertEquals(0, SectionBlockRead.blockId(chunk, air));
        assertEquals(0, SectionBlockRead.blockId(section, 3, 4, 5));
        section.blocks = saved;

        section.blocks = new short[] {51};
        ChunkTilePos out = new ChunkTilePos(1, 0, 0);
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> chunk.getBlockId(out));
        assertThrows(ArrayIndexOutOfBoundsException.class, () -> SectionBlockRead.blockId(chunk, out));
        section.blocks = saved;

        ChunkSection[] sections = sections(chunk);
        ChunkSection removed = sections[4];
        sections[4] = null;
        ChunkTilePos missing = new ChunkTilePos(1, 64, 2);
        assertThrows(NullPointerException.class, () -> chunk.getBlockId(missing));
        assertThrows(NullPointerException.class, () -> SectionBlockRead.blockId(chunk, missing));
        sections[4] = removed;

        RawPos badSection = new RawPos(0, 0, 0, true, 20);
        Class<?> original = assertThrows(Throwable.class, () -> chunk.getBlockId(badSection)).getClass();
        Class<?> optimized = assertThrows(Throwable.class, () -> SectionBlockRead.blockId(chunk, badSection)).getClass();
        assertEquals(original, optimized);
        assertTrue(original == AssertionError.class || original == ArrayIndexOutOfBoundsException.class);
    }

    @Test
    void randomTickSamplesKeepTheOriginalBlockIds() {
        Chunk chunk = paintedChunk();
        int[] starts = {0, 1, -1, 0x12345678, Integer.MIN_VALUE, Integer.MAX_VALUE};
        for (int start : starts) {
            List<Integer> original = new ArrayList<>();
            List<Integer> optimized = new ArrayList<>();
            Set<Integer> sections = new HashSet<>();
            int lcg = start;
            for (int section = 0; section < SECTIONS; section++) {
                for (int sample = 0; sample < SPEED; sample++) {
                    lcg = lcg * 3 + LCG_INCREMENT;
                    int shifted = lcg >> 2;
                    int x = shifted & 15;
                    int z = (shifted / 256) & 15;
                    int y = (shifted / 4096 & 15) + section * 16;
                    sections.add(y >> 4);
                    ChunkTilePos pos = new ChunkTilePos(x, y, z);
                    original.add(chunk.getBlockId(pos));
                    optimized.add(SectionBlockRead.blockId(chunk, pos));
                }
            }
            assertEquals(original, optimized, "updateLCG start " + start);
            assertEquals(SECTIONS, sections.size());
            assertTrue(original.contains(0));
            assertTrue(original.stream().anyMatch(id -> id > 255));
        }
    }

    private static Chunk paintedChunk() {
        Chunk chunk = new Chunk(null, new ChunkPos(0, 0));
        for (int sectionIndex = 0; sectionIndex < SECTIONS; sectionIndex++) {
            ChunkSection section = chunk.getSection(sectionIndex);
            if (sectionIndex == 5) {
                section.blocks = null;
                continue;
            }
            short[] blocks = new short[4096];
            for (int index = 0; index < blocks.length; index++) {
                blocks[index] = (short) (0x4000 | ((sectionIndex + 1) * 251 + index));
            }
            section.blocks = blocks;
        }
        ChunkSection first = chunk.getSection(0);
        first.blocks[0] = 0;
        first.blocks[1] = 51;
        first.blocks[2] = 0x4000;
        first.blocks[4095] = (short) 0xFFFF;
        return chunk;
    }

    private static ChunkSection[] sections(Chunk chunk) throws Exception {
        Field field = Chunk.class.getDeclaredField("sections");
        field.setAccessible(true);
        return (ChunkSection[]) field.get(chunk);
    }

    private static final class RawPos implements ChunkTilePosc {
        private final int x;
        private final int y;
        private final int z;
        private final boolean inside;
        private final int section;

        private RawPos(int x, int y, int z, boolean inside, int section) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.inside = inside;
            this.section = section;
        }

        @Override
        public int x() {
            return x;
        }

        @Override
        public int y() {
            return y;
        }

        @Override
        public int z() {
            return z;
        }

        @Override
        public boolean inBounds() {
            return inside;
        }

        @Override
        public int getSectionIndex() {
            return section;
        }

        @Override
        public boolean equals(int x, int y, int z) {
            throw new UnsupportedOperationException();
        }

        @Override
        public double distance(ChunkTilePosc other) {
            throw new UnsupportedOperationException();
        }

        @Override
        public double distanceSquared(ChunkTilePosc other) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos add(int x, int y, int z, ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos add(Vector3ic vector, ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos add(Direction direction, ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos sub(int x, int y, int z, ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos sub(Vector3ic vector, ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos sub(Direction direction, ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos up(ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos down(ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos north(ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos south(ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos west(ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ChunkTilePos east(ChunkTilePos dest) {
            throw new UnsupportedOperationException();
        }
    }
}
