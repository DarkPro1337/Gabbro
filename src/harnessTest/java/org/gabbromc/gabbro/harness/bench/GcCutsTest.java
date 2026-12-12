package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.gabbromc.gabbro.harness.GcLogSummary;
import org.junit.jupiter.api.Test;

class GcCutsTest {
    @Test
    void interactiveCutsFollowEachWindowAndSkipTheGap() {
        String log = pause(5, 3) + pause(11, 4) + pause(16, 5) + pause(21, 6) + pause(30, 7);
        String first = report(GcCuts.interactive(10_000, 14_000), log);
        String second = report(GcCuts.interactive(20_000, 25_000), log);
        assertEquals("1 4.000 4.000", first);
        assertEquals("1 6.000 6.000", second);
        String repeatedStartupCut = report(GcCuts.formal(8_000, 2, 4), log);
        assertEquals("1 4.000 4.000", repeatedStartupCut);
        assertEquals(first, repeatedStartupCut);
    }

    @Test
    void formalCutsStayOnTheConfiguredOffsetFromReady() {
        double[] cut = GcCuts.formal(10_198, 60, 120);
        assertEquals(70.198, cut[0], 0.0001);
        assertEquals(190.198, cut[1], 0.0001);
    }

    private static String report(double[] cut, String log) {
        return GcLogSummary.report("present", log, Double.toString(cut[0]), Double.toString(cut[1]));
    }

    private static String pause(int uptimeSeconds, int pauseMs) {
        return "[2026-12-12T17:00:25.536+0400][" + uptimeSeconds + ".000s][info][gc          ] GC(0) "
                + "Pause Young (Normal) (G1 Evacuation Pause) 53M->7M(1024M) " + pauseMs + ".000ms\n";
    }
}
