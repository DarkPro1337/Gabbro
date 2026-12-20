package org.gabbromc.gabbro;

import java.util.Locale;
import java.util.function.Consumer;

/**
 * Optional server-loop and tick-phase observability. Existing {@link TickStats} MSPT recording
 * stays independent. Durations use monotonic nanoseconds. Wall-clock milliseconds are copied at
 * the same observation so a record can be lined up with a log line; they are not used as a
 * duration.
 *
 * <p>Active tick time is {@code MinecraftServer.doTick()}. Outer-loop work is
 * {@code NetworkListenThread.handleNetworkListenThread()} outside {@code doTick()} and
 * {@code PlayerServer.tickSendChunks()}. Sleep is the measured elapsed time of
 * {@code Thread.sleep} in {@code MinecraftServer.run()}. A tick-entry interval is the monotonic
 * gap from one {@code doTick()} entry to the next. The last completed tick has no interval.
 *
 * <p>A slow tick is a completed active duration strictly longer than 50 ms. A long interval is
 * an entry gap strictly longer than 50 ms whose previous active tick was inside that budget.
 * Long intervals are not {@code over50ms} events.
 */
public final class ServerObservability {
    public static final long INTERVAL_BUDGET_NANOS = TickStats.BUDGET_NANOS;

    private static final ServerObservability DISABLED = new ServerObservability(
            new ObservabilityFlags.Snapshot(false, false, false, ObservabilityFlags.DEFAULT_REPORT_SECONDS),
            ObservabilityClock.SYSTEM,
            line -> {
            });

    private static volatile ServerObservability instance = DISABLED;

    private final ObservabilityFlags.Snapshot flags;
    private final ObservabilityClock clock;
    private final Consumer<String> log;
    private final TickStats periodStats = new TickStats();
    private final PhaseStack phases = new PhaseStack();
    private final SlowTickStore slowTicks = new SlowTickStore();
    private final SlowTickStore.Record scratch = new SlowTickStore.Record();
    private final long[] periodInclusive = new long[TickPhase.values().length];
    private final long[] periodExclusive = new long[TickPhase.values().length];
    private final int[] periodCounts = new int[TickPhase.values().length];
    private final long[] periodOuterInclusive = new long[TickPhase.values().length];
    private final long[] periodOuterExclusive = new long[TickPhase.values().length];
    private final int[] periodOuterCounts = new int[TickPhase.values().length];
    private int periodIncompletePhases;
    private int periodOuterIncompletePhases;
    private long periodLongIntervals;

    private boolean inTick;
    private boolean openTick;
    private long sequence;
    private long tickStartNanos;
    private long lastBeginNanos;
    private boolean hasBegin;
    private long currentIntervalNanos;
    private boolean currentIntervalPresent;
    private long lastActiveNanos;
    private boolean lastTickCompleted;
    private long sleepNanos;
    private long sleepCount;
    private long networkOuterNanos;
    private long sendChunksNanos;
    private long intervalSleepNanos;
    private long intervalNetworkNanos;
    private long intervalSendChunksNanos;
    private long tickSleepNanos;
    private long tickNetworkNanos;
    private long tickSendChunksNanos;
    private long unmatchedSleep;
    private long incompleteTicks;
    private long longIntervals;
    private long periodStartedNanos;
    private boolean periodStarted;
    private long networkStartNanos;
    private boolean networkOpen;
    private long sendChunksStartNanos;
    private boolean sendChunksOpen;
    private int networkPhaseToken = -1;

    ServerObservability(ObservabilityFlags.Snapshot flags, ObservabilityClock clock, Consumer<String> log) {
        this.flags = flags;
        this.clock = clock;
        this.log = log;
        this.phases.setOuter(true);
    }

    public static void install(ObservabilityFlags.Snapshot flags, ObservabilityClock clock, Consumer<String> log) {
        instance = flags.active() ? new ServerObservability(flags, clock, log) : DISABLED;
    }

    public static void installFromFlags(Consumer<String> log) {
        install(ObservabilityFlags.current(), ObservabilityClock.SYSTEM, log);
    }

    public static ServerObservability current() {
        return instance;
    }

    public static void resetForTests() {
        instance = DISABLED;
    }

    public boolean active() {
        return flags.active();
    }

    public ObservabilityFlags.Snapshot flags() {
        return flags;
    }

