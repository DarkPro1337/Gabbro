package org.gabbromc.gabbro.testkit;

import java.util.ArrayList;
import java.util.List;

/**
 * Waypoint follower for one connected player. It reports where to face and whether the
 * route is still valid. It does not move the player.
 */
public final class RouteJudge {
    public static final double ARRIVE = 0.75D;
    public static final double BRAKE = 1.5D;
    public static final double IDLE_LIMIT = 1.25D;
    public static final double WALK_TOLERANCE = 0.80D;
    public static final double TELEPORT_HORIZONTAL = 4.0D;
    public static final double TELEPORT_VERTICAL = 6.0D;
    public static final double DEVIATION = 2.5D;
    public static final int STUCK_TICKS = 40;
    public static final int NO_PROGRESS_TICKS = 160;
    public static final int SETTLED_TICKS = 10;

    private final List<Waypoint> waypoints;
    private final RouteBounds bounds;
    private final int dimension;
    private final boolean loop;
    private int index;
    private int laps;
    private double distance;
    private int deviations;
    private double maxDeviation;
    private PlayerSample previous;
    private double anchorX;
    private double anchorZ;
    private boolean anchored;
    private int stillTicks;
    private boolean coasting;
    private int stuckTicks;
    private int progressTicks;
    private double progressBest = Double.POSITIVE_INFINITY;
    private boolean failed;
    private boolean holding;
    private boolean headingLocked;
    private float lockedYaw;
    private final Steering steering = new Steering();

    public RouteJudge(List<Waypoint> waypoints, RouteBounds bounds, int dimension, boolean loop) {
        if (waypoints == null || waypoints.isEmpty()) {
            throw new IllegalArgumentException("a route needs a waypoint");
        }
        if (bounds == null) {
            throw new IllegalArgumentException("route bounds are missing");
        }
        this.waypoints = List.copyOf(waypoints);
        this.bounds = bounds;
        this.dimension = dimension;
        this.loop = loop;
    }

    public Decision approach(PlayerSample sample) {
        Decision fault = guard(sample);
        if (fault != null) {
            return fault;
        }
        Waypoint target = waypoints.get(0);
        double remaining = PlayerSample.horizontal(sample.x, sample.z, target.centerX(), target.centerZ());
        boolean slow = previous != null
                && step(sample) < 0.05D
                && Math.abs(sample.y - previous.y) < 0.05D;
        if (remaining <= ARRIVE) {
            holding = true;
        } else if (remaining > IDLE_LIMIT || (holding && slow && remaining > ARRIVE)) {
            holding = false;
        }
        coasting = holding;
        if (coasting || remaining <= BRAKE) {
            progressBest = Math.min(progressBest, remaining);
            progressTicks = 0;
        } else if (remaining + 0.15D < progressBest) {
            progressBest = remaining;
            progressTicks = 0;
        } else if (previous != null) {
            progressTicks++;
        }
        if (slow && !coasting) {
            stuckTicks++;
        } else {
            stuckTicks = 0;
        }
        if (stuckTicks >= STUCK_TICKS) {
            return fail(Fault.STUCK);
        }
        if (!coasting && progressTicks >= NO_PROGRESS_TICKS) {
            return fail(Fault.NO_PROGRESS);
        }
        if (coasting && slow && remaining <= ARRIVE) {
            stillTicks++;
        } else {
            stillTicks = 0;
        }
        boolean settled = stillTicks >= SETTLED_TICKS;
        if (settled && !anchored) {
            anchorX = target.centerX();
            anchorZ = target.centerZ();
            anchored = true;
            index = loop && waypoints.size() > 1 ? 1 : 0;
        }
        return moving(sample, target, !settled && !coasting, settled);
    }

    public Decision hold(PlayerSample sample) {
        Decision fault = guard(sample);
        if (fault != null) {
            return fault;
        }
        if (!anchored) {
            return fail(Fault.NO_PROGRESS);
        }
        double drift = PlayerSample.horizontal(sample.x, sample.z, anchorX, anchorZ);
        if (drift > IDLE_LIMIT) {
            return fail(Fault.MOVED);
        }
        addTravel(sample);
        previous = sample;
        return new Decision(Fault.NONE, true, false, steering.yaw(), 0F, index, laps, distance, deviations, maxDeviation);
    }

    public Decision walk(PlayerSample sample) {
        Decision fault = guard(sample);
        if (fault != null) {
            return fault;
        }
        Waypoint target = waypoints.get(index);
        double remaining = PlayerSample.horizontal(sample.x, sample.z, target.centerX(), target.centerZ());
        if (remaining + 0.15D < progressBest) {
            progressBest = remaining;
            progressTicks = 0;
        } else {
            progressTicks++;
        }
        if (step(sample) < 0.05D) {
            stuckTicks++;
        } else {
            stuckTicks = 0;
        }
        if (stuckTicks >= STUCK_TICKS) {
            return fail(Fault.STUCK);
        }
        if (progressTicks >= NO_PROGRESS_TICKS) {
            return fail(Fault.NO_PROGRESS);
        }
        noteDeviation(sample, target);
        if (remaining <= WALK_TOLERANCE) {
            advance();
            headingLocked = false;
            target = waypoints.get(index);
            progressBest = Double.POSITIVE_INFINITY;
            progressTicks = 0;
            stuckTicks = 0;
            remaining = PlayerSample.horizontal(sample.x, sample.z, target.centerX(), target.centerZ());
        }
        return moving(sample, target, true, false, desiredYaw(sample, target, remaining));
    }

