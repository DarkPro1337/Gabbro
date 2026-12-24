package org.gabbromc.gabbro;

/**
 * Bounds for benchmark durations. Values that do not fit in these bounds are rejected.
 * They are not replaced with a default.
 */
public final class DurationLimits {
    public static final long MAX_SECONDS = 86_400L;
    public static final long NANOS_PER_SECOND = 1_000_000_000L;

    private DurationLimits() {
    }

    public static long parseSeconds(String raw, String name, long minimum, long maximum) {
        if (raw == null) {
            throw new IllegalArgumentException(name + " is missing");
        }
        String trimmed = raw.trim();
        if (!trimmed.matches("[0-9]{1,18}")) {
            throw new IllegalArgumentException(name + " must be an integer in range " + minimum + ".." + maximum);
        }
        long seconds;
        try {
            seconds = Long.parseLong(trimmed);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " must be an integer in range " + minimum + ".." + maximum);
        }
        if (seconds < minimum || seconds > maximum) {
            throw new IllegalArgumentException(name + " must be an integer in range " + minimum + ".." + maximum);
        }
        return seconds;
    }

    public static long secondsToNanos(long seconds) {
        if (seconds < 0 || seconds > Long.MAX_VALUE / NANOS_PER_SECOND) {
            throw new IllegalArgumentException("duration overflows nanosecond conversion");
        }
        return seconds * NANOS_PER_SECOND;
    }

    public static void requireNanosSum(long warmupSeconds, long measureSeconds) {
        try {
            Math.addExact(secondsToNanos(warmupSeconds), secondsToNanos(measureSeconds));
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("warmup and measure overflow when combined");
        }
    }
}
