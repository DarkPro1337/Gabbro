package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ChunkKeysTest {
    @Test
    void roundTripCoversSignsAndExtremes() {
        int[] samples = {
            0,
            1,
            -1,
            2,
            -2,
            15,
            16,
            -15,
            -16,
            -17,
            127,
            -128,
            10_000,
            -10_000,
            Integer.MAX_VALUE,
            Integer.MIN_VALUE,
            Integer.MAX_VALUE - 1,
            Integer.MIN_VALUE + 1
        };
        Set<Long> seen = new HashSet<>();
        for (int x : samples) {
            for (int z : samples) {
                long key = ChunkKeys.pack(x, z);
                assertEquals(x, ChunkKeys.x(key));
                assertEquals(z, ChunkKeys.z(key));
                seen.add(key);
            }
        }
        assertEquals(samples.length * samples.length, seen.size());
    }

    @Test
    void nearbyGridHasNoPackedCollisions() {
        Set<Long> seen = new HashSet<>();
        for (int x = -64; x <= 64; x++) {
            for (int z = -64; z <= 64; z++) {
                seen.add(ChunkKeys.pack(x, z));
            }
        }
        assertEquals(129 * 129, seen.size());
    }

    @Test
    void oppositeCornersStayDistinct() {
        long northeast = ChunkKeys.pack(Integer.MAX_VALUE, Integer.MAX_VALUE);
        long southwest = ChunkKeys.pack(Integer.MIN_VALUE, Integer.MIN_VALUE);
        long northwest = ChunkKeys.pack(Integer.MIN_VALUE, Integer.MAX_VALUE);
        long southeast = ChunkKeys.pack(Integer.MAX_VALUE, Integer.MIN_VALUE);
        assertNotEquals(northeast, southwest);
        assertNotEquals(northeast, northwest);
        assertNotEquals(northeast, southeast);
        assertNotEquals(southwest, northwest);
        assertEquals(Integer.MIN_VALUE, ChunkKeys.x(southwest));
        assertEquals(Integer.MIN_VALUE, ChunkKeys.z(southwest));
        assertEquals(Integer.MAX_VALUE, ChunkKeys.z(northwest));
    }

    @Test
    void blockShiftMatchesFloorDivisionIncludingNegatives() {
        assertEquals(0, ChunkKeys.blockToChunk(0));
        assertEquals(0, ChunkKeys.blockToChunk(15));
        assertEquals(1, ChunkKeys.blockToChunk(16));
        assertEquals(-1, ChunkKeys.blockToChunk(-1));
        assertEquals(-1, ChunkKeys.blockToChunk(-16));
        assertEquals(-2, ChunkKeys.blockToChunk(-17));
        for (int block = -100_000; block <= 100_000; block++) {
            assertEquals(Math.floorDiv(block, 16), ChunkKeys.blockToChunk(block));
        }
        for (long block = Integer.MIN_VALUE; block <= Integer.MAX_VALUE; block += 10_007) {
            int value = (int) block;
            assertEquals(Math.floorDiv(value, 16), ChunkKeys.blockToChunk(value));
        }
        assertEquals(Math.floorDiv(Integer.MIN_VALUE, 16), ChunkKeys.blockToChunk(Integer.MIN_VALUE));
        assertEquals(Math.floorDiv(Integer.MAX_VALUE, 16), ChunkKeys.blockToChunk(Integer.MAX_VALUE));
    }
}
