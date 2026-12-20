package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ServerObservabilityTest {
    @AfterEach
    void reset() {
        ServerObservability.resetForTests();
    }

    @Test
    void disabledInstrumentationRecordsNothing() {
        List<String> lines = new ArrayList<>();
        ServerObservability.install(
                new ObservabilityFlags.Snapshot(false, false, false, 60L),
                new FakeClock(),
                lines::add);
        ServerObservability obs = ServerObservability.current();
        obs.onTickBegin(0L);
        obs.onTickEnd(60_000_000L);
        obs.onSleep(1_000_000L);
        obs.onShutdown();
        assertFalse(obs.active());
        assertTrue(lines.isEmpty());
        assertEquals(0, obs.slowTicks().size());
    }

    @Test
    void exactBudgetIsNotASlowTickAndTheNextNanosecondIs() {
        List<String> lines = new ArrayList<>();
        FakeClock clock = new FakeClock();
        ServerObservability.install(
                new ObservabilityFlags.Snapshot(true, false, false, 60L),
                clock,
                lines::add);
        ServerObservability obs = ServerObservability.current();

        clock.wallMs = 1_000L;
        obs.onTickBegin(0L);
        obs.onTickEnd(TickStats.BUDGET_NANOS);
        assertEquals(0, obs.slowTicks().seen());

        obs.onTickBegin(TickStats.BUDGET_NANOS);
        obs.onTickEnd(TickStats.BUDGET_NANOS + TickStats.BUDGET_NANOS + 1L);
        assertEquals(1, obs.slowTicks().seen());
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("GABBRO_SLOW_TICK seq=2")));
        assertTrue(lines.stream().anyMatch(line -> line.contains("activeMs=50.000")));
        assertTrue(obs.slowTicks().record(0).slowTick);
        assertEquals(TickStats.BUDGET_NANOS + 1L, obs.slowTicks().record(0).activeNanos);
    }

    @Test
    void aLongIntervalWithoutASlowTickIsNotAnOverBudgetEvent() {
        List<String> lines = new ArrayList<>();
        ServerObservability.install(
                new ObservabilityFlags.Snapshot(true, false, false, 60L),
                new FakeClock(),
                lines::add);
        ServerObservability obs = ServerObservability.current();
        obs.onTickBegin(0L);
        obs.onTickEnd(5_000_000L);
        obs.onSleep(60_000_000L);
        obs.onTickBegin(70_000_000L);
        obs.onTickEnd(75_000_000L);

        assertEquals(1, obs.longIntervals());
        assertEquals(1, obs.slowTicks().seen());
        assertTrue(obs.slowTicks().record(0).longInterval);
        assertFalse(obs.slowTicks().record(0).slowTick);
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("GABBRO_LONG_INTERVAL")));
        assertTrue(lines.stream().noneMatch(line -> line.startsWith("GABBRO_SLOW_TICK")));
        assertEquals(60_000_000L, obs.sleepNanos());
    }

    @Test
    void anOpenTickAtTheNextBeginIsIncompleteAndHasNoInventedDuration() {
        ServerObservability.install(
                new ObservabilityFlags.Snapshot(true, false, false, 60L),
                new FakeClock(),
                line -> {
                });
        ServerObservability obs = ServerObservability.current();
        obs.onTickBegin(0L);
        obs.onTickBegin(50_000_000L);
        obs.onTickEnd(55_000_000L);
        assertEquals(1, obs.incompleteTicks());
        assertEquals(0, obs.slowTicks().seen());
        obs.onTickEnd(90_000_000L);
        assertEquals(1, obs.incompleteTicks());
    }

    @Test
    void periodicSummaryUsesIntervalMsptAndReportsOmittedSlowTicks() {
        List<String> lines = new ArrayList<>();
        FakeClock clock = new FakeClock();
        ServerObservability.install(
                new ObservabilityFlags.Snapshot(false, false, true, 1L),
                clock,
                lines::add);
        ServerObservability obs = ServerObservability.current();
        for (int i = 0; i < 20; i++) {
            long start = i * 50_000_000L;
            obs.onTickBegin(start);
            obs.onTickEnd(start + 10_000_000L);
        }
        assertTrue(lines.stream().noneMatch(line -> line.startsWith("GABBRO_OBS_SUMMARY")));

        obs.onTickBegin(1_000_000_000L);
        obs.onTickEnd(1_010_000_000L);
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("GABBRO_OBS_SUMMARY")));
        String summary = lines.stream().filter(line -> line.startsWith("GABBRO_OBS_SUMMARY")).findFirst().orElseThrow();
        assertTrue(summary.contains("over50ms=0"));
        assertTrue(summary.contains("meanMspt=10.000"));
        assertTrue(summary.contains("slowOmitted=0"));
    }

    @Test
    void slowTickPhaseFieldsKeepInclusiveAndExclusiveApart() {
        List<String> lines = new ArrayList<>();
        ServerObservability.install(
                new ObservabilityFlags.Snapshot(false, true, false, 60L),
                new FakeClock(),
                lines::add);
        ServerObservability obs = ServerObservability.current();
        obs.onTickBegin(0L);
        obs.beginPhase(TickPhase.PREPARE_CHUNK, 1_000_000L);
        obs.beginPhase(TickPhase.GENERATE, 2_000_000L);
        obs.endPhase(TickPhase.GENERATE, 12_000_000L);
        obs.endPhase(TickPhase.PREPARE_CHUNK, 20_000_000L);
        obs.onTickEnd(60_000_000L);

        assertEquals(1, obs.slowTicks().seen());
        SlowTickStore.Record record = obs.slowTicks().record(0);
        assertEquals(19_000_000L, record.inclusiveNanos[TickPhase.PREPARE_CHUNK.ordinal()]);
        assertEquals(9_000_000L, record.exclusiveNanos[TickPhase.PREPARE_CHUNK.ordinal()]);
        assertEquals(10_000_000L, record.inclusiveNanos[TickPhase.GENERATE.ordinal()]);
        String line = lines.stream().filter(entry -> entry.startsWith("GABBRO_SLOW_TICK")).findFirst().orElseThrow();
        assertTrue(line.contains("prepareChunkMs=19.000/9.000"));
        assertTrue(line.contains("generateMs=10.000/10.000"));
        assertFalse(line.contains("prepareChunkMs=29.000"));
    }

    @Test
    void lifetimeTickStatsStayIndependentOfObservability() {
        TickStats stats = new TickStats();
        stats.begin(0L);
        stats.end(TickStats.BUDGET_NANOS);
        stats.begin(50_000_000L);
        stats.end(50_000_000L + TickStats.BUDGET_NANOS + 1L);
        assertEquals(1, stats.snapshot().overBudget());
        assertEquals(
                "GABBRO_TICK_STATS count=2 meanMspt=50.000 p50=50.000 p95=50.000 p99=50.000 max=50.000 over50ms=1 tps=20.000 window=2",
                stats.snapshot().toLogLine());
    }

    private static final class FakeClock implements ObservabilityClock {
        long nanos;
        long wallMs = 5_000L;

        @Override
        public long nanoTime() {
            return nanos;
        }

        @Override
        public long currentTimeMillis() {
            return wallMs;
        }
    }
}
