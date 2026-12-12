package org.gabbromc.gabbro;

/**
 * Tick samples between the end of warmup and the start of the next tick after the measurement
 * deadline. Startup ticks, warmup ticks, and the tick that closes the window are omitted.
 * A tick that begins inside the window is kept even when it runs past the deadline.
 *
 * <p>Two clocks are reported after closure. The active sample span ends at the last recorded
 * {@code doTick()} return. The wall-clock span ends at the {@code doTick()} entry that closes
 * the window, so a stall after that return is part of the wall span and of {@link
 * #effectiveTicksPerSecond()} and is not an MSPT sample. {@code TickStats} intervals still
 * cover only recorded entries. They do not include the gap before the closing entry.
 */
public final class MeasurementWindow {
    private final long warmupNanos;
    private final long measureNanos;
    private final TickStats stats = new TickStats();
    private long origin;
    private long openedAt;
    private long closedAt;
    private long lastRecordedEnd;
    private boolean started;
    private boolean open;
    private boolean closed;
    private boolean recording;
    private boolean recordedEnd;
    private boolean announcedOpen;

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

    /**
     * @return true once, the first time this is called after the window has opened
     */
    public boolean announceOpen() {
        if (!open || announcedOpen) {
            return false;
        }
        announcedOpen = true;
        return true;
    }

    public boolean isClosed() {
        return closed;
    }

    public TickStats stats() {
        return stats;
    }

    public boolean hasRecordedEnd() {
        return recordedEnd;
    }

    public long openedAtNanos() {
        requireClosed();
        return openedAt;
    }

    public long deadlineNanos() {
        requireClosed();
        return openedAt + measureNanos;
    }

    public long lastRecordedEndNanos() {
        requireClosed();
        if (!recordedEnd) {
            throw new IllegalStateException("no tick was recorded");
        }
        return lastRecordedEnd;
    }

    public long closedAtNanos() {
        requireClosed();
        return closedAt;
    }

    /**
     * Milliseconds from window open to the last recorded tick return.
     * This is not the wall-clock duration through closure.
     */
    public long elapsedMillis() {
        return lastReturnOffsetNanos() / 1_000_000L;
    }

    public long lastReturnOffsetNanos() {
        requireClosed();
        if (!recordedEnd) {
            throw new IllegalStateException("active sample span is unavailable");
        }
        if (lastRecordedEnd < openedAt) {
            throw new IllegalStateException("recorded tick ended before the window opened");
        }
        return lastRecordedEnd - openedAt;
    }

    public long wallMillis() {
        return wallNanos() / 1_000_000L;
    }

    public long nominalMillis() {
        return measureNanos / 1_000_000L;
    }

    public long overshootMillis() {
        return overshootNanos() / 1_000_000L;
    }

    public long wallNanos() {
        requireClosed();
        if (closedAt < openedAt) {
            throw new IllegalStateException("window closed before it opened");
        }
        return closedAt - openedAt;
    }

    public long overshootNanos() {
        long overshoot = wallNanos() - measureNanos;
        if (overshoot < 0) {
            throw new IllegalStateException("window closed before its deadline");
        }
        return overshoot;
    }

    /**
     * Completed recorded ticks divided by the wall-clock seconds from open to closure.
     * Time outside {@code doTick()}, including a stall before the closing entry, lowers this rate.
     * The closing tick is not a sample. A zero-length wall is undefined and is not reported as zero.
     */
    public double effectiveTicksPerSecond() {
        long wall = wallNanos();
        if (wall <= 0) {
            return Double.NaN;
        }
        return stats.snapshot().count() / (wall / 1_000_000_000.0);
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
            closedAt = now;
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
        recordedEnd = true;
        recording = false;
    }

    private void requireClosed() {
        if (!closed) {
            throw new IllegalStateException("window is not closed");
        }
    }
}
