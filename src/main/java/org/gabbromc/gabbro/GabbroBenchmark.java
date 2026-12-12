package org.gabbromc.gabbro;

import org.slf4j.Logger;

/**
 * Optional idle-benchmark window. It is inactive unless the JVM is started with
 * {@code gabbro.bench.measureSeconds} greater than zero. Lifetime {@link TickStats#SERVER}
 * recording is separate and still covers the whole run.
 */
public final class GabbroBenchmark {
    private static final MeasurementWindow WINDOW = new MeasurementWindow(warmupNanos(), measureNanos());
    private static boolean published;

    private GabbroBenchmark() {
    }

    public static void onBegin(long now) {
        if (WINDOW.begin(now) && !published) {
            published = true;
            log(GabbroServer.LOGGER);
        }
    }

    public static void onEnd(long now) {
        WINDOW.end(now);
    }

    static void log(Logger logger) {
        TickStats.Snapshot snapshot = WINDOW.stats().snapshot();
        long intervals = WINDOW.stats().intervalCount();
        double meanIntervalMs = intervals == 0
                ? Double.NaN
                : WINDOW.stats().intervalSumNanos() / (double) intervals / 1_000_000.0;
        double outsideMs = Double.isFinite(snapshot.meanMspt()) && Double.isFinite(meanIntervalMs)
                ? meanIntervalMs - snapshot.meanMspt()
                : Double.NaN;
        String elapsed = WINDOW.hasRecordedEnd() ? Long.toString(WINDOW.elapsedMillis()) : "n/a";
        String lastReturn = WINDOW.hasRecordedEnd() ? Long.toString(WINDOW.elapsedMillis()) : "n/a";
        logger.info(
                "GABBRO_BENCH elapsedMs={} count={} meanMspt={} p50={} p95={} p99={} max={} over50ms={} tps={} window={} meanIntervalMs={} intervalMinusMeanMs={} wallMs={} nominalMs={} overshootMs={} lastReturnMs={} effectiveTps={}",
                elapsed,
                snapshot.count(),
                format(snapshot.meanMspt()),
                format(snapshot.p50Mspt()),
                format(snapshot.p95Mspt()),
                format(snapshot.p99Mspt()),
                format(snapshot.maxMspt()),
                snapshot.overBudget(),
                format(snapshot.ticksPerSecond()),
                snapshot.windowSize(),
                format(meanIntervalMs),
                format(outsideMs),
                WINDOW.wallMillis(),
                WINDOW.nominalMillis(),
                WINDOW.overshootMillis(),
                lastReturn,
                format(WINDOW.effectiveTicksPerSecond()));
    }

    private static String format(double value) {
        if (!Double.isFinite(value)) {
            return "n/a";
        }
        return String.format(java.util.Locale.ROOT, "%.3f", value);
    }

    private static long warmupNanos() {
        return explicitNanos("gabbro.bench.warmupSeconds");
    }

    private static long measureNanos() {
        return explicitNanos("gabbro.bench.measureSeconds");
    }

    private static long explicitNanos(String name) {
        String raw = System.getProperty(name);
        if (raw == null) {
            return 0L;
        }
        long seconds = DurationLimits.parseSeconds(raw, name, 0, DurationLimits.MAX_SECONDS);
        return DurationLimits.secondsToNanos(seconds);
    }
}
