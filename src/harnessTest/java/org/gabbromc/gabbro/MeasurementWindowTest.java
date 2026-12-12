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
        assertEquals(4500, window.elapsedMillis());
    }

    @Test
    void disabledWindowRecordsNothing() {
        MeasurementWindow window = new MeasurementWindow(0, 0);
        assertFalse(window.enabled());
        complete(window, 0, 50);
        assertFalse(window.begin(1_000));
        assertEquals(0, window.stats().snapshot().count());
    }

    private static void complete(MeasurementWindow window, long start, long duration) {
        assertFalse(window.begin(start));
        window.end(start + duration);
    }
}
