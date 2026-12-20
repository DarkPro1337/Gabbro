package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SlowTickStoreTest {
    @Test
    void aFullStoreCountsOmissionsInsteadOfOverwriting() {
        SlowTickStore store = new SlowTickStore();
        SlowTickStore.Record record = new SlowTickStore.Record();
        record.sequence = 1L;
        for (int i = 0; i < SlowTickStore.CAPACITY; i++) {
            record.sequence = i + 1L;
            assertTrue(store.offer(record));
        }
        record.sequence = 99L;
        assertFalse(store.offer(record));
        assertEquals(SlowTickStore.CAPACITY, store.size());
        assertEquals(1, store.omitted());
        assertEquals(SlowTickStore.CAPACITY + 1, store.seen());
        assertEquals(1L, store.record(0).sequence);
        assertEquals(SlowTickStore.CAPACITY, store.record(SlowTickStore.CAPACITY - 1).sequence);
    }

    @Test
    void logBudgetStopsAfterTheLimit() {
        SlowTickStore store = new SlowTickStore();
        for (int i = 0; i < SlowTickStore.LOG_LIMIT; i++) {
            assertTrue(store.shouldLog());
        }
        assertFalse(store.shouldLog());
        store.resetPeriodLogs();
        assertTrue(store.shouldLog());
    }
}
