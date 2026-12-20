package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PhaseStackTest {
    @Test
    void nestedExclusiveTimeSubtractsTheChildInclusiveSpan() {
        PhaseStack stack = new PhaseStack();
        stack.begin(TickPhase.PREPARE_CHUNK, 0L);
        stack.begin(TickPhase.GENERATE, 10L);
        stack.endTop(TickPhase.GENERATE, 40L);
        stack.endTop(TickPhase.PREPARE_CHUNK, 50L);

        assertEquals(50L, stack.inclusiveNanos(TickPhase.PREPARE_CHUNK));
        assertEquals(20L, stack.exclusiveNanos(TickPhase.PREPARE_CHUNK));
        assertEquals(30L, stack.inclusiveNanos(TickPhase.GENERATE));
        assertEquals(30L, stack.exclusiveNanos(TickPhase.GENERATE));
        assertEquals(1, stack.count(TickPhase.PREPARE_CHUNK));
        assertEquals(0, stack.incomplete());
        assertEquals(0, stack.depth());
    }

    @Test
    void nestedPrepareCallsCloseInReturnOrder() {
        PhaseStack stack = new PhaseStack();
        stack.begin(TickPhase.PREPARE_CHUNK, 0L);
        stack.begin(TickPhase.PREPARE_CHUNK, 5L);
        stack.endTop(TickPhase.PREPARE_CHUNK, 15L);
        stack.endTop(TickPhase.PREPARE_CHUNK, 25L);

        assertEquals(35L, stack.inclusiveNanos(TickPhase.PREPARE_CHUNK));
        assertEquals(25L, stack.exclusiveNanos(TickPhase.PREPARE_CHUNK));
        assertEquals(2, stack.count(TickPhase.PREPARE_CHUNK));
    }

    @Test
    void aMissingChildReturnIsIncompleteAndDoesNotInventASum() {
        PhaseStack stack = new PhaseStack();
        stack.begin(TickPhase.SAVE_WORLD, 0L);
        stack.begin(TickPhase.SAVE_CHUNKS, 5L);
        stack.endTop(TickPhase.SAVE_WORLD, 20L);

        assertEquals(1, stack.count(TickPhase.SAVE_CHUNKS));
        assertEquals(1, stack.count(TickPhase.SAVE_WORLD));
        assertEquals(15L, stack.inclusiveNanos(TickPhase.SAVE_CHUNKS));
        assertEquals(20L, stack.inclusiveNanos(TickPhase.SAVE_WORLD));
        assertEquals(5L, stack.exclusiveNanos(TickPhase.SAVE_WORLD));
        assertEquals(3, stack.incomplete());
    }

    @Test
    void recoverClosesAnOpenStackWithoutLeavingDepth() {
        PhaseStack stack = new PhaseStack();
        stack.begin(TickPhase.GENERATE, 0L);
        stack.recover(12L);
        assertEquals(0, stack.depth());
        assertEquals(12L, stack.inclusiveNanos(TickPhase.GENERATE));
        assertEquals(1, stack.incomplete());
    }

    @Test
    void outerTotalsStaySeparateFromTickTotals() {
        PhaseStack stack = new PhaseStack();
        stack.setOuter(true);
        stack.begin(TickPhase.PREPARE_CHUNK, 0L);
        stack.begin(TickPhase.GENERATE, 10L);
        stack.endTop(TickPhase.GENERATE, 40L);
        stack.endTop(TickPhase.PREPARE_CHUNK, 50L);
        stack.setOuter(false);
        stack.begin(TickPhase.GENERATE, 60L);
        stack.endTop(TickPhase.GENERATE, 70L);

        assertEquals(50L, stack.outerInclusiveNanos(TickPhase.PREPARE_CHUNK));
        assertEquals(20L, stack.outerExclusiveNanos(TickPhase.PREPARE_CHUNK));
        assertEquals(30L, stack.outerInclusiveNanos(TickPhase.GENERATE));
        assertEquals(0, stack.count(TickPhase.PREPARE_CHUNK));
        assertEquals(10L, stack.inclusiveNanos(TickPhase.GENERATE));
        assertEquals(1, stack.count(TickPhase.GENERATE));
        assertEquals(1, stack.outerCount(TickPhase.GENERATE));
    }
}
