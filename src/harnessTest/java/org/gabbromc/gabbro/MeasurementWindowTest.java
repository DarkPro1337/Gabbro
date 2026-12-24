package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MeasurementWindowTest {
    @Test
    void warmupAndTheClosingTickStayOutsideTheWindow() {
        MeasurementWindow window = new MeasurementWindow(1_000_000_000L, 1_000_000_000L);
        complete(window, 0, 100_000_000L);
        complete(window, 500_000_000L, 100_000_000L);
        assertEquals(0, window.stats().snapshot().count());
        assertFalse(window.isClosed());

        complete(window, 1_000_000_000L, 100_000_000L);
        complete(window, 1_500_000_000L, 4_000_000_000L);
        assertEquals(2, window.stats().snapshot().count());
        assertEquals(4000.0, window.stats().snapshot().maxMspt(), 1.0e-6);
        assertFalse(window.isClosed());

        boolean closed = window.begin(5_500_000_000L);
        window.end(5_500_050_000L);
        assertTrue(closed);
        assertTrue(window.isClosed());
        assertEquals(2, window.stats().snapshot().count());
        assertEquals(4000.0, window.stats().snapshot().maxMspt(), 1.0e-6);
        assertEquals(4500, window.elapsedMillis());
        assertEquals(4500, window.wallMillis());
        assertEquals(1000, window.nominalMillis());
        assertEquals(3500, window.overshootMillis());
        assertEquals(2 / 4.5, window.effectiveTicksPerSecond(), 1.0e-9);
    }

    @Test
    void stallBeforeClosureIsOutsideTheMsptSampleAndInsideTheWallSpan() {
        MeasurementWindow window = new MeasurementWindow(0, 1_000_000_000L);
        complete(window, 0, 10_000_000L);
        complete(window, 50_000_000L, 10_000_000L);
        assertFalse(window.isClosed());
        assertEquals(2, window.stats().snapshot().count());

        boolean closed = window.begin(5_000_000_000L);
        window.end(5_000_010_000L);
        assertTrue(closed);
        assertEquals(2, window.stats().snapshot().count());
        assertEquals(10.0, window.stats().snapshot().maxMspt(), 1.0e-6);
        assertEquals(0, window.stats().snapshot().overBudget());
        assertEquals(60, window.elapsedMillis());
        assertEquals(5000, window.wallMillis());
        assertEquals(4000, window.overshootMillis());
        assertEquals(20.0, window.stats().snapshot().ticksPerSecond(), 1.0e-6);
        assertEquals(0.4, window.effectiveTicksPerSecond(), 1.0e-9);
        assertEquals(0L, window.openedAtNanos());
        assertEquals(1_000_000_000L, window.deadlineNanos());
        assertEquals(60_000_000L, window.lastRecordedEndNanos());
        assertEquals(5_000_000_000L, window.closedAtNanos());
    }

    @Test
    void disabledWindowRecordsNothing() {
        MeasurementWindow window = new MeasurementWindow(0, 0);
        assertFalse(window.enabled());
        complete(window, 0, 50);
        assertFalse(window.begin(1_000));
        assertFalse(window.announceOpen());
        assertEquals(0, window.stats().snapshot().count());
    }

    @Test
    void openIsAnnouncedOnce() {
        MeasurementWindow window = new MeasurementWindow(1_000L, 1_000L);
        assertFalse(window.begin(0));
        assertFalse(window.announceOpen());
        assertFalse(window.begin(1_000L));
        assertTrue(window.announceOpen());
        assertFalse(window.announceOpen());
    }

    private static void complete(MeasurementWindow window, long start, long duration) {
        assertFalse(window.begin(start));
        window.end(start + duration);
    }
}
