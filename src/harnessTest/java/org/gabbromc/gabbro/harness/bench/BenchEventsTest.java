package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class BenchEventsTest {
    @Test
    void chatAndOtherLoggersDoNotCountAsBenchmarkMarkers() {
        String log = ""
                + "[19:52:26] [Server thread/INFO]: <Steve> GABBRO_BENCH elapsedMs=1 count=1 wallMs=1 nominalMs=1\n"
                + "[19:52:26] [Gabbro/INFO]: player said GABBRO_BENCH elapsedMs=1 count=1 wallMs=1 nominalMs=1\n"
                + "[19:52:26] [Gabbro/INFO]: GABBRO_BENCH_OPEN index=1 warmupSeconds=0 measureSeconds=10\n"
                + "[19:52:36] [Gabbro/INFO]: GABBRO_BENCH index=1 elapsedMs=9996 count=201 wallMs=10058 nominalMs=10000\n"
                + "[19:52:36] [Gabbro/INFO]: GABBRO_SHUTDOWN_BEGIN\n";
        assertEquals(1, BenchEvents.count(log, BenchEvents.OPEN));
        assertEquals(1, BenchEvents.count(log, BenchEvents.BENCH));
        BenchEvents.requireOrder(log, 1, true);
        assertEquals(
                "[19:52:36] [Gabbro/INFO]: GABBRO_BENCH index=1 elapsedMs=9996 count=201 wallMs=10058 nominalMs=10000",
                BenchEvents.benchLine(log, 1));
    }

    @Test
    void windowsMustOpenAndCloseInOrderBeforeShutdown() {
        String reversed = ""
                + "[19:52:36] [Gabbro/INFO]: GABBRO_BENCH index=1 elapsedMs=1 count=1 wallMs=1 nominalMs=1\n"
                + "[19:52:26] [Gabbro/INFO]: GABBRO_BENCH_OPEN index=1 warmupSeconds=0 measureSeconds=10\n"
                + "[19:52:36] [Gabbro/INFO]: GABBRO_SHUTDOWN_BEGIN\n";
        assertThrows(IllegalStateException.class, () -> BenchEvents.requireOrder(reversed, 1, true));
        String formal = ""
                + "[19:51:00] [Gabbro/INFO]: GABBRO_BENCH_OPEN warmupSeconds=5 measureSeconds=15\n"
                + "[19:51:17] [Gabbro/INFO]: GABBRO_BENCH elapsedMs=14998 count=301 wallMs=15049 nominalMs=15000\n"
                + "[19:51:19] [Gabbro/INFO]: GABBRO_SHUTDOWN_BEGIN\n";
        BenchEvents.requireOrder(formal, 1, false);
        assertThrows(IllegalStateException.class, () -> BenchEvents.requireOrder(formal, 1, true));
    }
}
