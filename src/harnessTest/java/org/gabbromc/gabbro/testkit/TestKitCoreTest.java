package org.gabbromc.gabbro.testkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class TestKitCoreTest {
    private static final RouteBounds FENCE = WorkloadCatalog.SPAWN_FENCE;

    @Test
    void catalogRejectsAnUnknownWorkload() {
        assertThrows(IllegalArgumentException.class, () -> WorkloadCatalog.require("new-chunks"));
        assertEquals(4, WorkloadCatalog.require("spawn-neighborhood").waypoints.size());
        assertFalse(WorkloadCatalog.require("connected-idle").loop);
        assertTrue(WorkloadCatalog.require("spawn-neighborhood").loop);
    }

    @Test
    void spawnFenceUsesFlooredBlocks() {
        assertTrue(FENCE.contains(-32.0D, 16.0D));
        assertTrue(FENCE.contains(15.9D, 63.9D));
        assertFalse(FENCE.contains(-32.1D, 48.0D));
        assertFalse(FENCE.contains(-8.5D, 15.9D));
    }

    @Test
    void approachSettlesOnlyAfterThePlayerStopsAtTheWaypoint() {
        RouteJudge route = idleRoute();
        PlayerSample at = at(-8.5D, 48.5D);
        assertFalse(route.approach(at).settled);
        RouteJudge.Decision settled = null;
        for (int tick = 0; tick < RouteJudge.SETTLED_TICKS; tick++) {
            settled = route.approach(at);
        }
        assertTrue(settled.settled);
        assertTrue(settled.ok());
        assertEquals(0, settled.waypointIndex);
    }

    @Test
    void approachDoesNotSettleWhileThePlayerIsStillFalling() {
        RouteJudge route = idleRoute();
        route.approach(new PlayerSample(-8.5D, 134.0D, 48.5D, 0));
        RouteJudge.Decision falling = null;
        double y = 134.0D;
        for (int tick = 0; tick < RouteJudge.SETTLED_TICKS + 2; tick++) {
            y -= 0.4D;
            falling = route.approach(new PlayerSample(-8.5D, y, 48.5D, 0));
        }
        assertFalse(falling.settled);
        RouteJudge.Decision settled = null;
        PlayerSample landed = new PlayerSample(-8.5D, y, 48.5D, 0);
        for (int tick = 0; tick < RouteJudge.SETTLED_TICKS + 1; tick++) {
            settled = route.approach(landed);
        }
        assertTrue(settled.settled);
    }

    @Test
    void walkAdvancesAndCountsALap() {
        RouteJudge route = neighborhood();
        settle(route);
        double[][] corners = {
            {-24.5D, 48.5D},
            {-24.5D, 56.5D},
            {-8.5D, 56.5D},
            {-8.5D, 48.5D}
        };
        double x = -8.5D;
        double z = 48.5D;
        for (double[] corner : corners) {
            while (Math.hypot(corner[0] - x, corner[1] - z) > 0.2D) {
                double distance = Math.hypot(corner[0] - x, corner[1] - z);
                double step = Math.min(3.0D, distance);
                x += (corner[0] - x) / distance * step;
                z += (corner[1] - z) / distance * step;
                RouteJudge.Decision decision = route.walk(at(x, z));
                assertTrue(decision.ok(), decision.fault.toString());
            }
        }
        assertEquals(1, route.laps());
        assertTrue(route.distance() > 30D);
    }

    @Test
    void toleranceDoesNotSkipADistantWaypoint() {
        RouteJudge route = neighborhood();
        settle(route);
        RouteJudge.Decision decision = route.walk(at(-10.0D, 48.5D));
        assertEquals(1, decision.waypointIndex);
        assertTrue(decision.moving);
    }

    @Test
    void idleDriftAndBoundsAndTeleportFail() {
        RouteJudge idle = idleRoute();
        settle(idle);
        assertEquals(RouteJudge.Fault.MOVED, idle.hold(at(-8.5D + 1.3D, 48.5D)).fault);
        assertEquals(RouteJudge.Fault.BOUNDS, idleRoute().approach(at(-33.0D, 48.5D)).fault);
        RouteJudge teleport = idleRoute();
        teleport.approach(at(-8.5D, 48.5D));
        assertEquals(RouteJudge.Fault.TELEPORT, teleport.approach(at(-8.5D + 5.0D, 48.5D)).fault);
        RouteJudge dimension = idleRoute();
        dimension.approach(at(-8.5D, 48.5D));
        assertEquals(RouteJudge.Fault.DIMENSION, dimension.approach(new PlayerSample(-8.5D, 128D, 48.5D, 1)).fault);
    }

    @Test
    void stuckAndNoProgressFailTheWalk() {
        RouteJudge stuck = neighborhood();
        settle(stuck);
        stuck.walk(at(-8.5D, 48.5D));
        RouteJudge.Fault fault = RouteJudge.Fault.NONE;
        for (int tick = 0; tick < RouteJudge.STUCK_TICKS; tick++) {
            RouteJudge.Decision decision = stuck.walk(at(-8.5D, 48.5D));
            if (!decision.ok()) {
                fault = decision.fault;
                break;
            }
        }
        assertEquals(RouteJudge.Fault.STUCK, fault);

        RouteJudge stalled = neighborhood();
        settle(stalled);
        stalled.walk(at(-12.0D, 48.5D));
        fault = RouteJudge.Fault.NONE;
        for (int tick = 0; tick < RouteJudge.NO_PROGRESS_TICKS; tick++) {
            RouteJudge.Decision decision = stalled.walk(at(-12.0D + (tick % 2) * 0.06D, 48.5D));
            if (!decision.ok()) {
                fault = decision.fault;
                break;
            }
        }
        assertEquals(RouteJudge.Fault.NO_PROGRESS, fault);
    }

    @Test
    void deviationIsRecordedInsideTheFence() {
        RouteJudge route = neighborhood();
        settle(route);
        RouteJudge.Decision decision = route.walk(at(-8.5D, 52.0D));
        assertTrue(decision.ok());
        assertTrue(decision.deviations > 0);
    }

    @Test
    void workloadRejectsCommandsInTheWrongPhase() {
        WorkloadMachine machine = new WorkloadMachine();
        machine.start();
        assertEquals(WorkloadMachine.Phase.FAILED, machine.phase());
        machine = new WorkloadMachine();
        machine.prepare("connected-idle", 0);
        PlayerSample at = at(-8.5D, 48.5D);
        WorkloadMachine.Step step = null;
        for (int tick = 0; tick < RouteJudge.SETTLED_TICKS + 1; tick++) {
            step = machine.tick(at);
        }
        assertEquals("PREPARED", step.report);
        machine.start();
        assertEquals(WorkloadMachine.Phase.RUNNING, machine.phase());
        step = machine.tick(at);
        assertEquals(1L, step.ticks);
        machine.stop();
        machine.disconnect();
        assertEquals(WorkloadMachine.Phase.EXITING, machine.phase());
    }

    @Test
    void failureStopsTheWorkloadAndKeepsTheFirstReason() {
        WorkloadMachine machine = new WorkloadMachine();
        machine.prepare("connected-idle", 0);
        machine.fail("connection");
        machine.fail("protocol");
        assertEquals("connection", machine.failure());
        WorkloadMachine.Step step = machine.tick(at(-8.5D, 48.5D));
        assertFalse(step.moving);
        assertEquals(WorkloadMachine.Phase.FAILED, step.phase);
        machine.disconnect();
        assertEquals(WorkloadMachine.Phase.EXITING, machine.phase());
    }

    @Test
    void controlLinesRejectMalformedInput() {
        String token = "11111111-1111-1111-1111-111111111111";
        ControlLines.Message hello = ControlLines.parse(ControlLines.hello(token, 42L));
        assertEquals("HELLO", hello.type);
        assertEquals("42", hello.field("pid"));
        assertThrows(IllegalArgumentException.class, () -> ControlLines.parse("HELLO token=nope pid=1"));
        assertThrows(IllegalArgumentException.class, () -> ControlLines.parse("START extra=1"));
        assertThrows(IllegalArgumentException.class, () -> ControlLines.parse("PREPARE workload=new-chunks"));
        assertThrows(IllegalArgumentException.class, () -> ControlLines.parse("FAILED reason=Bad x=0 y=0 z=0 dimension=0 ticks=0"));
        ControlLines.Message failed = ControlLines.parse(ControlLines.status(
                "FAILED", new PlayerSample(1D, 2D, 3D, 0), 4L, java.util.Map.of("reason", "stuck")));
        assertEquals("stuck", failed.field("reason"));
        assertEquals("1.000", failed.field("x"));
        assertThrows(IllegalArgumentException.class, () -> ControlLines.parse("READY x=NaN y=0 z=0 dimension=0 ticks=0"));
        assertThrows(IllegalArgumentException.class, () -> ControlLines.parse(null));
    }

    @Test
    void serverPropertiesAndGenerationStayStrict() {
        assertEquals(List.of("-Dgabbro.example=on"), ServerProperties.jvmArguments("gabbro.example=on"));
        assertThrows(IllegalArgumentException.class, () -> ServerProperties.jvmArguments("gabbro.diagnostic.loaded-chunk-consistency=true"));
        assertThrows(IllegalArgumentException.class, () -> ServerProperties.jvmArguments("bad,"));
        GenerationEvidence.Result missing = GenerationEvidence.read("server ready");
        assertFalse(missing.present);
        assertEquals(-1, missing.generatedAfterReady);
        GenerationEvidence.Result present = GenerationEvidence.read(
                "GABBRO_CHUNK_GENERATION phase=ready count=4\nGABBRO_CHUNK_GENERATION phase=shutdown count=6\n");
        assertTrue(present.present);
        assertEquals(2, present.generatedAfterReady);
    }

    @Test
    void headingFacesPositiveXAtNegativeNinety() {
        float yaw = Heading.yawToward(0D, 0D, 10D, 0D);
        assertEquals(-90F, yaw, 0.01F);
        assertEquals(0F, Heading.yawToward(0D, 0D, 0D, 10D), 0.01F);
    }

    @Test
    void headingCrossesTheBranchCutByTheShortestArc() {
        assertEquals(2F, Heading.shortest(179F, -179F), 0.01F);
        assertEquals(-2F, Heading.shortest(-179F, 179F), 0.01F);
        assertEquals(-179F, Heading.step(179F, -179F, 15F), 0.01F);
    }

    @Test
    void steeringTurnsNinetyDegreesWithoutReversing() {
        Steering steering = new Steering();
        float yaw = steering.advance(0F);
        int sign = 0;
        for (int tick = 0; tick < 20 && Math.abs(Heading.shortest(yaw, -90F)) > 0.01F; tick++) {
            float next = steering.advance(-90F);
            float delta = Heading.shortest(yaw, next);
            assertTrue(Math.abs(delta) <= Steering.MAX_STEP + 0.01F);
            int deltaSign = (int) Math.signum(delta);
            if (deltaSign != 0) {
                if (sign == 0) {
                    sign = deltaSign;
                }
                assertEquals(sign, deltaSign);
            }
            yaw = next;
        }
        assertEquals(-90F, yaw, 0.01F);
    }

    @Test
    void steeringTurnsHalfwayAroundWithoutReversing() {
        Steering steering = new Steering();
        float yaw = steering.advance(0F);
        int sign = 0;
        for (int tick = 0; tick < 30 && Math.abs(Heading.shortest(yaw, 180F)) > 0.01F; tick++) {
            float next = steering.advance(180F);
            float delta = Heading.shortest(yaw, next);
            int deltaSign = (int) Math.signum(delta);
            if (deltaSign != 0) {
                if (sign == 0) {
                    sign = deltaSign;
                }
                assertEquals(sign, deltaSign);
            }
            yaw = next;
        }
        assertEquals(180F, Math.abs(yaw), 0.01F);
    }

    @Test
    void arrivalHysteresisDoesNotToggleAroundTheThreshold() {
        RouteJudge route = idleRoute();
        route.approach(at(-8.5D, 46.0D));
        assertFalse(route.approach(at(-8.5D, 48.5D)).moving);
        assertFalse(route.approach(at(-8.5D, 49.2D)).moving);
        assertFalse(route.approach(at(-8.5D, 48.7D)).moving);
        RouteJudge.Decision resumed = route.approach(at(-8.5D, 50.2D));
        float toward = Heading.yawToward(-8.5D, 50.2D, -8.5D, 48.5D);
        for (int tick = 0; tick < 12 && !resumed.moving; tick++) {
            resumed = route.approach(at(-8.5D, 50.2D));
        }
        assertTrue(resumed.ok());
        assertTrue(resumed.moving);
        assertTrue(Math.abs(Heading.shortest(resumed.yaw, toward)) <= Steering.RELEASE_FORWARD);
    }

    @Test
    void overshootAcceptsTheWaypointAndFacesTheNextLeg() {
        RouteJudge route = neighborhood();
        settle(route);
        route.walk(at(-11.0D, 48.5D));
        route.walk(at(-14.0D, 48.5D));
        route.walk(at(-17.0D, 48.5D));
        route.walk(at(-20.0D, 48.5D));
        route.walk(at(-23.0D, 48.5D));
        RouteJudge.Decision arrived = route.walk(at(-24.2D, 48.5D));
        assertEquals(2, arrived.waypointIndex);
        RouteJudge.Decision past = route.walk(at(-26.0D, 48.5D));
        assertEquals(2, past.waypointIndex);
        float backTowardOld = Heading.yawToward(-26.0D, 48.5D, -24.5D, 48.5D);
        assertTrue(Math.abs(Heading.shortest(past.yaw, backTowardOld)) > 45F);
    }

    @Test
    void optimizationMarkerAgreesWithTheRequestOrStaysUnavailable() {
        assertEquals("absent", OptimizationEvidence.requested(""));
        assertEquals("true", OptimizationEvidence.requested("gabbro.optimization.loaded-chunk-lookup=true"));
        OptimizationEvidence.Result missing = OptimizationEvidence.read("server ready", "absent", "");
        assertEquals("unavailable", missing.state);
        assertTrue(missing.ok());
        assertFalse(OptimizationEvidence.read("server ready", "true", "").ok());
        String enabled = """
                GABBRO_INITIALIZED version=0.0.1-SNAPSHOT bta=8.0.1
                GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=true
                GABBRO_OPTIMIZATION id=loaded-chunk-lookup applied=true
                Done (10ns)!
                """;
        assertTrue(OptimizationEvidence.read(enabled, "true", "loadedChunkLookup=true\n").ok());
        assertFalse(OptimizationEvidence.read(enabled, "false", "").ok());
        assertFalse(OptimizationEvidence.read(enabled, "true", "loadedChunkLookup=false\n").ok());
    }

    private static RouteJudge idleRoute() {
        return new RouteJudge(List.of(new Waypoint(-9, 48)), FENCE, 0, false);
    }

    @Test
    void preparationDigDistinguishesCollisionBreakabilityAndConfirmedChange() {
        assertFalse(PreparationDig.aheadAllowed(false));
        assertTrue(PreparationDig.aheadAllowed(true));
        assertTrue(PreparationDig.jumpableStep(true, false, false));
        assertFalse(PreparationDig.jumpableStep(true, true, false));
        assertTrue(PreparationDig.blockingGeometry(true, true));
        assertFalse(PreparationDig.blocking(true, true, false));
        assertTrue(PreparationDig.blocking(true, true, true));
        assertFalse(PreparationDig.breakable(false, 1.5F));
        assertFalse(PreparationDig.breakable(true, -1F));
        assertTrue(PreparationDig.shouldAttempt(true, true));
        assertFalse(PreparationDig.shouldAttempt(true, false));
        assertTrue(PreparationDig.confirmedBlockChange(-9, 128, 48, 18, 0, -9, 128, 48, 0, 0));
        assertFalse(PreparationDig.confirmedBlockChange(-9, 128, 48, 18, 0, -9, 128, 48, 18, 0));
    }

    @Test
    void digConfirmationRequiresABlockStateChangeAtTheOriginalTarget() {
        assertTrue(PreparationDig.confirmedBlockChange(-9, 127, 48, 18, 2, -9, 127, 48, 0, 0));
        assertTrue(PreparationDig.confirmedBlockChange(-9, 127, 48, 18, 2, -9, 127, 48, 18, 0));
        assertFalse(
                PreparationDig.confirmedBlockChange(-9, 127, 48, 18, 2, -9, 127, 48, 18, 2),
                "the player leaving the collision box is not a block-state change");
        assertFalse(PreparationDig.confirmedBlockChange(-9, 127, 48, 18, 2, -8, 127, 48, 0, 0));
    }

    @Test
    void preparationEvidenceRequiresPreparedAndIdleSettlement() {
        String idle = "PREPARED x=-8.500 y=128.000 z=48.500 dimension=0 ticks=10\n"
                + "COMPLETED x=-8.500 y=128.000 z=48.500 dimension=0 ticks=40\n";
        assertEquals("", PreparationEvidence.problem(idle, "connected-idle"));
        assertEquals("preparation-missing", PreparationEvidence.problem(
                "COMPLETED x=-8.500 y=128.000 z=48.500 dimension=0 ticks=40\n", "connected-idle"));
        assertEquals("preparation-unsettled", PreparationEvidence.problem(
                "PREPARED x=-8.500 y=128.000 z=48.500 dimension=0 ticks=10\n"
                        + "COMPLETED x=-8.500 y=120.000 z=48.500 dimension=0 ticks=40\n",
                "connected-idle"));
        assertEquals("", PreparationEvidence.propertiesProblem("prepared=true\npreparedY=128.000\n"));
        assertEquals("preparation-missing", PreparationEvidence.propertiesProblem(""));
    }

    @Test
    void startupScreensFailBeforeAPlayerExists() {
        assertEquals("missing-minecraft", StartupScreens.failure(
                "net.minecraft.client.gui.error.ScreenMissingMinecraft", false, false));
        assertEquals("java-arch", StartupScreens.failure(
                "net.minecraft.client.gui.error.ScreenBadJavaArch", false, false));
        assertEquals("menu", StartupScreens.failure("net.minecraft.client.gui.ScreenMainMenu", false, false));
        assertEquals("", StartupScreens.failure("net.minecraft.client.gui.ScreenMainMenu", true, false));
        assertEquals("connection", StartupScreens.failure(
                "net.minecraft.client.gui.ScreenConnectFailed", false, false));
    }

    @Test
    void headlessMixinsStayOffUnlessHeadlessIsEnabled() {
        assertTrue(HeadlessMixins.apply("org.gabbromc.gabbro.testkit.client.mixin.PlayerControllerMixin", false));
        assertFalse(HeadlessMixins.apply("org.gabbromc.gabbro.testkit.client.mixin.HeadlessMinecraftMixin", false));
        assertTrue(HeadlessMixins.apply("org.gabbromc.gabbro.testkit.client.mixin.HeadlessMinecraftMixin", true));
    }

    private static RouteJudge neighborhood() {
        WorkloadCatalog.Workload workload = WorkloadCatalog.require("spawn-neighborhood");
        return new RouteJudge(workload.waypoints, workload.bounds, 0, true);
    }

    private static void settle(RouteJudge route) {
        PlayerSample at = at(-8.5D, 48.5D);
        for (int tick = 0; tick < RouteJudge.SETTLED_TICKS + 1; tick++) {
            route.approach(at);
        }
    }

    private static PlayerSample at(double x, double z) {
        return new PlayerSample(x, 128D, z, 0);
    }
}
