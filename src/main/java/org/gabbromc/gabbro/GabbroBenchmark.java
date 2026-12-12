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
        logger.info(
                "GABBRO_BENCH elapsedMs={} count={} meanMspt={} p50={} p95={} p99={} max={} over50ms={} tps={} window={} meanIntervalMs={} intervalMinusMeanMs={}",
                WINDOW.elapsedMillis(),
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
                format(outsideMs));
    }

    private static String format(double value) {
        if (!Double.isFinite(value)) {
            return "n/a";
        }
        return String.format(java.util.Locale.ROOT, "%.3f", value);
    }

    private static long warmupNanos() {
        return secondsProperty("gabbro.bench.warmupSeconds") * 1_000_000_000L;
    }

    private static long measureNanos() {
        return secondsProperty("gabbro.bench.measureSeconds") * 1_000_000_000L;
    }

    private static long secondsProperty(String name) {
        String raw = System.getProperty(name, "0").trim();
        try {
            long value = Long.parseLong(raw);
            return Math.max(0, value);
        } catch (NumberFormatException exception) {
            return 0;
        }
    }
}
