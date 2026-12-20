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
        store.drainPeriod();
        assertTrue(store.shouldLog());
    }

    @Test
    void drainingAPeriodLetsLaterEventsStoreWithoutClearingLifetimeOmissions() {
        SlowTickStore store = new SlowTickStore();
        SlowTickStore.Record record = new SlowTickStore.Record();
        record.longInterval = true;
        for (int i = 0; i < SlowTickStore.CAPACITY + 3; i++) {
            record.sequence = i + 1L;
            store.offer(record);
        }
        assertEquals(3, store.omitted());
        assertEquals(SlowTickStore.CAPACITY, store.size());
        store.drainPeriod();
        assertEquals(0, store.size());
        assertEquals(3, store.omitted());
        assertEquals(0, store.periodOmitted());
        record.sequence = 100L;
        assertTrue(store.offer(record));
        assertEquals(1, store.size());
        assertEquals(SlowTickStore.CAPACITY + 4, store.seen());
    }

    @Test
    void aLaterSlowTickReplacesAStoredLongIntervalWhenTheStoreIsFull() {
        SlowTickStore store = new SlowTickStore();
        SlowTickStore.Record interval = new SlowTickStore.Record();
        interval.longInterval = true;
        for (int i = 0; i < SlowTickStore.CAPACITY; i++) {
            interval.sequence = i + 1L;
            assertTrue(store.offer(interval));
        }
        SlowTickStore.Record slow = new SlowTickStore.Record();
        slow.slowTick = true;
        slow.sequence = 99L;
        assertTrue(store.offer(slow));
        assertEquals(SlowTickStore.CAPACITY, store.size());
        assertEquals(1, store.sampled());
        assertEquals(1, store.periodLongSampled());
        assertEquals(1, store.periodSlowStored());
        assertEquals(SlowTickStore.CAPACITY - 1, store.periodLongStored());
        assertTrue(store.record(0).slowTick);
        assertEquals(99L, store.record(0).sequence);
        SlowTickStore.Record laterInterval = new SlowTickStore.Record();
        laterInterval.longInterval = true;
        laterInterval.sequence = 100L;
        assertFalse(store.offer(laterInterval));
        assertEquals(1, store.periodLongOmitted());
    }
}
