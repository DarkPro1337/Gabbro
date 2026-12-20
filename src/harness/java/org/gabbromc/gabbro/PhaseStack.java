package org.gabbromc.gabbro;

/**
 * Nested phase accounting for one server thread. A parent {@link #end} restores the stack if a
 * child threw and skipped its own return. Inclusive and exclusive totals stay separate.
 */
public final class PhaseStack {
    public static final int MAX_DEPTH = 32;

    private final TickPhase[] phases = new TickPhase[MAX_DEPTH];
    private final long[] starts = new long[MAX_DEPTH];
    private final long[] childInclusive = new long[MAX_DEPTH];
    private final long[] inclusiveNanos = new long[TickPhase.values().length];
    private final long[] exclusiveNanos = new long[TickPhase.values().length];
    private final int[] counts = new int[TickPhase.values().length];
    private int depth;
    private int incomplete;

    public int begin(TickPhase phase, long now) {
        if (depth == MAX_DEPTH) {
            incomplete++;
            return -1;
        }
        phases[depth] = phase;
        starts[depth] = now;
        childInclusive[depth] = 0L;
        depth++;
        return depth;
    }

    public void end(TickPhase phase, int token, long now) {
        if (token < 0) {
            return;
        }
        while (depth > token) {
            pop(now, true);
        }
        if (depth == 0 || depth != token || phases[depth - 1] != phase) {
            incomplete++;
            return;
        }
        pop(now, false);
    }

    /**
     * Ends the innermost open phase when it matches {@code phase}. Nested calls of the same
     * method therefore close in return order without a mixin-side token stack.
     */
    public void endTop(TickPhase phase, long now) {
        if (depth == 0 || phases[depth - 1] != phase) {
            incomplete++;
            recover(now);
            return;
        }
        pop(now, false);
    }

    public void recover(long now) {
        while (depth > 0) {
            pop(now, true);
        }
    }

    public void resetTotals() {
        for (int i = 0; i < inclusiveNanos.length; i++) {
            inclusiveNanos[i] = 0L;
            exclusiveNanos[i] = 0L;
            counts[i] = 0;
        }
        incomplete = 0;
    }

    public long inclusiveNanos(TickPhase phase) {
        return inclusiveNanos[phase.ordinal()];
    }

    public long exclusiveNanos(TickPhase phase) {
        return exclusiveNanos[phase.ordinal()];
    }

    public int count(TickPhase phase) {
        return counts[phase.ordinal()];
    }

    public int incomplete() {
        return incomplete;
    }

    public int depth() {
        return depth;
    }

    public void copyInclusive(long[] target) {
        System.arraycopy(inclusiveNanos, 0, target, 0, inclusiveNanos.length);
    }

    public void copyExclusive(long[] target) {
        System.arraycopy(exclusiveNanos, 0, target, 0, exclusiveNanos.length);
    }

    public void copyCounts(int[] target) {
        System.arraycopy(counts, 0, target, 0, counts.length);
    }

    private void pop(long now, boolean incompleteSample) {
        depth--;
        TickPhase phase = phases[depth];
        long inclusive = now - starts[depth];
        if (inclusive < 0) {
            inclusive = 0;
        }
        long exclusive = inclusive - childInclusive[depth];
        if (exclusive < 0) {
            exclusive = 0;
        }
        int index = phase.ordinal();
        inclusiveNanos[index] += inclusive;
        exclusiveNanos[index] += exclusive;
        counts[index]++;
        if (depth > 0) {
            childInclusive[depth - 1] += inclusive;
        }
        if (incompleteSample) {
            incomplete++;
        }
        phases[depth] = null;
    }
}
