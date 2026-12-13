# Gabbro TestKit

TestKit automates two connected-player workloads with the real BTA 8.0.1 client. It is a client-only mod. The Gabbro server JAR does not contain it, and a normal player does not install it.

The architecture is [ADR 0003](adr/0003-client-testkit.md). These runs are a new workload category. Do not compare them with the manual sessions in the M2.1 or M2.2 findings, and do not treat a TestKit client as an unmodified-client check.

## One-time setup

This is separate from every later benchmark run.

1. Leave the playable Prism instance `BTA_MANAGED_INSTANCE` alone. TestKit refuses that directory name.
2. Install Temurin 17 as well as the server JDK. The official client instance allows Java 17 only (`compatibleJavaMajors` in `patches/net.minecraft.json`). Prism rejects Java 21 for this instance. The server process stays on the benchmark JVM, normally Temurin 21. Override the client runtime with `-Pgabbro.bench.clientJava` if it is not under `Program Files\Eclipse Adoptium\jdk-17*`.
3. Install Prism Launcher where the default Windows paths can see it:
   - `%LOCALAPPDATA%\Programs\PrismLauncher\prismlauncher.exe`
   - `%APPDATA%\PrismLauncher`
4. Keep the local client files recorded in `client.lock`. The build verifies them and does not download them.
   - `upstream/jars/bta.v8.0.1.client.jar`
   - `upstream/babric/8.0.1/bta_fabric_instance_8.0.1.zip`
5. The verified client JAR is the BTA 8.0.1 client, SHA-1 `47f9d17b96ac3dba9cff6678485a972cf4ed7f15`, SHA-256 `389f042bfd5c02f2bb282303a679a2371e6d6d8c80c6d7afec0a9f48c749b982`, 58525948 bytes. The official patch text records a different size. The hash is the check that matches.
6. The warm fixture `20261212T145620273Z-3e99910e-prep` must already exist under `run/benchmarks/fixtures`. TestKit copies it. It does not regenerate it and does not modify the original.

The first `clientBenchmark` creates `%APPDATA%\PrismLauncher\instances\gabbro-testkit` from the official instance zip, a local jarmod copy, and `gabbro-testkit.jar`. The jarmod patch uses Prism's local `jarMods` entry. The filename is `jarmods/bta-v8.0.1.jar`. Prism does not download that client JAR. It removes the zip's HalpLibe and Mod Menu jars from that copy. Prism is started with `--offline`, so it will not download libraries and it will not use a Microsoft account. Before launch, the orchestrator copies the Fabric libraries named in the instance patch into Prism's shared `libraries` folder and checks the patch SHA-256. Those jars are not the game client. A missing or mismatched hash stops the run. This does not change the playable instance.

## Repeated runs

The default is one Gabbro server, one client, two seconds of warmup, and five seconds of measurement. The client and the server share the workstation.

```bat
.\gradlew.bat clientBenchmark --console=plain
.\gradlew.bat clientBenchmark --console=plain "-Pgabbro.bench.workload=spawn-neighborhood"
```

PowerShell needs the quotes. Other properties:

| Property | Default | Meaning |
| --- | --- | --- |
| `gabbro.bench.workload` | `connected-idle` | `connected-idle` or `spawn-neighborhood` |
| `gabbro.bench.warmup` | `2` | Seconds before the measured window |
| `gabbro.bench.measure` | `5` | Measured seconds |
| `gabbro.bench.runs` | `1` | Independent server JVMs, from 1 to 20 |
| `gabbro.bench.jfr` | `false` | `true` uses the existing `profile` command |
| `gabbro.bench.serverProperties` | empty | Comma-separated `name=value` pairs, passed as `-D` on the server only |
| `gabbro.bench.prism` | the default Prism executable | |
| `gabbro.bench.prismData` | `%APPDATA%\PrismLauncher` | |
| `gabbro.bench.instance` | `instances\gabbro-testkit` under that data directory | The directory name must stay `gabbro-testkit` |
| `gabbro.bench.clientJava` | a discovered Temurin 17 `javaw` | Required major version for this Prism instance |

`benchmark`, `profileSession`, and `smokeTest` are unchanged. Do not run them while a client benchmark holds `run/benchmarks/benchmark.lock`.

## What the client does

