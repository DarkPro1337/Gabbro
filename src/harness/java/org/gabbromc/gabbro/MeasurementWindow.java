package org.gabbromc.gabbro;

/**
 * Tick samples between the end of warmup and the start of the next tick after the measurement
 * deadline. Startup ticks, warmup ticks, and the tick that closes the window are omitted.
 * A tick that begins inside the window is kept even when it runs past the deadline.
 */
public final class MeasurementWindow {
    private final long warmupNanos;
    private final long measureNanos;
    private final TickStats stats = new TickStats();
    private long origin;
    private long openedAt;
    private long lastRecordedEnd;
    private boolean started;
    private boolean open;
    private boolean closed;
    private boolean recording;

    public MeasurementWindow(long warmupNanos, long measureNanos) {
        if (warmupNanos < 0 || measureNanos < 0) {
            throw new IllegalArgumentException("warmup and measure durations must be non-negative");
        }
        this.warmupNanos = warmupNanos;
        this.measureNanos = measureNanos;
    }

    public boolean enabled() {
        return measureNanos > 0;
    }

    public boolean isClosed() {
        return closed;
    }

    public TickStats stats() {
        return stats;
    }

    public long elapsedMillis() {
        if (!open || lastRecordedEnd == 0) {
            return 0;
        }
        return Math.max(0, lastRecordedEnd - openedAt) / 1_000_000L;
    }

    /**
     * @return true when this call closed the window and the caller should publish the snapshot
     */
    public boolean begin(long now) {
        if (!enabled() || closed) {
            return false;
        }
        if (!started) {
            started = true;
            origin = now;
        }
        if (!open) {
            if (now - origin < warmupNanos) {
                return false;
            }
            open = true;
            openedAt = now;
        }
        if (now - openedAt >= measureNanos) {
            closed = true;
            recording = false;
            return true;
        }
        stats.begin(now);
        recording = true;
        return false;
    }

    public void end(long now) {
        if (!recording) {
            return;
        }
        stats.end(now);
        lastRecordedEnd = now;
        recording = false;
    }
}
