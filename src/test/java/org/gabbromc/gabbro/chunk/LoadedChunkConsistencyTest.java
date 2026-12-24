package org.gabbromc.gabbro.chunk;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.world.pos.ChunkPos;
import org.gabbromc.gabbro.LoadedChunkLookupFlag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LoadedChunkConsistencyTest {
    @AfterEach
    void reset() {
        LoadedChunkLookupFlag.resetForTests();
        LoadedChunkConsistency.resetForTests();
        System.clearProperty(LoadedChunkLookupFlag.PROPERTY);
        System.clearProperty(LoadedChunkConsistency.PROPERTY);
    }

    @Test
    void matchingMembershipAndIdentityPass() {
        LoadedChunkTable<Object> index = new LoadedChunkTable<>();
        Map<Object, Object> stored = new HashMap<>();
        Object chunk = new Object();
        stored.put(new ChunkPos(0, 0), chunk);
        stored.put(new ChunkPos(-1, 4), chunk);
        stored.put("other", "ignored");
        index.put(0, 0, chunk);
        index.put(-1, 4, chunk);
        LoadedChunkConsistency.check(stored, index);
        assertSame(chunk, index.get(0, 0));
    }

    @Test
    void identityRemovalAndSizeMismatchesFail() {
        LoadedChunkTable<Object> index = new LoadedChunkTable<>();
        Map<Object, Object> stored = new HashMap<>();
        Object first = new Object();
        Object second = new Object();
        stored.put(new ChunkPos(3, -8), first);
        index.put(3, -8, second);
        assertThrows(IllegalStateException.class, () -> LoadedChunkConsistency.check(stored, index));

        index.put(3, -8, first);
        index.put(9, 9, first);
        assertEquals(2, index.size());
        assertThrows(IllegalStateException.class, () -> LoadedChunkConsistency.check(stored, index));

        index.remove(9, 9);
        stored.put(new ChunkPos(1, 1), first);
        assertThrows(IllegalStateException.class, () -> LoadedChunkConsistency.check(stored, index));
    }

    @Test
    void diagnosticRequiresTheLookupTransformation() {
        System.setProperty(LoadedChunkConsistency.PROPERTY, "true");
        assertThrows(IllegalStateException.class, () -> LoadedChunkConsistency.select(false));

        System.setProperty(LoadedChunkLookupFlag.PROPERTY, "true");
        LoadedChunkLookupFlag.select();
        LoadedChunkConsistency.select(true);
        assertEquals(true, LoadedChunkConsistency.enabled());

        LoadedChunkConsistency.resetForTests();
        System.setProperty(LoadedChunkConsistency.PROPERTY, "false");
        LoadedChunkConsistency.select(true);
        assertEquals(false, LoadedChunkConsistency.enabled());
        System.setProperty(LoadedChunkConsistency.PROPERTY, "yes");
        LoadedChunkConsistency.resetForTests();
        assertThrows(IllegalArgumentException.class, () -> LoadedChunkConsistency.select(true));
    }
}
