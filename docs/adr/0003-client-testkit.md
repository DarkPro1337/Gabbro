# ADR 0003: Client TestKit for connected-player benchmarks

Status: accepted for the TestKit MVP.

## Context

Connected-player windows required a person to launch the BTA client, join, wait, walk, disconnect, and stop the server once per configuration. That manual route also varied between runs. Gabbro remains a server-side mod. The dedicated-server JAR has no client classes, and BTA 8.0.1 does not provide a modern Fabric client API that this project can call.

The loaded-chunk lookup work stays on its own branch. This ADR does not add that optimization and does not change the default server behavior.

## Decision

Ship a client-only Babric mod, Gabbro TestKit, as the Gradle source sets `testkitCore` and `testkit`. `testkitCore` has no Minecraft types and is what portable tests compile. `testkit` compiles only when the local client JAR in `client.lock` is present. `testkitJar` is `gabbro-testkit`. The server JAR does not include it, and `check` does not require the client JAR.

The mod injects three points in the BTA 8.0.1 client, with Mixin `remap` false:

| Target | Descriptor | Role |
| --- | --- | --- |
| `net.minecraft.client.Minecraft.startGame` | `()V` at HEAD | `setServer(String, int)` to the loopback benchmark |
| `net.minecraft.client.Minecraft.startGame` | `()V` at RETURN | Force pause-on-focus off, vsync off, clouds off, Discord RPC off, and a 30 FPS cap |
| `net.minecraft.client.Minecraft.runTick` | `()V` at HEAD | Readiness, workload steps, and commands |
| `net.minecraft.client.input.PlayerInput.tick` | `(Lnet/minecraft/core/entity/player/Player;)V` at RETURN | Set `moveForward`, strafe, sneak, and jump. It does not write yaw |
| `net.minecraft.core.entity.Entity.moveRelative` | `(FFF)V` at HEAD | Apply the one steered `yRot` and the forward argument. `yRotO` is left unchanged |

Movement uses that input and the existing client simulation. The mod does not teleport the player and does not write movement packets. One steering decision per client tick chooses the yaw. The first heading is applied immediately. Later changes follow the shortest arc and are limited to 15 degrees per tick. Forward is released while more than 45 degrees of turn remain. Idle arrival inside 0.75 blocks latches the hold until the player settles or leaves the 1.25 block limit. A route waypoint is accepted once, inside 0.80 blocks, and is not targeted again. Both mixins read that same decision. Readiness is a non-null local player, a `WorldClientMP`, a null screen, the chunk under the player loaded, and the overworld. Disconnect calls `WorldClientMP.sendQuittingDisconnectingPacket()` and then `Minecraft.shutdown()`.

The orchestrator is `ClientBenchmark` in the existing harness. It listens on `127.0.0.1` with an ephemeral port. The client connects and sends `HELLO` with a per-session UUID. Later lines are `PREPARE`, `START`, `STOP`, `DISCONNECT`, and the client's `READY`, `PREPARED`, `PROGRESS`, `STOPPED`, `COMPLETED`, `FAILED`, and `EXITING`. The socket thread only moves lines. The client thread that first enters `runTick` applies them. A wrong token is rejected. Hosts other than loopback are refused.

The server still records the window. An unprofiled run sends `gabbro-bench window <warmup> <measure>`. A profiled run sends `profile <workload> <warmup> <measure>`. TestKit does not pass `-XX:StartFlightRecording`. The profile command is the only recording. The client action starts when `GABBRO_BENCH_ARMED` or `GABBRO_PROFILE_READY` is logged, and stops when that window closes. There is no second MSPT recorder. `status=completed` requires a graceful server stop, `GABBRO_SHUTDOWN_COMPLETE`, the measurement line, a client `EXITING` report, and a client process that exited without being killed.

The disposable instance is Prism instance `gabbro-testkit`, built from the official client instance zip and a local copy of the client JAR. That zip's `patches/net.minecraft.json` lists `compatibleJavaMajors` as 17, so Prism launches the client on Java 17. The benchmark server stays on its own JVM, normally Temurin 21. The playable instance `BTA_MANAGED_INSTANCE` is refused by name. The driver stops only the Prism process it started, that process's descendants, and the game PID from `HELLO` when the command line or parentage shows it belongs to this instance.

## Consequences

- Ordinary players do not need the TestKit mod. The server protocol is unchanged.
- Results from this client are a new workload category. They are not evidence that an unmodified client is compatible, and they are not mixed into earlier manual sessions.
- The graphical client and the server share the workstation. A 30 FPS cap keeps the frame loop from running uncapped. Packet processing still happens once per frame, so the cap is part of the recorded client configuration.
- Identical waypoints do not make entity ticks, random ticks, or the JVM deterministic.
- Server startup properties can be passed as validated `-D` flags. This branch does not interpret an optimization flag. The loaded-chunk comparison waits for a later integration branch.
