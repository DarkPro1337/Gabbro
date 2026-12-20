package org.gabbromc.gabbro;

/**
 * Bounded slow-tick and long-interval records. Ordinary ticks do not allocate a record object
 * and do not log. When the store is full, later events increment {@link #omitted()} instead of
 * overwriting an earlier record.
 */
public final class SlowTickStore {
    public static final int CAPACITY = 32;
    public static final int LOG_LIMIT = 16;

    private final Record[] records = new Record[CAPACITY];
    private int size;
    private int logged;
    private int omitted;
    private int seen;

    public SlowTickStore() {
        for (int i = 0; i < CAPACITY; i++) {
            records[i] = new Record();
        }
    }

    public boolean offer(Record source) {
        seen++;
        if (size == CAPACITY) {
            omitted++;
            return false;
        }
        records[size].copyFrom(source);
        size++;
        return true;
    }

    public boolean shouldLog() {
        if (logged >= LOG_LIMIT) {
            return false;
        }
        logged++;
        return true;
    }

    public int size() {
        return size;
    }

    public int seen() {
        return seen;
    }

    public int omitted() {
        return omitted;
    }

    public int logged() {
        return logged;
    }

    public Record record(int index) {
        return records[index];
    }

    public void resetPeriodLogs() {
        logged = 0;
    }

    public void clear() {
        size = 0;
        logged = 0;
        omitted = 0;
        seen = 0;
    }

    public static final class Record {
        public long sequence;
        public long wallClockMs;
        public long nanoTime;
        public long activeNanos;
        public long intervalNanos;
        public boolean intervalPresent;
        public long sleepNanos;
        public long networkOuterNanos;
        public long sendChunksNanos;
        public boolean slowTick;
        public boolean longInterval;
        public final long[] inclusiveNanos = new long[TickPhase.values().length];
        public final long[] exclusiveNanos = new long[TickPhase.values().length];
        public final int[] counts = new int[TickPhase.values().length];
        public int incompletePhases;

        void copyFrom(Record source) {
            sequence = source.sequence;
            wallClockMs = source.wallClockMs;
            nanoTime = source.nanoTime;
            activeNanos = source.activeNanos;
            intervalNanos = source.intervalNanos;
            intervalPresent = source.intervalPresent;
            sleepNanos = source.sleepNanos;
            networkOuterNanos = source.networkOuterNanos;
            sendChunksNanos = source.sendChunksNanos;
            slowTick = source.slowTick;
            longInterval = source.longInterval;
            System.arraycopy(source.inclusiveNanos, 0, inclusiveNanos, 0, inclusiveNanos.length);
            System.arraycopy(source.exclusiveNanos, 0, exclusiveNanos, 0, exclusiveNanos.length);
            System.arraycopy(source.counts, 0, counts, 0, counts.length);
            incompletePhases = source.incompletePhases;
        }
    }
}
