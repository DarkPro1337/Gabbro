package org.gabbromc.gabbro;

/**
 * Bounded slow-tick and long-interval records. Ordinary ticks do not allocate a record object
 * and do not log. The store is drained at each diagnostic window so a long-running server can
 * keep collecting. A full store omits a new long interval. A later slow tick may replace a
 * stored long-interval record so near-budget interval jitter cannot permanently hide slow-tick
 * evidence. Lifetime counters keep omitted and sampled totals after a drain.
 *
 * <p>Publication uses one bounded window budget. Long intervals may consume only
 * {@link #LONG_LOG_LIMIT} lines so a later slow tick can still be emitted. Unpublished stored
 * records can be flushed at window end or shutdown, slow ticks first, without exceeding
 * {@link #LOG_LIMIT}.
 */
public final class SlowTickStore {
    public static final int CAPACITY = 32;
    public static final int LOG_LIMIT = 16;
    public static final int LONG_LOG_LIMIT = 8;

    private final Record[] records = new Record[CAPACITY];
    private final boolean[] published = new boolean[CAPACITY];
    private int size;
    private int logged;
    private int longLogged;
    private int seen;
    private int omitted;
    private int sampled;
    private int slowSeen;
    private int slowOmitted;
    private int longSeen;
    private int longOmitted;
    private int periodSeen;
    private int periodOmitted;
    private int periodSampled;
    private int periodSlowSeen;
    private int periodSlowStored;
    private int periodSlowOmitted;
    private int periodLongSeen;
    private int periodLongStored;
    private int periodLongOmitted;
    private int periodLongSampled;
    private int periodSlowLogged;
    private int periodLongLogged;

    public SlowTickStore() {
        for (int i = 0; i < CAPACITY; i++) {
            records[i] = new Record();
        }
    }

    /**
     * Stores {@code source} when space or slow-tick replacement allows it.
     *
     * @return the stored index, or {@code -1} when the event is omitted
     */
    public int offer(Record source) {
        seen++;
        periodSeen++;
        if (source.slowTick) {
            slowSeen++;
            periodSlowSeen++;
        }
        if (source.longInterval) {
            longSeen++;
            periodLongSeen++;
        }
        if (size < CAPACITY) {
            records[size].copyFrom(source);
            published[size] = false;
            size++;
            countStored(source);
            return size - 1;
        }
        if (source.slowTick) {
            int victim = firstLongInterval();
            if (victim >= 0) {
                sampled++;
                periodSampled++;
                longOmitted++;
                periodLongSampled++;
                if (periodLongStored > 0) {
                    periodLongStored--;
                }
                records[victim].copyFrom(source);
                published[victim] = false;
                countStored(source);
                return victim;
            }
        }
        omitted++;
        periodOmitted++;
        if (source.slowTick) {
            slowOmitted++;
            periodSlowOmitted++;
        } else {
            longOmitted++;
            periodLongOmitted++;
        }
        return -1;
    }

    public boolean shouldLog(boolean slowTick) {
        if (logged >= LOG_LIMIT) {
            return false;
        }
        if (!slowTick && longLogged >= LONG_LOG_LIMIT) {
            return false;
        }
        return countLogged(slowTick);
    }

    /**
     * Window-end and shutdown publication. Slow ticks have already been offered the reserved
     * slots during the window; remaining budget may emit stored long intervals.
     */
    public boolean shouldFlush(boolean slowTick) {
        if (logged >= LOG_LIMIT) {
            return false;
        }
        return countLogged(slowTick);
    }

    public void markPublished(int index) {
        if (index >= 0 && index < size) {
            published[index] = true;
        }
    }

    public int unpublishedIndex(boolean slowTick) {
        for (int i = 0; i < size; i++) {
            if (!published[i] && records[i].slowTick == slowTick) {
                return i;
            }
        }
        return -1;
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

    public int sampled() {
        return sampled;
    }

    public int logged() {
        return logged;
    }

    public int slowSeen() {
        return slowSeen;
    }

    public int slowOmitted() {
        return slowOmitted;
    }

    public int longSeen() {
        return longSeen;
    }

    public int longOmitted() {
        return longOmitted;
    }

    public int periodSeen() {
        return periodSeen;
    }

    public int periodOmitted() {
        return periodOmitted;
    }

    public int periodSampled() {
        return periodSampled;
    }

    public int periodSlowSeen() {
        return periodSlowSeen;
    }

    public int periodSlowStored() {
        return periodSlowStored;
    }

    public int periodSlowOmitted() {
        return periodSlowOmitted;
    }

    public int periodLongSeen() {
        return periodLongSeen;
    }

    public int periodLongStored() {
        return periodLongStored;
    }

    public int periodLongOmitted() {
        return periodLongOmitted;
    }

    public int periodLongSampled() {
        return periodLongSampled;
    }

    public int periodSlowLogged() {
        return periodSlowLogged;
    }

    public int periodLongLogged() {
        return periodLongLogged;
    }

    public Record record(int index) {
        return records[index];
    }

    public void drainPeriod() {
        size = 0;
        logged = 0;
        longLogged = 0;
        periodSeen = 0;
        periodOmitted = 0;
        periodSampled = 0;
        periodSlowSeen = 0;
        periodSlowStored = 0;
        periodSlowOmitted = 0;
        periodLongSeen = 0;
        periodLongStored = 0;
        periodLongOmitted = 0;
        periodLongSampled = 0;
        periodSlowLogged = 0;
        periodLongLogged = 0;
        for (int i = 0; i < CAPACITY; i++) {
            published[i] = false;
        }
    }

    public void clear() {
        drainPeriod();
        seen = 0;
        omitted = 0;
        sampled = 0;
        slowSeen = 0;
        slowOmitted = 0;
        longSeen = 0;
        longOmitted = 0;
    }

    private boolean countLogged(boolean slowTick) {
        logged++;
        if (slowTick) {
            periodSlowLogged++;
        } else {
            longLogged++;
            periodLongLogged++;
        }
        return true;
    }

    private void countStored(Record source) {
        if (source.slowTick) {
            periodSlowStored++;
        }
        if (source.longInterval) {
            periodLongStored++;
        }
    }

    private int firstLongInterval() {
        for (int i = 0; i < size; i++) {
            if (records[i].longInterval && !records[i].slowTick) {
                return i;
            }
        }
        return -1;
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
        public boolean outerPhases;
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
            outerPhases = source.outerPhases;
            System.arraycopy(source.inclusiveNanos, 0, inclusiveNanos, 0, inclusiveNanos.length);
            System.arraycopy(source.exclusiveNanos, 0, exclusiveNanos, 0, exclusiveNanos.length);
            System.arraycopy(source.counts, 0, counts, 0, counts.length);
            incompletePhases = source.incompletePhases;
        }
    }
}