    public void onTickBegin(long now) {
        if (!flags.active()) {
            return;
        }
        if (openTick) {
            incompleteTicks++;
            phases.recover(now);
            openTick = false;
        } else {
            phases.recover(now);
        }
        if (hasBegin) {
            long interval = now - lastBeginNanos;
            currentIntervalPresent = interval >= 0;
            currentIntervalNanos = currentIntervalPresent ? interval : 0L;
            if (flags.loop() && lastTickCompleted && currentIntervalPresent
                    && currentIntervalNanos > INTERVAL_BUDGET_NANOS
                    && lastActiveNanos <= TickStats.BUDGET_NANOS) {
                longIntervals++;
                periodLongIntervals++;
                recordEvent(now, lastActiveNanos, true, false);
            }
        } else {
            currentIntervalPresent = false;
            currentIntervalNanos = 0L;
            unmatchedSleep += intervalSleepNanos;
        }
        tickSleepNanos = intervalSleepNanos;
        tickNetworkNanos = intervalNetworkNanos;
        tickSendChunksNanos = intervalSendChunksNanos;
        intervalSleepNanos = 0L;
        intervalNetworkNanos = 0L;
        intervalSendChunksNanos = 0L;
        lastBeginNanos = now;
        hasBegin = true;
        tickStartNanos = now;
        sequence++;
        openTick = true;
        inTick = true;
        lastTickCompleted = false;
        if (flags.phases()) {
            accumulatePeriodOuterPhases();
        }
        phases.resetOuterTotals();
        phases.resetTotals();
        phases.setOuter(false);
        if (!periodStarted) {
            periodStarted = true;
            periodStartedNanos = now;
        }
        if (flags.periodic()) {
            periodStats.begin(now);
        }
    }

    public void onTickEnd(long now) {
        if (!flags.active() || !openTick) {
            return;
        }
        phases.recover(now);
        inTick = false;
        openTick = false;
        long duration = now - tickStartNanos;
        if (duration < 0) {
            duration = 0;
        }
        lastActiveNanos = duration;
        lastTickCompleted = true;
        if (flags.periodic()) {
            periodStats.end(now);
        }
        if (flags.phases()) {
            accumulatePeriodPhases();
        }
        phases.setOuter(true);
        if (duration > TickStats.BUDGET_NANOS) {
            recordEvent(now, duration, false, true);
        }
        if (periodStarted && now - periodStartedNanos >= reportNanos()) {
            if (flags.periodic()) {
                publishPeriod(now, false);
            } else {
                rotateDiagnosticWindow(now, false);
            }
        }
    }

    public void onSleep(long elapsedNanos) {
        if (!flags.loop()) {
            return;
        }
        long elapsed = elapsedNanos < 0 ? 0 : elapsedNanos;
        sleepNanos += elapsed;
        sleepCount++;
        intervalSleepNanos += elapsed;
    }

    public void onNetworkBegin(long now) {
        if (!flags.loop() && !flags.phases()) {
            return;
        }
        networkStartNanos = now;
        networkOpen = true;
        networkPhaseToken = -1;
        if (flags.phases() && inTick) {
            networkPhaseToken = phases.begin(TickPhase.NETWORK, now);
        }
    }

    public void onNetworkEnd(long now) {
        if (!networkOpen) {
            return;
        }
        networkOpen = false;
        long elapsed = now - networkStartNanos;
        if (elapsed < 0) {
            elapsed = 0;
        }
        if (flags.phases() && networkPhaseToken >= 0) {
            phases.end(TickPhase.NETWORK, networkPhaseToken, now);
            networkPhaseToken = -1;
        } else if (flags.loop() && !inTick) {
            networkOuterNanos += elapsed;
            intervalNetworkNanos += elapsed;
        }
    }

    public void onSendChunksBegin(long now) {
        if (!flags.loop()) {
            return;
        }
        sendChunksStartNanos = now;
        sendChunksOpen = true;
    }

    public void onSendChunksEnd(long now) {
        if (!sendChunksOpen) {
            return;
        }
        sendChunksOpen = false;
        long elapsed = now - sendChunksStartNanos;
        if (elapsed < 0) {
            elapsed = 0;
        }
        sendChunksNanos += elapsed;
        intervalSendChunksNanos += elapsed;
    }

    public void beginPhase(TickPhase phase, long now) {
        if (!flags.phases()) {
            return;
        }
        phases.begin(phase, now);
    }

    public void endPhase(TickPhase phase, long now) {
        if (!flags.phases()) {
            return;
        }
        phases.endTop(phase, now);
    }

