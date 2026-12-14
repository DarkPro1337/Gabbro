package org.gabbromc.gabbro.testkit;

import java.util.List;
import java.util.Map;

/** The two MVP workloads. Names match the server profile workload rules. */
public final class WorkloadCatalog {
    public static final String CONNECTED_IDLE = "connected-idle";
    public static final String SPAWN_NEIGHBORHOOD = "spawn-neighborhood";
    public static final RouteBounds SPAWN_FENCE = new RouteBounds(-32, 15, 16, 63);

    private static final Map<String, Workload> WORKLOADS = Map.of(
            CONNECTED_IDLE,
            new Workload(CONNECTED_IDLE, false, List.of(new Waypoint(-9, 48)), SPAWN_FENCE),
            SPAWN_NEIGHBORHOOD,
            new Workload(
                    SPAWN_NEIGHBORHOOD,
                    true,
                    List.of(
                            new Waypoint(-9, 48),
                            new Waypoint(-25, 48),
                            new Waypoint(-25, 56),
                            new Waypoint(-9, 56)),
                    SPAWN_FENCE));

    private WorkloadCatalog() {
    }

    public static Workload require(String name) {
        if (name == null || !WORKLOADS.containsKey(name)) {
            throw new IllegalArgumentException(
                    "workload must be connected-idle or spawn-neighborhood");
        }
        return WORKLOADS.get(name);
    }

    public static final class Workload {
        public final String name;
        public final boolean loop;
        public final List<Waypoint> waypoints;
        public final RouteBounds bounds;

        Workload(String name, boolean loop, List<Waypoint> waypoints, RouteBounds bounds) {
            this.name = name;
            this.loop = loop;
            this.waypoints = List.copyOf(waypoints);
            this.bounds = bounds;
        }
    }
}
