package org.gabbromc.gabbro.testkit;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Client workload phases. Commands that arrive in the wrong phase fail the workload.
 * Measurement is not started by this type. The orchestrator does that after PREPARED.
 */
public final class WorkloadMachine {
    public enum Phase {
        IDLE,
        PREPARING,
        PREPARED,
        RUNNING,
        STOPPED,
        FAILED,
        EXITING
    }

    private Phase phase = Phase.IDLE;
    private WorkloadCatalog.Workload workload;
    private RouteJudge route;
    private int dimension = Integer.MIN_VALUE;
    private long runningTicks;
    private PlayerSample last;
    private Step lastStep;
    private String failure = "";

    public void forgiveStall() {
        if (route != null) {
            route.forgiveStall();
        }
    }

    public Phase phase() {
        return phase;
    }

    public String failure() {
        return failure;
    }

    public void prepare(String name, int dimension) {
        if (phase != Phase.IDLE && phase != Phase.STOPPED) {
            reject("phase");
            return;
        }
        this.workload = WorkloadCatalog.require(name);
        this.dimension = dimension;
        this.route = new RouteJudge(workload.waypoints, workload.bounds, dimension, workload.loop);
        this.runningTicks = 0L;
        this.failure = "";
        this.phase = Phase.PREPARING;
    }

    public void start() {
        if (phase != Phase.PREPARED) {
            reject("phase");
            return;
        }
        runningTicks = 0L;
        phase = Phase.RUNNING;
    }

    public void stop() {
        if (phase == Phase.FAILED || phase == Phase.STOPPED || phase == Phase.EXITING) {
            return;
        }
        if (phase != Phase.RUNNING && phase != Phase.PREPARED) {
            reject("phase");
            return;
        }
        phase = Phase.STOPPED;
    }

    public void disconnect() {
        if (phase == Phase.FAILED || phase == Phase.STOPPED || phase == Phase.PREPARED) {
            phase = Phase.EXITING;
            return;
        }
        reject("phase");
    }

    public void fail(String reason) {
        if (phase == Phase.FAILED || phase == Phase.EXITING) {
            return;
        }
        if (reason == null || !reason.matches("[a-z][a-z-]{0,30}")) {
            reason = "protocol";
        }
        failure = reason;
        phase = Phase.FAILED;
    }

    private void reject(String reason) {
        fail(reason);
    }

    public Step tick(PlayerSample sample) {
        Step step = next(sample);
        lastStep = step;
        return step;
    }

    private Step next(PlayerSample sample) {
        last = sample;
        if (phase == Phase.FAILED || phase == Phase.EXITING || phase == Phase.IDLE || phase == Phase.STOPPED) {
            return Step.hold(phase, last, runningTicks, route, 0F);
        }
        if (phase == Phase.PREPARING) {
            RouteJudge.Decision decision = route.approach(sample);
            if (!decision.ok()) {
                return failed(decision.fault);
            }
            if (decision.settled) {
                phase = Phase.PREPARED;
                return Step.report("PREPARED", false, 0F, phase, sample, runningTicks, decision);
            }
            return Step.move(decision, phase, sample, runningTicks);
        }
        if (phase == Phase.PREPARED) {
            RouteJudge.Decision decision = route.hold(sample);
            if (!decision.ok()) {
                return failed(decision.fault);
            }
            return Step.hold(phase, sample, runningTicks, route, decision.yaw);
        }
        runningTicks++;
        RouteJudge.Decision decision = workload.loop ? route.walk(sample) : route.hold(sample);
        if (!decision.ok()) {
            return failed(decision.fault);
        }
        if (!workload.loop) {
            return Step.hold(phase, sample, runningTicks, route, decision.yaw);
        }
        String report = runningTicks == 1L ? "MOVING" : (runningTicks % 20L == 0L ? "PROGRESS" : null);
        return new Step(phase, decision.moving, decision.yaw, report, sample, runningTicks, snapshot(decision), failure);
    }

    public long ticks() {
        return runningTicks;
    }

    public Step lastStep() {
        return lastStep;
    }

    public Map<String, String> progressFields() {
        if (route == null) {
            return Map.of();
        }
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("waypoint", Integer.toString(0));
        fields.put("lap", Integer.toString(route.laps()));
        fields.put("distance", ControlLines.number(route.distance()));
        return fields;
    }

    private Step failed(RouteJudge.Fault fault) {
        failure = fault.name().toLowerCase().replace('_', '-');
        phase = Phase.FAILED;
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("reason", failure);
        return new Step(phase, false, 0F, "FAILED", last, runningTicks, fields, failure);
    }

    private static Map<String, String> snapshot(RouteJudge.Decision decision) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("waypoint", Integer.toString(decision.waypointIndex));
        fields.put("lap", Integer.toString(decision.laps));
        fields.put("distance", ControlLines.number(decision.distance));
        fields.put("deviation", Integer.toString(decision.deviations));
        fields.put("yaw", ControlLines.number(decision.yaw));
        fields.put("turn", ControlLines.number(decision.turn));
        return fields;
    }

    public static final class Step {
        public final Phase phase;
        public final boolean moving;
        public final float yaw;
        public final String report;
        public final PlayerSample sample;
        public final long ticks;
        public final Map<String, String> fields;
        public final String failure;

        Step(
                Phase phase,
                boolean moving,
                float yaw,
                String report,
                PlayerSample sample,
                long ticks,
                Map<String, String> fields,
                String failure) {
            this.phase = phase;
            this.moving = moving;
            this.yaw = yaw;
            this.report = report;
            this.sample = sample;
            this.ticks = ticks;
            this.fields = fields == null ? Map.of() : Map.copyOf(fields);
            this.failure = failure == null ? "" : failure;
        }

        static Step hold(Phase phase, PlayerSample sample, long ticks, RouteJudge route, float yaw) {
            Map<String, String> fields = route == null
                    ? Map.of()
                    : Map.of(
                            "waypoint", "0",
                            "lap", Integer.toString(route.laps()),
                            "distance", ControlLines.number(route.distance()),
                            "yaw", ControlLines.number(yaw),
                            "turn", "0.000");
            return new Step(phase, false, yaw, null, sample, ticks, fields, "");
        }

        static Step move(RouteJudge.Decision decision, Phase phase, PlayerSample sample, long ticks) {
            return new Step(phase, decision.moving, decision.yaw, null, sample, ticks, snapshot(decision), "");
        }

        static Step report(
                String report,
                boolean moving,
                float yaw,
                Phase phase,
                PlayerSample sample,
                long ticks,
                RouteJudge.Decision decision) {
            return new Step(phase, moving, yaw, report, sample, ticks, snapshot(decision), "");
        }
    }
}
