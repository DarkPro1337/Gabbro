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

    @Test
    void countsOnlyCompletedGcPauseLines() {
        String log = """
                [2026-12-12T17:00:25.531+0400][1.270s][info][gc,start    ] GC(0) Pause Young (Normal) (G1 Evacuation Pause)
                [2026-12-12T17:00:25.536+0400][1.275s][info][gc,phases   ] GC(0)   Pre Evacuate Collection Set: 0.2ms
                [2026-12-12T17:00:25.536+0400][1.275s][info][gc          ] GC(0) Pause Young (Normal) (G1 Evacuation Pause) 53M->7M(1024M) 4.806ms
                [2026-12-12T17:00:26.182+0400][1.920s][info][gc,start    ] GC(2) Pause Remark
                [2026-12-12T17:00:26.183+0400][1.922s][info][gc          ] GC(2) Pause Remark 12M->12M(1024M) 1.380ms
                [2026-12-12T17:00:26.184+0400][1.923s][info][gc,heap     ] GC(2) Pause Cleanup mentioned 9.000ms
                [2026-12-12T17:00:26.900+0400][9.000s][info][gc          ] GC(9) Pause Young (Normal) (G1 Evacuation Pause) 1M->1M(1024M) 8.000ms
                """;
        GcLogSummary summary = GcLogSummary.parse(log, 0, 3);
        assertEquals(2, summary.pauses());
        assertEquals(6.186, summary.totalPauseMs(), 1.0e-9);
        assertEquals(4.806, summary.maxPauseMs(), 1.0e-9);
    }

    @Test
    void missingAndUnreadableLogsAreNotZeroPauses() {
        assertEquals("unavailable unavailable unavailable", GcLogSummary.report("missing", "", "0", "10"));
        assertEquals(
                "unavailable unavailable unavailable",
                GcLogSummary.report("unreadable", "[1.000s][info][gc] GC(0) Pause Young 1.000ms", "0", "10"));
        assertEquals("0 0.000 0.000", GcLogSummary.report("present", "", "0", "10"));
        assertEquals("0 0.000 0.000", GcLogSummary.report("present", "[1.000s][info][gc,start] GC(0) Pause Young\n", "0", "10"));
    }
}