    public void onShutdown() {
        if (!flags.active()) {
            return;
        }
        long now = clock.nanoTime();
        if (openTick) {
            incompleteTicks++;
            phases.recover(now);
            openTick = false;
            inTick = false;
        }
        if (flags.phases()) {
            phases.recover(now);
            accumulatePeriodOuterPhases();
            phases.resetOuterTotals();
        }
        if (flags.periodic() && periodStarted) {
            publishPeriod(now, true);
        } else if (periodStarted) {
            rotateDiagnosticWindow(now, true);
        } else if (slowTicks.omitted() > 0 || slowTicks.sampled() > 0 || slowTicks.size() > 0) {
            flushUnpublished();
            log.accept(eventAccountingLine(true));
        }
        if (flags.loop()) {
            log.accept(loopSummaryLine());
        }
    }

    SlowTickStore slowTicks() {
        return slowTicks;
    }

    TickStats periodStats() {
        return periodStats;
    }

    PhaseStack phases() {
        return phases;
    }

    long longIntervals() {
        return longIntervals;
    }

    long incompleteTicks() {
        return incompleteTicks;
    }

    long sleepNanos() {
        return sleepNanos;
    }

    private void recordEvent(long now, long activeNanos, boolean longInterval, boolean slowTick) {
        scratch.sequence = sequence;
        scratch.wallClockMs = clock.currentTimeMillis();
        scratch.nanoTime = now;
        scratch.activeNanos = activeNanos;
        scratch.intervalNanos = currentIntervalNanos;
        scratch.intervalPresent = currentIntervalPresent;
        scratch.sleepNanos = longInterval ? intervalSleepNanos : tickSleepNanos;
        scratch.networkOuterNanos = longInterval ? intervalNetworkNanos : tickNetworkNanos;
        scratch.sendChunksNanos = longInterval ? intervalSendChunksNanos : tickSendChunksNanos;
        scratch.slowTick = slowTick;
        scratch.longInterval = longInterval;
        scratch.outerPhases = longInterval;
        if (flags.phases() && slowTick) {
            phases.copyInclusive(scratch.inclusiveNanos);
            phases.copyExclusive(scratch.exclusiveNanos);
            phases.copyCounts(scratch.counts);
            scratch.incompletePhases = phases.incomplete();
        } else if (flags.phases() && longInterval) {
            phases.copyOuterInclusive(scratch.inclusiveNanos);
            phases.copyOuterExclusive(scratch.exclusiveNanos);
            phases.copyOuterCounts(scratch.counts);
            scratch.incompletePhases = phases.outerIncomplete();
        } else {
            clearPhaseFields(scratch);
        }
        int stored = slowTicks.offer(scratch);
        if (stored >= 0 && slowTicks.shouldLog(slowTick)) {
            slowTicks.markPublished(stored);
            log.accept(formatRecord(scratch));
        }
    }

    private void flushUnpublished() {
        flushUnpublished(true);
        flushUnpublished(false);
    }

    private void flushUnpublished(boolean slowTick) {
        int index = slowTicks.unpublishedIndex(slowTick);
        while (index >= 0) {
            if (!slowTicks.shouldFlush(slowTick)) {
                return;
            }
            slowTicks.markPublished(index);
            log.accept(formatRecord(slowTicks.record(index)));
            index = slowTicks.unpublishedIndex(slowTick);
        }
    }

