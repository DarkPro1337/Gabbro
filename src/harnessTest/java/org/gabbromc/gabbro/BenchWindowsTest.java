package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class BenchWindowsTest {
    @Test
    void automaticWindowKeepsTheFormalLineAndRejectsAnotherWindow() {
        BenchWindows windows = BenchWindows.automatic(0, 1);
        assertTrue(windows.automatic());
        assertEquals("GABBRO_BENCH_REJECTED reason=automatic-window", windows.arm(0, 1));

        List<String> opened = windows.onBegin(0);
        windows.onEnd(10_000_000L);
        assertEquals(List.of("GABBRO_BENCH_OPEN warmupSeconds=0 measureSeconds=1"), opened);
        assertFalse(opened.get(0).contains("index="));

        windows.onBegin(500_000_000L);
        windows.onEnd(510_000_000L);
        List<String> closed = windows.onBegin(1_000_000_000L);
        assertEquals(1, closed.size());
        assertTrue(closed.get(0).startsWith("GABBRO_BENCH "));
        assertFalse(closed.get(0).contains("index="));
        assertTrue(closed.get(0).contains(" count=2 "));
        assertTrue(closed.get(0).contains(" elapsedMs=510 "));
        assertTrue(closed.get(0).contains(" wallMs=1000 "));
        assertTrue(closed.get(0).contains(" nominalMs=1000 "));
        assertTrue(windows.onBegin(2_000_000_000L).isEmpty());
    }

    @Test
    void interactiveSessionArmsOneWindowAtATime() {
        BenchWindows windows = BenchWindows.interactive();
        assertFalse(windows.automatic());
        assertEquals(
                "GABBRO_BENCH_ARMED index=1 warmupSeconds=0 measureSeconds=1",
                windows.arm(0, 1));
        assertEquals("GABBRO_BENCH_REJECTED reason=window-active", windows.arm(0, 1));

        assertEquals(
                List.of("GABBRO_BENCH_OPEN index=1 warmupSeconds=0 measureSeconds=1"),
                windows.onBegin(0));
        windows.onEnd(10_000_000L);
        List<String> first = windows.onBegin(1_000_000_000L);
        assertTrue(first.get(0).startsWith("GABBRO_BENCH index=1 "));
        assertTrue(first.get(0).contains(" count=1 "));

        assertEquals(
                "GABBRO_BENCH_ARMED index=2 warmupSeconds=0 measureSeconds=1",
                windows.arm(0, 1));
        assertEquals(
                List.of("GABBRO_BENCH_OPEN index=2 warmupSeconds=0 measureSeconds=1"),
                windows.onBegin(2_000_000_000L));
        windows.onEnd(2_010_000_000L);
        List<String> second = windows.onBegin(3_000_000_000L);
        assertTrue(second.get(0).startsWith("GABBRO_BENCH index=2 "));
        assertTrue(second.get(0).contains(" count=1 "));
        assertTrue(windows.status().contains("state=idle"));
        assertTrue(windows.status().contains("completed=2"));
    }

    @Test
    void absentPropertiesLeaveTheWindowInteractive() {
        BenchWindows windows = BenchWindows.fromPropertyValues(null, null);
        assertFalse(windows.automatic());
        assertThrows(IllegalArgumentException.class, () -> BenchWindows.fromPropertyValues("abc", "15"));
        BenchWindows automatic = BenchWindows.fromPropertyValues(null, "15");
        assertTrue(automatic.automatic());
    }
}
