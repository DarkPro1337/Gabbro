package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class TickStatsTest {
    @Test
    void emptySnapshotHasNoRates() {
        TickStats.Snapshot snapshot = new TickStats().snapshot();

        assertEquals(0, snapshot.count());
        assertEquals(0, snapshot.overBudget());
        assertEquals(0, snapshot.windowSize());
        assertFalse(Double.isFinite(snapshot.meanMspt()));
        assertFalse(Double.isFinite(snapshot.maxMspt()));
        assertFalse(Double.isFinite(snapshot.p50Mspt()));
        assertFalse(Double.isFinite(snapshot.p99Mspt()));
        assertFalse(Double.isFinite(snapshot.ticksPerSecond()));
        assertEquals(
                "GABBRO_TICK_STATS count=0 meanMspt=n/a p50=n/a p95=n/a p99=n/a max=n/a over50ms=0 tps=n/a window=0",
                snapshot.toLogLine());
    }

    @Test
    void oneTickHasNoIntervalRate() {
        TickStats stats = new TickStats();
        stats.begin(0L);
        stats.end(10_000_000L);

        TickStats.Snapshot snapshot = stats.snapshot();
        assertEquals(1, snapshot.count());
        assertEquals(10.0, snapshot.meanMspt(), 1.0e-9);
        assertEquals(10.0, snapshot.maxMspt(), 1.0e-9);
        assertEquals(10.0, snapshot.p50Mspt(), 1.0e-9);
        assertEquals(10.0, snapshot.p99Mspt(), 1.0e-9);
        assertEquals(0, snapshot.overBudget());
        assertEquals(1, snapshot.windowSize());
        assertFalse(Double.isFinite(snapshot.ticksPerSecond()));
        assertEquals(
                "GABBRO_TICK_STATS count=1 meanMspt=10.000 p50=10.000 p95=10.000 p99=10.000 max=10.000 over50ms=0 tps=n/a window=1",
                snapshot.toLogLine());
    }

    @Test
    void percentilesUseActiveDurationsAndTpsUsesEntryIntervals() {
        TickStats stats = new TickStats();
        complete(stats, 0L, 10_000_000L);
        complete(stats, 50_000_000L, 20_000_000L);
        complete(stats, 100_000_000L, 60_000_000L);

        TickStats.Snapshot snapshot = stats.snapshot();
        assertEquals(3, snapshot.count());
        assertEquals(30.0, snapshot.meanMspt(), 1.0e-9);
        assertEquals(60.0, snapshot.maxMspt(), 1.0e-9);
        assertEquals(20.0, snapshot.p50Mspt(), 1.0e-9);
        assertEquals(60.0, snapshot.p95Mspt(), 1.0e-9);
        assertEquals(60.0, snapshot.p99Mspt(), 1.0e-9);
        assertEquals(1, snapshot.overBudget());
        assertEquals(20.0, snapshot.ticksPerSecond(), 1.0e-9);
        assertEquals(3, snapshot.windowSize());
    }

    @Test
    void exactBudgetIsWithinTheLimit() {
        TickStats inside = new TickStats();
        complete(inside, 0L, TickStats.BUDGET_NANOS);
        assertEquals(0, inside.snapshot().overBudget());

        TickStats outside = new TickStats();
        complete(outside, 0L, TickStats.BUDGET_NANOS + 1);
        assertEquals(1, outside.snapshot().overBudget());
    }

    @Test
    void zeroDurationAndZeroIntervalStayFiniteOnlyWhenDefined() {
        TickStats zeros = new TickStats();
        zeros.begin(10L);
        zeros.end(10L);
        zeros.begin(10L);
        zeros.end(10L);

        TickStats.Snapshot snapshot = zeros.snapshot();
        assertEquals(2, snapshot.count());
        assertEquals(0.0, snapshot.meanMspt(), 0.0);
        assertEquals(0.0, snapshot.maxMspt(), 0.0);
        assertEquals(0, snapshot.overBudget());
        assertFalse(Double.isFinite(snapshot.ticksPerSecond()));
        assertTrue(snapshot.toLogLine().contains("tps=n/a"));

        TickStats backwards = new TickStats();
        backwards.begin(100L);
        backwards.end(50L);
        assertEquals(0.0, backwards.snapshot().meanMspt(), 0.0);
    }

    @Test
    void incompleteTickIsNotADuration() {
        TickStats open = new TickStats();
        open.begin(0L);
        TickStats.Snapshot empty = open.snapshot();
        assertEquals(0, empty.count());
        assertEquals(0, empty.windowSize());
        assertFalse(Double.isFinite(empty.ticksPerSecond()));

        open.begin(50_000_000L);
        open.end(50_000_000L);
        TickStats.Snapshot snapshot = open.snapshot();
        assertEquals(1, snapshot.count());
        assertEquals(0.0, snapshot.meanMspt(), 0.0);
        assertEquals(20.0, snapshot.ticksPerSecond(), 1.0e-9);

        open.end(90_000_000L);
        assertEquals(1, open.snapshot().count());
    }

    @Test
    void evictionDropsDistinctSamplesFromTheWindowOnly() {
        TickStats stats = new TickStats();
        complete(stats, 0L, 80_000_000L);
        for (int i = 1; i <= TickStats.CAPACITY; i++) {
            complete(stats, i * 50_000_000L, 1_000_000L);
        }

        TickStats.Snapshot snapshot = stats.snapshot();
        assertEquals(TickStats.CAPACITY + 1L, snapshot.count());
        assertEquals(TickStats.CAPACITY, snapshot.windowSize());
        assertEquals(80.0, snapshot.maxMspt(), 1.0e-9);
        assertEquals(1, snapshot.overBudget());
        assertEquals(1.0, snapshot.p50Mspt(), 1.0e-9);
        assertEquals(1.0, snapshot.p99Mspt(), 1.0e-9);
        assertTrue(snapshot.meanMspt() > 1.0);
    }

    @Test
    void multipleWrapsKeepLifetimeAggregatesAndRollingPercentiles() {
        TickStats stats = new TickStats();
        int total = TickStats.CAPACITY * 3 + 17;
        long[] retained = new long[TickStats.CAPACITY];
        for (int i = 0; i < total; i++) {
            long duration = (i + 1L) * 1_000_000L;
            complete(stats, i * 50_000_000L, duration);
            if (i >= total - TickStats.CAPACITY) {
                retained[i - (total - TickStats.CAPACITY)] = duration;
            }
        }

        TickStats.Snapshot snapshot = stats.snapshot();
        double lifetimeMean = (total + 1L) / 2.0;
        assertEquals(total, snapshot.count());
        assertEquals(TickStats.CAPACITY, snapshot.windowSize());
        assertEquals(lifetimeMean, snapshot.meanMspt(), 1.0e-6);
        assertEquals(total, snapshot.maxMspt(), 1.0e-6);
        assertEquals(percentile(retained, 0.50), snapshot.p50Mspt(), 1.0e-9);
        assertEquals(percentile(retained, 0.95), snapshot.p95Mspt(), 1.0e-9);
        assertEquals(percentile(retained, 0.99), snapshot.p99Mspt(), 1.0e-9);
        assertEquals(total - 50L, snapshot.overBudget());
        assertTrue(snapshot.meanMspt() + 1.0 < percentile(retained, 0.50));
    }

    @Test
    void finalLongTickStaysOutOfTheEntryIntervals() {
        TickStats stats = new TickStats();
        for (int i = 0; i < 100; i++) {
            complete(stats, i * 50_000_000L, 11_500_000L);
        }
        long lastStart = 100L * 50_000_000L;
        stats.begin(lastStart);
        stats.end(lastStart + 5_499_467_000L);

        TickStats.Snapshot snapshot = stats.snapshot();
        assertEquals(101, snapshot.count());
        assertEquals(5499.467, snapshot.maxMspt(), 1.0e-9);
        assertTrue(snapshot.meanMspt() > (1000.0 / snapshot.ticksPerSecond()));
        assertTrue(snapshot.maxMspt() > 100.0 * 50.0);
    }

    private static double percentile(long[] values, double fraction) {
        long[] ordered = values.clone();
        Arrays.sort(ordered);
        int index = (int) Math.ceil(fraction * ordered.length) - 1;
        if (index < 0) {
            index = 0;
        }
        return ordered[index] / 1_000_000.0;
    }

    private static void complete(TickStats stats, long start, long durationNanos) {
        stats.begin(start);
        stats.end(start + durationNanos);
    }
}
