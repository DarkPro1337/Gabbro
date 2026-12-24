package org.gabbromc.gabbro;

/**
 * Startup switches for server-loop and tick-phase observability. Absent means disabled.
 * Periodic reporting defaults to a 60-second interval when it is enabled. Changing a property
 * after {@link #select()} does not retarget a running server.
 */
public final class ObservabilityFlags {
    public static final String LOOP_PROPERTY = "gabbro.observability.loop";
    public static final String PHASES_PROPERTY = "gabbro.observability.phases";
    public static final String PERIODIC_PROPERTY = "gabbro.observability.periodic";
    public static final String REPORT_SECONDS_PROPERTY = "gabbro.observability.reportSeconds";
    public static final long DEFAULT_REPORT_SECONDS = 60L;

    private static final Object GATE = new Object();
    private static Snapshot effective;

    private ObservabilityFlags() {
    }

    public static Snapshot select() {
        Snapshot parsed = parse(
                System.getProperty(LOOP_PROPERTY),
                System.getProperty(PHASES_PROPERTY),
                System.getProperty(PERIODIC_PROPERTY),
                System.getProperty(REPORT_SECONDS_PROPERTY));
        synchronized (GATE) {
            if (effective == null) {
                effective = parsed;
                return parsed;
            }
            if (!effective.equals(parsed)) {
                throw new IllegalStateException("observability flags are already " + effective);
            }
            return effective;
        }
    }

    public static Snapshot current() {
        Snapshot value;
        synchronized (GATE) {
            value = effective;
        }
        if (value == null) {
            throw new IllegalStateException("observability flags have not been selected");
        }
        return value;
    }

    public static Snapshot parse(String loopRaw, String phasesRaw, String periodicRaw, String reportRaw) {
        boolean loop = parseFlag(loopRaw, LOOP_PROPERTY);
        boolean phases = parseFlag(phasesRaw, PHASES_PROPERTY);
        boolean periodic = parseFlag(periodicRaw, PERIODIC_PROPERTY);
        long reportSeconds = reportRaw == null
                ? DEFAULT_REPORT_SECONDS
                : DurationLimits.parseSeconds(reportRaw, REPORT_SECONDS_PROPERTY, 1, DurationLimits.MAX_SECONDS);
        return new Snapshot(loop, phases, periodic, reportSeconds);
    }

    public static boolean parseFlag(String raw, String name) {
        if (raw == null) {
            return false;
        }
        if (raw.equals("true")) {
            return true;
        }
        if (raw.equals("false")) {
            return false;
        }
        throw new IllegalArgumentException(name + " must be true or false when it is set");
    }

    public static void resetForTests() {
        synchronized (GATE) {
            effective = null;
        }
    }

    public record Snapshot(boolean loop, boolean phases, boolean periodic, long reportSeconds) {
        public boolean active() {
            return loop || phases || periodic;
        }

        public String toLogLine() {
            return "GABBRO_OBS_CONFIG loop=" + loop
                    + " phases=" + phases
                    + " periodic=" + periodic
                    + " reportSeconds=" + reportSeconds;
        }
    }
}