    private void publishPeriod(long now, boolean shutdown) {
        flushUnpublished();
        TickStats.Snapshot snapshot = periodStats.snapshot();
        StringBuilder line = new StringBuilder(256);
        line.append("GABBRO_OBS_SUMMARY");
        line.append(" shutdown=").append(shutdown);
        line.append(" periodMs=").append(formatMs(now - periodStartedNanos));
        line.append(" count=").append(snapshot.count());
        line.append(" meanMspt=").append(format(snapshot.meanMspt()));
        line.append(" p50=").append(format(snapshot.p50Mspt()));
        line.append(" p95=").append(format(snapshot.p95Mspt()));
        line.append(" p99=").append(format(snapshot.p99Mspt()));
        line.append(" max=").append(format(snapshot.maxMspt()));
        line.append(" over50ms=").append(snapshot.overBudget());
        line.append(" tps=").append(format(snapshot.ticksPerSecond()));
        line.append(" window=").append(snapshot.windowSize());
        line.append(" periodLongIntervals=").append(periodLongIntervals);
        line.append(" periodSlowSeen=").append(slowTicks.periodSlowSeen());
        line.append(" periodSlowStored=").append(slowTicks.periodSlowStored());
        line.append(" periodSlowOmitted=").append(slowTicks.periodSlowOmitted());
        line.append(" periodLongSeen=").append(slowTicks.periodLongSeen());
        line.append(" periodLongStored=").append(slowTicks.periodLongStored());
        line.append(" periodLongOmitted=").append(slowTicks.periodLongOmitted());
        line.append(" periodLongSampled=").append(slowTicks.periodLongSampled());
        line.append(" periodSlowLogged=").append(slowTicks.periodSlowLogged());
        line.append(" periodLongLogged=").append(slowTicks.periodLongLogged());
        line.append(" lifetimeLongIntervals=").append(longIntervals);
        line.append(" lifetimeSlowSeen=").append(slowTicks.slowSeen());
        line.append(" lifetimeSlowOmitted=").append(slowTicks.slowOmitted());
        line.append(" lifetimeLongSeen=").append(slowTicks.longSeen());
        line.append(" lifetimeLongOmitted=").append(slowTicks.longOmitted());
        line.append(" lifetimeSampled=").append(slowTicks.sampled());
        line.append(" incompleteTicks=").append(incompleteTicks);
        if (flags.loop()) {
            line.append(" sleepMs=").append(formatMs(sleepNanos));
            line.append(" sleepCount=").append(sleepCount);
            line.append(" networkOuterMs=").append(formatMs(networkOuterNanos));
            line.append(" sendChunksMs=").append(formatMs(sendChunksNanos));
            line.append(" unmatchedSleepMs=").append(formatMs(unmatchedSleep));
        }
        if (flags.phases()) {
            appendPhases(line);
        }
        log.accept(line.toString());
        periodStats.reset();
        resetPeriodPhases();
        periodLongIntervals = 0L;
        periodStarted = true;
        periodStartedNanos = now;
        slowTicks.drainPeriod();
        if (shutdown) {
            periodStarted = false;
        }
    }

    private void rotateDiagnosticWindow(long now, boolean shutdown) {
        flushUnpublished();
        if (slowTicks.periodSeen() > 0 || slowTicks.periodOmitted() > 0 || slowTicks.periodSampled() > 0) {
            log.accept(eventAccountingLine(shutdown));
        }
        periodLongIntervals = 0L;
        periodStarted = true;
        periodStartedNanos = now;
        slowTicks.drainPeriod();
    }

    private void accumulatePeriodPhases() {
        for (TickPhase phase : TickPhase.values()) {
            int index = phase.ordinal();
            periodInclusive[index] += phases.inclusiveNanos(phase);
            periodExclusive[index] += phases.exclusiveNanos(phase);
            periodCounts[index] += phases.count(phase);
        }
        periodIncompletePhases += phases.incomplete();
    }

    private void accumulatePeriodOuterPhases() {
        for (TickPhase phase : TickPhase.values()) {
            int index = phase.ordinal();
            periodOuterInclusive[index] += phases.outerInclusiveNanos(phase);
            periodOuterExclusive[index] += phases.outerExclusiveNanos(phase);
            periodOuterCounts[index] += phases.outerCount(phase);
        }
        periodOuterIncompletePhases += phases.outerIncomplete();
    }

    private void resetPeriodPhases() {
        for (int i = 0; i < periodInclusive.length; i++) {
            periodInclusive[i] = 0L;
            periodExclusive[i] = 0L;
            periodCounts[i] = 0;
            periodOuterInclusive[i] = 0L;
            periodOuterExclusive[i] = 0L;
            periodOuterCounts[i] = 0;
        }
        periodIncompletePhases = 0;
        periodOuterIncompletePhases = 0;
    }

    private void appendPhases(StringBuilder line) {
        line.append(" incompletePhases=").append(periodIncompletePhases);
        line.append(" outerIncompletePhases=").append(periodOuterIncompletePhases);
        appendPhaseTotals(line, "", periodCounts, periodInclusive, periodExclusive);
        appendPhaseTotals(line, "loop", periodOuterCounts, periodOuterInclusive, periodOuterExclusive);
    }

