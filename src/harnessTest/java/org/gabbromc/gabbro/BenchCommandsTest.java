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
        assertTrue(BenchCommands.matches("profile connected-idle 10 120"));
        assertTrue(BenchCommands.matches("/gabbro-bench profile status"));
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
        String[] claimed = new String[4];
        assertEquals(2, BenchCommands.drain(commands, claimed));
        assertEquals("gabbro-bench window 0 10", claimed[0]);
        assertEquals("/gabbro-bench status", claimed[1]);
        assertEquals(List.of("say hi", "stop"), commands);
        assertEquals(0, BenchCommands.drain(commands, claimed));
    }

    @Test
    void aSecondWindowInTheSameBatchIsRejected() {
        BenchWindows windows = BenchWindows.interactive();
        List<String> commands = new ArrayList<>(List.of(
                "gabbro-bench window 0 10",
                "gabbro-bench window 0 10"));
        String[] claimed = new String[2];
        assertEquals(2, BenchCommands.drain(commands, claimed));
        assertTrue(BenchCommands.apply(windows, claimed[0]).startsWith("GABBRO_BENCH_ARMED"));
        assertTrue(BenchCommands.apply(windows, claimed[1]).contains("reason=window-active"));
    }
}
