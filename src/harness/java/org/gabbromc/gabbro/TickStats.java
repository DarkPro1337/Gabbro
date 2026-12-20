package org.gabbromc.gabbro;

import java.util.Arrays;
import java.util.Locale;

/**
 * Active {@code MinecraftServer.doTick()} durations and the gap between tick entries.
 *
 * <p>MSPT is monotonic time from entry to a normal return of {@code doTick}. It excludes the
 * server loop's sleep, {@code NetworkListenThread.handleNetworkListenThread()} on the loop, and
 * {@code PlayerServer.tickSendChunks()}. Effective TPS is the rate of entries into {@code doTick},
 * so it includes that idle and outer-loop work. The two numbers are not interchangeable.
 *
 * <p>An entry interval is recorded only when a later {@code begin} follows. The last completed
 * tick is in the duration mean and maximum, and in no interval. A long final tick can make mean
 * MSPT larger than the mean entry interval. Count, sum, maximum, and over-budget totals cover
 * every completed tick. Percentiles use the last {@link #CAPACITY} completed ticks.
 *
 * <p>A second {@code begin} before {@code end} drops the open tick's duration and still records
 * the entry interval. {@code end} without an open tick records nothing. The server thread is the
 * only caller; this type does not synchronize. Snapshot sorting happens only when a snapshot is
 * taken.
 */
public final class TickStats {
    public static final TickStats SERVER = new TickStats();
    public static final int CAPACITY = 4096;
    public static final long BUDGET_NANOS = 50_000_000L;

    private final long[] samples = new long[CAPACITY];
    private int size;
    private int next;
    private long count;
    private long sumNanos;
    private long maxNanos;
    private long overBudget;
    private boolean hasBegin;
    private boolean open;
    private long lastBeginNanos;
    private long openStartNanos;
    private long intervalCount;
    private long intervalSumNanos;

    /**
     * Clears every sample and interval. Used by a periodic reporter that reuses one instance.
     * Lifetime {@link #SERVER} recording does not call this.
     */
    public void reset() {
        size = 0;
        next = 0;
        count = 0;
        sumNanos = 0;
        maxNanos = 0;
        overBudget = 0;
        hasBegin = false;
        open = false;
        lastBeginNanos = 0;
        openStartNanos = 0;
        intervalCount = 0;
        intervalSumNanos = 0;
    }

    public void begin(long now) {
        if (hasBegin) {
            long interval = now - lastBeginNanos;
            if (interval >= 0) {
                intervalSumNanos += interval;
                intervalCount++;
            }
        }
        lastBeginNanos = now;
        openStartNanos = now;
        open = true;
        hasBegin = true;
    }

    public void end(long now) {
        if (!open) {
            return;
        }
        open = false;
        long duration = now - openStartNanos;
        if (duration < 0) {
            duration = 0;
        }
        count++;
        sumNanos += duration;
        if (duration > maxNanos) {
            maxNanos = duration;
        }
        if (duration > BUDGET_NANOS) {
            overBudget++;
        }
        samples[next] = duration;
        next++;
        if (next == CAPACITY) {
            next = 0;
        }
        if (size < CAPACITY) {
            size++;
        }
    }

    public long intervalCount() {
        return intervalCount;
    }

    public long intervalSumNanos() {
        return intervalSumNanos;
    }

    public Snapshot snapshot() {
        double meanMspt = count == 0 ? Double.NaN : sumNanos / (double) count / 1_000_000.0;
        double maxMspt = count == 0 ? Double.NaN : maxNanos / 1_000_000.0;
        double ticksPerSecond = intervalCount == 0
                ? Double.NaN
                : intervalCount / (intervalSumNanos / 1_000_000_000.0);
        double p50 = Double.NaN;
        double p95 = Double.NaN;
        double p99 = Double.NaN;
        if (size > 0) {
            long[] ordered = new long[size];
            System.arraycopy(samples, 0, ordered, 0, size);
            Arrays.sort(ordered);
            p50 = percentileMillis(ordered, 0.50);
            p95 = percentileMillis(ordered, 0.95);
            p99 = percentileMillis(ordered, 0.99);
        }
        return new Snapshot(count, meanMspt, p50, p95, p99, maxMspt, overBudget, ticksPerSecond, size);
    }

    private static double percentileMillis(long[] sortedAscending, double fraction) {
        int index = (int) Math.ceil(fraction * sortedAscending.length) - 1;
        if (index < 0) {
            index = 0;
        }
        if (index >= sortedAscending.length) {
            index = sortedAscending.length - 1;
        }
        return sortedAscending[index] / 1_000_000.0;
    }

    public record Snapshot(
            long count,
            double meanMspt,
            double p50Mspt,
            double p95Mspt,
            double p99Mspt,
            double maxMspt,
            long overBudget,
            double ticksPerSecond,
            int windowSize) {

        public String toLogLine() {
            return String.format(
                    Locale.ROOT,
                    "GABBRO_TICK_STATS count=%d meanMspt=%s p50=%s p95=%s p99=%s max=%s over50ms=%d tps=%s window=%d",
                    count,
                    format(meanMspt),
                    format(p50Mspt),
                    format(p95Mspt),
                    format(p99Mspt),
                    format(maxMspt),
                    overBudget,
                    format(ticksPerSecond),
                    windowSize);
        }

        private static String format(double value) {
            if (!Double.isFinite(value)) {
                return "n/a";
            }
            return String.format(Locale.ROOT, "%.3f", value);
        }
    }
}
