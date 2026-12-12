package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BenchCommandsTest {
    @Test
    void onlyTheBenchCommandIsClaimed() {
        assertTrue(BenchCommands.matches("gabbro-bench window 5 15"));
        assertTrue(BenchCommands.matches("  /gabbro-bench status"));
        assertFalse(BenchCommands.matches("stop"));
        assertFalse(BenchCommands.matches("gabbro"));
        assertFalse(BenchCommands.matches(null));
    }

    @Test
    void commandsArmAWindowOrExplainTheRejection() {
        BenchWindows windows = BenchWindows.interactive();
        assertEquals(
                "GABBRO_BENCH_ARMED index=1 warmupSeconds=5 measureSeconds=15",
                BenchCommands.apply(windows, "gabbro-bench window 5 15"));
        assertTrue(BenchCommands.apply(windows, "gabbro-bench").startsWith("GABBRO_BENCH_REJECTED reason=usage"));
        assertTrue(BenchCommands.apply(windows, "gabbro-bench window 5").startsWith("GABBRO_BENCH_REJECTED reason=usage"));
        assertTrue(BenchCommands.apply(windows, "gabbro-bench window -1 15").contains("reason=malformed"));
        assertTrue(BenchCommands.apply(windows, "gabbro-bench status").contains("state=active"));
    }

    @Test
    void drainClaimsEveryBenchCommandAndLeavesTheRest() {
        List<String> commands = new ArrayList<>(List.of(
                "say hi",
                "gabbro-bench window 0 10",
                "stop",
                "/gabbro-bench status"));
        assertEquals(
                List.of("gabbro-bench window 0 10", "/gabbro-bench status"),
                BenchCommands.drain(commands));
        assertEquals(List.of("say hi", "stop"), commands);
    }

    @Test
    void aSecondWindowInTheSameBatchIsRejected() {
        BenchWindows windows = BenchWindows.interactive();
        List<String> claimed = BenchCommands.drain(new ArrayList<>(List.of(
                "gabbro-bench window 0 10",
                "gabbro-bench window 0 10")));
        assertTrue(BenchCommands.apply(windows, claimed.get(0)).startsWith("GABBRO_BENCH_ARMED"));
        assertTrue(BenchCommands.apply(windows, claimed.get(1)).contains("reason=window-active"));
    }
}
