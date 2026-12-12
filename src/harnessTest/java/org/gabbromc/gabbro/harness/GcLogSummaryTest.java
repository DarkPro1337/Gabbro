package org.gabbromc.gabbro.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GcLogSummaryTest {
    @Test
    void sumsUnifiedPauseLinesAndIgnoresOtherDurations() {
        String log = """
                [2026-12-12T16:23:42.516+0400][0.100s][info][gc] GC(0) Pause Young (Normal) (G1 Evacuation Pause) 12M->4M(256M) 1.500ms
                [2026-12-12T16:23:42.600+0400][0.200s][info][gc,heap] Heap: 4M
                [2026-12-12T16:23:43.400+0400][1.000s][info][gc] GC(1) Pause Young (Normal) (G1 Evacuation Pause) 20M->5M(256M) 12.250ms
                [2026-12-12T16:23:44.000+0400][info][gc] GC(2) Pause Young (Normal) 3.000ms
                """;
        GcLogSummary summary = GcLogSummary.parse(log);
        assertEquals(2, summary.pauses());
        assertEquals(13.75, summary.totalPauseMs(), 1.0e-9);
        assertEquals(12.25, summary.maxPauseMs(), 1.0e-9);
        GcLogSummary early = GcLogSummary.parse(log, 0, 0.5);
        assertEquals(1, early.pauses());
        assertEquals(1.5, early.totalPauseMs(), 1.0e-9);
    }
}