    private void appendPhaseTotals(
            StringBuilder line, String prefix, int[] counts, long[] inclusive, long[] exclusive) {
        for (TickPhase phase : TickPhase.values()) {
            int index = phase.ordinal();
            if (counts[index] == 0) {
                continue;
            }
            String id = prefix.isEmpty() ? phase.id() : prefix + capitalize(phase.id());
            line.append(' ').append(id).append("Count=").append(counts[index]);
            line.append(' ').append(id).append("InclusiveMs=").append(formatMs(inclusive[index]));
            line.append(' ').append(id).append("ExclusiveMs=").append(formatMs(exclusive[index]));
        }
    }

    private static String capitalize(String id) {
        return Character.toUpperCase(id.charAt(0)) + id.substring(1);
    }

    private String eventAccountingLine(boolean shutdown) {
        return "GABBRO_OBS_EVENTS shutdown=" + shutdown
                + " periodSlowSeen=" + slowTicks.periodSlowSeen()
                + " periodSlowStored=" + slowTicks.periodSlowStored()
                + " periodSlowOmitted=" + slowTicks.periodSlowOmitted()
                + " periodLongSeen=" + slowTicks.periodLongSeen()
                + " periodLongStored=" + slowTicks.periodLongStored()
                + " periodLongOmitted=" + slowTicks.periodLongOmitted()
                + " periodLongSampled=" + slowTicks.periodLongSampled()
                + " periodSlowLogged=" + slowTicks.periodSlowLogged()
                + " periodLongLogged=" + slowTicks.periodLongLogged()
                + " lifetimeSlowSeen=" + slowTicks.slowSeen()
                + " lifetimeSlowOmitted=" + slowTicks.slowOmitted()
                + " lifetimeLongSeen=" + slowTicks.longSeen()
                + " lifetimeLongOmitted=" + slowTicks.longOmitted()
                + " lifetimeSampled=" + slowTicks.sampled();
    }

    private static void clearPhaseFields(SlowTickStore.Record record) {
        for (int i = 0; i < record.inclusiveNanos.length; i++) {
            record.inclusiveNanos[i] = 0L;
            record.exclusiveNanos[i] = 0L;
            record.counts[i] = 0;
        }
        record.incompletePhases = 0;
    }

    private String loopSummaryLine() {
        return "GABBRO_OBS_LOOP sleepMs=" + formatMs(sleepNanos)
                + " sleepCount=" + sleepCount
                + " networkOuterMs=" + formatMs(networkOuterNanos)
                + " sendChunksMs=" + formatMs(sendChunksNanos)
                + " longIntervals=" + longIntervals
                + " unmatchedSleepMs=" + formatMs(unmatchedSleep)
                + " incompleteTicks=" + incompleteTicks;
    }

    private String formatRecord(SlowTickStore.Record record) {
        StringBuilder line = new StringBuilder(256);
        line.append(record.slowTick ? "GABBRO_SLOW_TICK" : "GABBRO_LONG_INTERVAL");
        line.append(" seq=").append(record.sequence);
        line.append(" wallMs=").append(record.wallClockMs);
        line.append(" nano=").append(record.nanoTime);
        line.append(" activeMs=").append(formatMs(record.activeNanos));
        line.append(" intervalMs=").append(record.intervalPresent ? formatMs(record.intervalNanos) : "n/a");
        if (flags.loop()) {
            line.append(" sleepMs=").append(formatMs(record.sleepNanos));
            line.append(" networkOuterMs=").append(formatMs(record.networkOuterNanos));
            line.append(" sendChunksMs=").append(formatMs(record.sendChunksNanos));
        }
        if (flags.phases() && (record.slowTick || record.longInterval)) {
            line.append(" incompletePhases=").append(record.incompletePhases);
            String prefix = record.outerPhases ? "loop" : "";
            for (TickPhase phase : TickPhase.values()) {
                int index = phase.ordinal();
                if (record.counts[index] == 0) {
                    continue;
                }
                String id = prefix.isEmpty() ? phase.id() : prefix + capitalize(phase.id());
                line.append(' ').append(id).append("Ms=")
                        .append(formatMs(record.inclusiveNanos[index]));
                line.append('/').append(formatMs(record.exclusiveNanos[index]));
            }
        }
        line.append(" omitted=").append(slowTicks.omitted());
        return line.toString();
    }

    private long reportNanos() {
        return DurationLimits.secondsToNanos(flags.reportSeconds());
    }

    private static String formatMs(long nanos) {
        return format(nanos / 1_000_000.0);
    }

    private static String format(double value) {
        if (!Double.isFinite(value)) {
            return "n/a";
        }
        return String.format(Locale.ROOT, "%.3f", value);
    }
}
