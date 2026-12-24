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
            assertTrue(store.offer(record) >= 0);
        }
        record.sequence = 99L;
        assertEquals(-1, store.offer(record));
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
            assertTrue(store.shouldLog(true));
        }
        assertFalse(store.shouldLog(true));
        store.drainPeriod();
        assertTrue(store.shouldLog(true));
        store.drainPeriod();
        for (int i = 0; i < SlowTickStore.LONG_LOG_LIMIT; i++) {
            assertTrue(store.shouldLog(false));
        }
        assertFalse(store.shouldLog(false));
        assertTrue(store.shouldFlush(false));
        assertTrue(store.shouldLog(true));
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
        assertTrue(store.offer(record) >= 0);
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
            assertTrue(store.offer(interval) >= 0);
        }
        SlowTickStore.Record slow = new SlowTickStore.Record();
        slow.slowTick = true;
        slow.sequence = 99L;
        assertTrue(store.offer(slow) >= 0);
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
        assertEquals(-1, store.offer(laterInterval));
        assertEquals(1, store.periodLongOmitted());
    }

    @Test
    void unpublishedStoredRecordsAreFoundSlowTicksFirst() {
        SlowTickStore store = new SlowTickStore();
        SlowTickStore.Record interval = new SlowTickStore.Record();
        interval.longInterval = true;
        interval.sequence = 1L;
        int intervalIndex = store.offer(interval);
        assertTrue(intervalIndex >= 0);
        assertTrue(store.shouldLog(false));
        store.markPublished(intervalIndex);

        SlowTickStore.Record unpublishedInterval = new SlowTickStore.Record();
        unpublishedInterval.longInterval = true;
        unpublishedInterval.sequence = 2L;
        assertTrue(store.offer(unpublishedInterval) >= 0);

        SlowTickStore.Record slow = new SlowTickStore.Record();
        slow.slowTick = true;
        slow.sequence = 3L;
        int slowIndex = store.offer(slow);
        assertTrue(slowIndex >= 0);
        assertEquals(slowIndex, store.unpublishedIndex(true));
        assertEquals(1, store.unpublishedIndex(false));
        store.markPublished(slowIndex);
        assertEquals(-1, store.unpublishedIndex(true));
        store.drainPeriod();
        assertEquals(-1, store.unpublishedIndex(true));
        assertEquals(-1, store.unpublishedIndex(false));
    }
}