Both workloads join `127.0.0.1:35583` through `Minecraft.setServer`. The client waits until the player, the multiplayer world, and the chunk under the player are usable and the screen is clear. It then walks to the first point with held forward input and stops. Inside the 0.75 block arrival radius it releases forward and keeps that hold until it has settled, or until it leaves the 1.25 block idle limit. Within 1.5 blocks it only stops treating a slow step as a lack of progress. The first heading is applied immediately. After that, yaw changes by at most 15 degrees per client tick along the shortest arc, including across -180 and +180. Forward is released while more than 45 degrees of turn remain, so a corner is a turn and then a walk, not a camera flip. A route point is accepted once the player is inside 0.80 blocks and is not targeted again if momentum carries the player past it. That preparation finishes before the server arms the window. When the block ahead is one step higher and the two blocks above it are clear, the client holds jump. Spawn can place the player inside solid leaves. While preparing, the client breaks a collidable block it is standing inside, using the normal dig action, until it can fall or walk. Each new block is logged as `GABBRO_TESTKIT_DIG` and copied to `preparation-digs.txt`. That is the same break control a player uses. It does not teleport.

Movement, or the idle hold, starts when the server logs `GABBRO_BENCH_ARMED` or, for a JFR run, `GABBRO_PROFILE_READY`. It continues through warmup and measurement. When the existing window closes, TestKit releases the inputs, disconnects, calls `Minecraft.shutdown()`, and then `System.exit(0)` so the game process ends. The orchestrator destroys the Prism process it started only after that game process has exited. Destroying the game process is not a completed run. The orchestrator then stops the server. Login and the initial chunk reception are not part of the steady-state window.

The client settings written for every run are a 854 by 480 window, pause-on-focus off, vsync off, a 30 FPS cap, clouds off, reduced particles, render distance 10, and master volume 0. The offline name is `GabbroTestKit`.

## Workloads

`connected-idle` settles at block (-9, 48), which is the center (-8.5, 48.5), and keeps movement released. Drift farther than 1.25 blocks from that center fails the run.

`spawn-neighborhood` uses fixture `20261212T145620273Z-3e99910e-prep`. The route, in block coordinates, is:

1. (-9, 48)
2. (-25, 48)
3. (-25, 56)
4. (-9, 56)

The controller walks to each block center and then the next. Arrival is 0.80 blocks and is accepted once. `progress.txt` records `yaw` and `turn` on progress lines so a review can see that the heading did not reverse every tick. The client log also records `GABBRO_TESTKIT_STEER` when the waypoint changes or the applied turn reverses by at least 5 degrees. Those fields are not a performance series. Lap count, waypoint order, the fence, and distance can be compared across repeated runs. Positions are not required to match. The allowed floored blocks are X -32 through 15 and Z 16 through 63. The same four points are used for every configuration. There is no pathfinder. A player that stops making progress, jumps more than 4 blocks horizontally or 6 blocks vertically in one client tick, changes dimension, or leaves the fence fails the run. Leaving the straight segment by more than 2.5 blocks is recorded and does not by itself fail the run.

## Server window

Unprofiled runs send `gabbro-bench window <warmup> <measure>`. Profiled runs send `profile <workload> <warmup> <measure>`. The server JVM does not get `-XX:StartFlightRecording`. The profile command starts the one workload recording. A completed profile run requires `GABBRO_PROFILE_COMPLETED`, a non-empty readable `recording.jfr`, and completed `metrics.properties`, `gc.properties`, and `workload.properties`. TestKit does not record a second MSPT series.

`startedOffsetMs` is when the orchestrator writes `START`. `clientMovingOffsetMs` is when the client reports its first running tick. The difference is `startSentToClientMoveMs`. The send time is not the moment the player starts moving.

`gc-summary.txt` has two lines. `process` counts every pause in the server GC log. `window` counts pauses inside the measurement window. A profiled window uses the JVM uptime bounds in `gc.properties`. An unprofiled window uses the harness offsets from process start and is labeled `approximate`. Startup, preparation, and shutdown pauses stay on the process line.

The session directory records the offsets between client preparation, client action start, window open, window close, and client completion. One window is one server JVM. A failed or incomplete client does not become a completed measurement.

If the server log contains `GABBRO_CHUNK_GENERATION`, a shutdown count above the ready count fails these two workloads. This branch does not emit that line. A new region file after the run also fails the run. A rewritten region file is recorded, because a chunk save is not new terrain. A missing generation line stays unavailable. It is not stored as zero.

## Control channel