    public void forgiveStall() {
        stuckTicks = 0;
        progressTicks = 0;
    }

    public int laps() {
        return laps;
    }

    public double distance() {
        return distance;
    }

    private Decision moving(PlayerSample sample, Waypoint target, boolean moving, boolean settled) {
        float desired = Heading.yawToward(sample.x, sample.z, target.centerX(), target.centerZ());
        if (!moving) {
            addTravel(sample);
            previous = sample;
            return new Decision(Fault.NONE, settled, false, steering.yaw(), 0F, index, laps, distance, deviations, maxDeviation);
        }
        return moving(sample, target, true, settled, desired);
    }

    private Decision moving(PlayerSample sample, Waypoint target, boolean moving, boolean settled, float desired) {
        addTravel(sample);
        previous = sample;
        boolean release = moving && steering.releaseForward(desired);
        float yaw = steering.advance(desired);
        return new Decision(
                Fault.NONE,
                settled,
                moving && !release,
                yaw,
                steering.applied(),
                index,
                laps,
                distance,
                deviations,
                maxDeviation);
    }

    private float desiredYaw(PlayerSample sample, Waypoint target, double remaining) {
        if (remaining > BRAKE) {
            headingLocked = false;
        }
        if (!headingLocked && remaining <= 1.0D) {
            headingLocked = true;
            lockedYaw = Heading.yawToward(sample.x, sample.z, target.centerX(), target.centerZ());
        }
        if (headingLocked) {
            return lockedYaw;
        }
        return Heading.yawToward(sample.x, sample.z, target.centerX(), target.centerZ());
    }

    private Decision guard(PlayerSample sample) {
        if (failed) {
            return fail(Fault.FAILED);
        }
        if (sample.dimension != dimension) {
            return fail(Fault.DIMENSION);
        }
        if (previous != null) {
            double horizontal = PlayerSample.horizontal(previous.x, previous.z, sample.x, sample.z);
            double vertical = Math.abs(sample.y - previous.y);
            if (horizontal > TELEPORT_HORIZONTAL || vertical > TELEPORT_VERTICAL) {
                return fail(Fault.TELEPORT);
            }
        }
        if (!bounds.contains(sample.x, sample.z)) {
            return fail(Fault.BOUNDS);
        }
        return null;
    }

    private void noteDeviation(PlayerSample sample, Waypoint target) {
        double fromX = previous == null ? sample.x : previous.x;
        double fromZ = previous == null ? sample.z : previous.z;
        if (index > 0) {
            Waypoint from = waypoints.get(index - 1);
            fromX = from.centerX();
            fromZ = from.centerZ();
        } else if (laps > 0) {
            Waypoint from = waypoints.get(waypoints.size() - 1);
            fromX = from.centerX();
            fromZ = from.centerZ();
        }
        double deviation = segmentDistance(sample.x, sample.z, fromX, fromZ, target.centerX(), target.centerZ());
        if (deviation > maxDeviation) {
            maxDeviation = deviation;
        }
        if (deviation > DEVIATION) {
            deviations++;
        }
    }

    private void advance() {
        if (!loop) {
            return;
        }
        int next = index + 1;
        if (next >= waypoints.size()) {
            index = 0;
            laps++;
            return;
        }
        index = next;
    }

    private void addTravel(PlayerSample sample) {
        if (previous != null) {
            distance += PlayerSample.horizontal(previous.x, previous.z, sample.x, sample.z);
        }
    }

    private double step(PlayerSample sample) {
        if (previous == null) {
            return Double.POSITIVE_INFINITY;
        }
        return PlayerSample.horizontal(previous.x, previous.z, sample.x, sample.z);
    }

    private Decision fail(Fault fault) {
        failed = true;
        return new Decision(fault, false, false, 0F, 0F, index, laps, distance, deviations, maxDeviation);
    }

    static double segmentDistance(double x, double z, double ax, double az, double bx, double bz) {
        double dx = bx - ax;
        double dz = bz - az;
        double length = (dx * dx) + (dz * dz);
        if (length == 0D) {
            return PlayerSample.horizontal(x, z, ax, az);
        }
        double t = (((x - ax) * dx) + ((z - az) * dz)) / length;
        if (t < 0D) {
            t = 0D;
        } else if (t > 1D) {
            t = 1D;
        }
        return PlayerSample.horizontal(x, z, ax + (t * dx), az + (t * dz));
    }

    public enum Fault {
        NONE,
        STUCK,
        NO_PROGRESS,
        MOVED,
        TELEPORT,
        DIMENSION,
        BOUNDS,
        FAILED
    }

    public static final class Decision {
        public final Fault fault;
        public final boolean settled;
        public final boolean moving;
        public final float yaw;
        public final float turn;
        public final int waypointIndex;
        public final int laps;
        public final double distance;
        public final int deviations;
        public final double maxDeviation;

        Decision(
                Fault fault,
                boolean settled,
                boolean moving,
                float yaw,
                float turn,
                int waypointIndex,
                int laps,
                double distance,
                int deviations,
                double maxDeviation) {
            this.fault = fault;
            this.settled = settled;
            this.moving = moving;
            this.yaw = yaw;
            this.turn = turn;
            this.waypointIndex = waypointIndex;
            this.laps = laps;
            this.distance = distance;
            this.deviations = deviations;
            this.maxDeviation = maxDeviation;
        }

        public boolean ok() {
            return fault == Fault.NONE;
        }
    }

    public static List<Waypoint> copy(List<Waypoint> waypoints) {
        return new ArrayList<>(waypoints);
    }
}
