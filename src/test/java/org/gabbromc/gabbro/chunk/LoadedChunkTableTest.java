package org.gabbromc.gabbro.chunk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.gabbromc.gabbro.ChunkKeys;
import org.junit.jupiter.api.Test;

class LoadedChunkTableTest {
    @Test
    void hitMissInsertReplaceRemoveAndReloadKeepIdentity() {
        LoadedChunkTable<Object> table = new LoadedChunkTable<>();
        Object first = new Object();
        Object replacement = new Object();
        Object reloaded = new Object();

        assertNull(table.get(0, 0));
        assertFalse(table.contains(0, 0));
        assertNull(table.put(0, 0, first));
        assertSame(first, table.get(0, 0));
        assertTrue(table.contains(0, 0));
        assertSame(first, table.put(0, 0, first));
        assertEquals(1, table.size());

        assertSame(first, table.put(0, 0, replacement));
        assertSame(replacement, table.get(0, 0));
        assertFalse(table.values().contains(first));

        assertSame(replacement, table.remove(0, 0));
        assertNull(table.get(0, 0));
        assertNull(table.remove(0, 0));
        assertNull(table.put(0, 0, reloaded));
        assertSame(reloaded, table.get(0, 0));
        assertEquals(1, table.values().size());
        assertSame(reloaded, table.values().get(0));
    }

    @Test
    void clearDropsEveryCoordinateIncludingExtremes() {
        LoadedChunkTable<String> table = new LoadedChunkTable<>();
        table.put(0, 0, "origin");
        table.put(-1, -1, "negative");
        table.put(Integer.MIN_VALUE, Integer.MAX_VALUE, "low-high");
        table.put(Integer.MAX_VALUE, Integer.MIN_VALUE, "high-low");
        assertEquals(4, table.size());
        assertSame("low-high", table.get(Integer.MIN_VALUE, Integer.MAX_VALUE));
        table.clear();
        assertEquals(0, table.size());
        assertNull(table.get(0, 0));
        assertNull(table.get(Integer.MIN_VALUE, Integer.MAX_VALUE));
        assertFalse(table.contains(Integer.MAX_VALUE, Integer.MIN_VALUE));
    }

    @Test
    void nullChunkIsRejectedAndSeparateTablesDoNotShare() {
        LoadedChunkTable<Object> left = new LoadedChunkTable<>();
        LoadedChunkTable<Object> right = new LoadedChunkTable<>();
        Object chunk = new Object();
        left.put(3, -4, chunk);
        assertNull(right.get(3, -4));
        assertThrows(NullPointerException.class, () -> left.put(1, 1, null));
        assertEquals(1, left.size());
        assertSame(chunk, left.get(3, -4));
    }

    @Test
    void operationSequenceMatchesAPackedReferenceMap() {
        LoadedChunkTable<Object> table = new LoadedChunkTable<>();
        Map<Long, Object> reference = new HashMap<>();
        Random random = new Random(801);
        int[] coordinates = {0, 1, -1, 8, -8, 441, -441, Integer.MIN_VALUE, Integer.MAX_VALUE};
        for (int step = 0; step < 400; step++) {
            int x = coordinates[random.nextInt(coordinates.length)];
            int z = coordinates[random.nextInt(coordinates.length)];
            int action = random.nextInt(5);
            if (action == 0) {
                Object chunk = new Object();
                assertSame(reference.put(ChunkKeys.pack(x, z), chunk), table.put(x, z, chunk));
            } else if (action == 1) {
                assertSame(reference.remove(ChunkKeys.pack(x, z)), table.remove(x, z));
            } else if (action == 2) {
                assertSame(reference.get(ChunkKeys.pack(x, z)), table.get(x, z));
                assertEquals(reference.containsKey(ChunkKeys.pack(x, z)), table.contains(x, z));
            } else if (action == 3) {
                reference.clear();
                table.clear();
            } else if (reference.containsKey(ChunkKeys.pack(x, z))) {
                Object again = reference.get(ChunkKeys.pack(x, z));
                assertSame(again, table.put(x, z, again));
            }
            assertEquals(reference.size(), table.size());
            assertEquals(new HashSet<>(reference.values()), new HashSet<>(table.values()));
            assertEquals(reference.size(), distinctIdentities(table.values()));
        }
    }

    private static int distinctIdentities(List<Object> values) {
        return new IdentityHashMap<Object, Boolean>() {
            {
                for (Object value : values) {
                    put(value, Boolean.TRUE);
                }
            }
        }.size();
    }
}
