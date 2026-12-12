package org.gabbromc.gabbro;

import java.util.Locale;

/**
 * One automatic measurement window, or a sequence of windows armed one at a time.
 * An automatic window is the formal benchmark path. Interactive windows start only
 * when a command arms them, and only one is active at a time.
 */
public final class BenchWindows {
    private final boolean automatic;
    private MeasurementWindow active;
    private long activeWarmupSeconds;
    private long activeMeasureSeconds;
    private int completed;
    private String openMessage;
    private String benchMessage;

    private BenchWindows(boolean automatic, MeasurementWindow active, long warmupSeconds, long measureSeconds) {
        this.automatic = automatic;
        this.active = active;
        this.activeWarmupSeconds = warmupSeconds;
        this.activeMeasureSeconds = measureSeconds;
    }

    public static BenchWindows fromSystemProperties() {
        return fromPropertyValues(
                System.getProperty("gabbro.bench.warmupSeconds"),
                System.getProperty("gabbro.bench.measureSeconds"));
    }

    public static BenchWindows fromPropertyValues(String warmupRaw, String measureRaw) {
        long warmupSeconds = explicitSeconds(warmupRaw, "gabbro.bench.warmupSeconds");
        long measureSeconds = explicitSeconds(measureRaw, "gabbro.bench.measureSeconds");
        if (measureSeconds > 0) {
            DurationLimits.requireNanosSum(warmupSeconds, measureSeconds);
            return automatic(warmupSeconds, measureSeconds);
        }
        return interactive();
    }

    public static BenchWindows automatic(long warmupSeconds, long measureSeconds) {
        if (measureSeconds < 1) {
            throw new IllegalArgumentException("an automatic window needs a positive measure duration");
        }
        DurationLimits.requireNanosSum(warmupSeconds, measureSeconds);
        return new BenchWindows(
                true,
                new MeasurementWindow(DurationLimits.secondsToNanos(warmupSeconds), DurationLimits.secondsToNanos(measureSeconds)),
                warmupSeconds,
                measureSeconds);
    }

    public static BenchWindows interactive() {
        return new BenchWindows(false, null, 0, 0);
    }

    public boolean automatic() {
        return automatic;
    }

    public boolean busy() {
        return active != null;
    }

    public String arm(long warmupSeconds, long measureSeconds) {
        if (automatic) {
            return "GABBRO_BENCH_REJECTED reason=automatic-window";
        }
        if (active != null) {
            return "GABBRO_BENCH_REJECTED reason=window-active";
        }
        if (warmupSeconds < 0 || measureSeconds < 1) {
            throw new IllegalArgumentException("window durations are outside their range");
        }
        DurationLimits.requireNanosSum(warmupSeconds, measureSeconds);
        active = new MeasurementWindow(
                DurationLimits.secondsToNanos(warmupSeconds),
                DurationLimits.secondsToNanos(measureSeconds));
        activeWarmupSeconds = warmupSeconds;
        activeMeasureSeconds = measureSeconds;
        return "GABBRO_BENCH_ARMED index=" + (completed + 1)
                + " warmupSeconds=" + warmupSeconds
                + " measureSeconds=" + measureSeconds;
    }

    public String status() {
        if (automatic) {
            String state = active == null ? "closed" : "active";
            return "GABBRO_BENCH_STATUS mode=automatic state=" + state + " completed=" + completed;
        }
        if (active == null) {
            return "GABBRO_BENCH_STATUS mode=interactive state=idle completed=" + completed;
        }
        return "GABBRO_BENCH_STATUS mode=interactive state=active completed=" + completed
                + " index=" + (completed + 1);
    }

    /**
     * @return how many messages this tick produced. Zero means no allocation and no log line.
     */
    public int onBegin(long now) {
        openMessage = null;
        benchMessage = null;
        if (active == null) {
            return 0;
        }
        boolean closed = active.begin(now);
        int count = 0;
        if (active.announceOpen()) {
            openMessage = openLine();
            count++;
        }
        if (closed) {
            benchMessage = benchLine(active, automatic ? 0 : completed + 1);
            completed++;
            active = null;
            count++;
        }
        return count;
    }

    public String openMessage() {
        return openMessage;
    }

    public String benchMessage() {
        return benchMessage;
    }

    public void onEnd(long now) {
        if (active != null) {
            active.end(now);
        }
    }

    private String openLine() {
        String durations = " warmupSeconds=" + activeWarmupSeconds + " measureSeconds=" + activeMeasureSeconds;
        if (automatic) {
            return "GABBRO_BENCH_OPEN" + durations;
        }
        return "GABBRO_BENCH_OPEN index=" + (completed + 1) + durations;
    }

    static String benchLine(MeasurementWindow window, int index) {
        TickStats.Snapshot snapshot = window.stats().snapshot();
        long intervals = window.stats().intervalCount();
        double meanIntervalMs = intervals == 0
                ? Double.NaN
                : window.stats().intervalSumNanos() / (double) intervals / 1_000_000.0;
        double outsideMs = Double.isFinite(snapshot.meanMspt()) && Double.isFinite(meanIntervalMs)
                ? meanIntervalMs - snapshot.meanMspt()
                : Double.NaN;
        String elapsed = window.hasRecordedEnd() ? Long.toString(window.elapsedMillis()) : "n/a";
        String lastReturn = window.hasRecordedEnd() ? Long.toString(window.elapsedMillis()) : "n/a";
        String prefix = index > 0 ? "GABBRO_BENCH index=" + index + " " : "GABBRO_BENCH ";
        return prefix
                + "elapsedMs=" + elapsed
                + " count=" + snapshot.count()
                + " meanMspt=" + format(snapshot.meanMspt())
                + " p50=" + format(snapshot.p50Mspt())
                + " p95=" + format(snapshot.p95Mspt())
                + " p99=" + format(snapshot.p99Mspt())
                + " max=" + format(snapshot.maxMspt())
                + " over50ms=" + snapshot.overBudget()
                + " tps=" + format(snapshot.ticksPerSecond())
                + " window=" + snapshot.windowSize()
                + " meanIntervalMs=" + format(meanIntervalMs)
                + " intervalMinusMeanMs=" + format(outsideMs)
                + " wallMs=" + window.wallMillis()
                + " nominalMs=" + window.nominalMillis()
                + " overshootMs=" + window.overshootMillis()
                + " lastReturnMs=" + lastReturn
                + " effectiveTps=" + format(window.effectiveTicksPerSecond());
    }

    private static String format(double value) {
        if (!Double.isFinite(value)) {
            return "n/a";
        }
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static long explicitSeconds(String raw, String name) {
        if (raw == null) {
            return 0L;
        }
        return DurationLimits.parseSeconds(raw, name, 0, DurationLimits.MAX_SECONDS);
    }
}
