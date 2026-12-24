package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class DurationLimitsTest {
    @Test
    void acceptsABoundedWholeNumberOfSeconds() {
        assertEquals(60, DurationLimits.parseSeconds(" 60 ", "warmup", 0, DurationLimits.MAX_SECONDS));
        assertEquals(60_000_000_000L, DurationLimits.secondsToNanos(60));
    }

    @Test
    void rejectsMalformedBoundsAndNanosecondOverflow() {
        assertThrows(IllegalArgumentException.class, () -> DurationLimits.parseSeconds("abc", "warmup", 0, 10));
        assertThrows(IllegalArgumentException.class, () -> DurationLimits.parseSeconds("-1", "warmup", 0, 10));
        assertThrows(IllegalArgumentException.class, () -> DurationLimits.parseSeconds("", "warmup", 0, 10));
        assertThrows(IllegalArgumentException.class, () -> DurationLimits.parseSeconds("86401", "warmup", 0, DurationLimits.MAX_SECONDS));
        assertThrows(IllegalArgumentException.class, () -> DurationLimits.parseSeconds("9223372036854775807", "warmup", 0, Long.MAX_VALUE));
        assertThrows(
                IllegalArgumentException.class,
                () -> DurationLimits.secondsToNanos(Long.MAX_VALUE / DurationLimits.NANOS_PER_SECOND + 1));
        assertThrows(IllegalArgumentException.class, () -> DurationLimits.requireNanosSum(5_000_000_000L, 5_000_000_000L));
    }
}