The orchestrator listens on `127.0.0.1`. The client connects. Lines are UTF-8 and at most 512 characters. The first line is `HELLO token=<uuid> pid=<pid>`. The token is not written into the session files. Commands are `PREPARE`, `START`, `STOP`, and `DISCONNECT`. Reports include position, dimension, and client ticks. A mismatched token receives `REJECT` and the socket closes. The game thread is the only thread that changes movement.

## Evidence

Each invocation writes `run/benchmarks/sessions/<session>/`. `status.txt` stays `incomplete` until the manifest and the run evidence have been written, and it is written last. `completed` also requires server exit 0, `GABBRO_SHUTDOWN_COMPLETE` after a normal `stop`, no fatal server line, the measurement line before shutdown, client `COMPLETED` and `EXITING`, the server line `lost connection: disconnect.quitting`, and confirmed termination of the owned client without destroying it. Prism writes `Process exited with code N` for the game. That number is `clientExit` when the line is present. A missing line stays `unavailable` and is not stored as zero. `launcherExit` is Prism's own process code when Prism exits by itself. Stopping Prism after the game has already exited is `launcherForced` and does not supply either code. `clientProtocol=graceful` means the client messages and the server disconnect agreed. Destroying the game is recorded and is not a completed run. A live pid that does not belong to this instance is left alone. The summary is `summary.tsv`. `client-manifest.properties` records the Git revision, dirty state, server JAR, Babric zip, client JAR, and TestKit JAR hashes, both JVM versions, the requested server properties, and `hostShared=true`. The launch file omits the session token. If the server logs `GABBRO_OPTIMIZATION id=loaded-chunk-lookup`, that flag must match the requested `-Dgabbro.optimization.loaded-chunk-lookup` value and `workload.properties` when a profile wrote one. This branch's server does not log that line, so the state stays `unavailable`. Requesting `true` without the line fails the run. Raw recordings, the Prism instance, and the world copy stay under `run/` or the Prism data directory and are not committed.

## Limits

The client and the server share one workstation. A 30 FPS cap avoids an uncapped renderer. The client still processes packets once per frame, so that cap is part of the comparison and must stay the same for every configuration. Identical waypoints do not make the simulation deterministic.

Passing `gabbro.bench.serverProperties` only checks the tokens and adds `-D` flags. It does not enable loaded-chunk lookup. That comparison belongs on a local integration branch, described below. Do not push that branch as part of this work.

## Later loaded-chunk comparison

After this branch is available locally, a temporary integration branch can combine it with the loaded-chunk work without publishing that combination:

```bat
git fetch origin
git switch --detach origin/feature/client-testkit
git switch -c experiment/testkit-loaded-chunk
git merge origin/feature/loaded-chunk-lookup
```

Resolve any conflicts in favor of keeping both the TestKit files and the loaded-chunk server changes. Do not push `experiment/testkit-loaded-chunk`. Run the same workload, warmup, measure, runs, and client twice. Change only the server property. Keep the two session directories. Do not merge those results into the historical M2.1 or M2.2 tables.

```bat
.\gradlew.bat clientBenchmark --console=plain "-Pgabbro.bench.workload=connected-idle" "-Pgabbro.bench.warmup=10" "-Pgabbro.bench.measure=120" "-Pgabbro.bench.serverProperties=gabbro.optimization.loaded-chunk-lookup=false"
.\gradlew.bat clientBenchmark --console=plain "-Pgabbro.bench.workload=connected-idle" "-Pgabbro.bench.warmup=10" "-Pgabbro.bench.measure=120" "-Pgabbro.bench.serverProperties=gabbro.optimization.loaded-chunk-lookup=true"
.\gradlew.bat clientBenchmark --console=plain "-Pgabbro.bench.workload=spawn-neighborhood" "-Pgabbro.bench.warmup=10" "-Pgabbro.bench.measure=120" "-Pgabbro.bench.serverProperties=gabbro.optimization.loaded-chunk-lookup=false"
.\gradlew.bat clientBenchmark --console=plain "-Pgabbro.bench.workload=spawn-neighborhood" "-Pgabbro.bench.warmup=10" "-Pgabbro.bench.measure=120" "-Pgabbro.bench.serverProperties=gabbro.optimization.loaded-chunk-lookup=true"
```

On this branch the `true` command fails closed, because the server does not report the optimization. Use those four commands on the integration branch, where the server logs the flag.
