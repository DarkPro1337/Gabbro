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
   - `upstream/jars/minecraft.b1.7.3.client.jar` for the headless backend only
5. Obtain those files yourself. The BTA 8.0.1 client is the jarmod at the `source-url` in `client.lock`. The official client instance zip is the `instance-zip-url` in the same lock. Copy those two files to the paths in `client.lock` and run `verifyClient`. The Prism backend does not need Minecraft b1.7.3. Headless launch merges that JAR, so copy it as well and run `verifyHeadlessClient`. Minecraft b1.7.3 is Mojang's launcher object `https://launcher.mojang.com/v1/objects/43db9b498cb67058d2e12d394e6507722e71bb45/client.jar`. A size or hash mismatch stops the build. Gabbro does not redistribute those binaries.
6. The verified client JAR is the BTA 8.0.1 client, SHA-1 `47f9d17b96ac3dba9cff6678485a972cf4ed7f15`, SHA-256 `389f042bfd5c02f2bb282303a679a2371e6d6d8c80c6d7afec0a9f48c749b982`, 58525948 bytes. The official patch text records a different size. The hash is the check that matches. That JAR is a jarmod over Minecraft b1.7.3, SHA-1 `43db9b498cb67058d2e12d394e6507722e71bb45`, SHA-256 `af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c`, 1465375 bytes. Direct launch must merge both.
7. The warm fixture `20261212T145620273Z-3e99910e-prep` must already exist under `run/benchmarks/fixtures`. TestKit copies it. It does not regenerate it and does not modify the original.

The first `clientBenchmark` creates `%APPDATA%\PrismLauncher\instances\gabbro-testkit` from the official instance zip, a local jarmod copy, and `gabbro-testkit.jar`. The jarmod patch uses Prism's local `jarMods` entry. The filename is `jarmods/bta-v8.0.1.jar`. Prism does not download that client JAR. It removes the zip's HalpLibe and Mod Menu jars from that copy. Prism is started with `--offline`, so it will not download libraries and it will not use a Microsoft account. Before launch, the orchestrator copies the Fabric libraries named in the instance patch into Prism's shared `libraries` folder and checks the patch SHA-256. Those jars are not the game client. A missing or mismatched hash stops the run. This does not change the playable instance.

## Backends

`clientBenchmark` still defaults to the graphical Prism backend. `gabbro.bench.backend=prism|headless` selects the backend for `clientBenchmark` and `clientBenchmarkMatrix`. `headlessClientBenchmark` forces the headless backend. The long-term default for automated client benchmarks is intended to be headless after correctness and reproducibility are accepted. That default has not changed. The headless backend requires Linux x86_64 and refuses to launch on any other platform.

A matrix specification may set `backend=prism` or `backend=headless`. An omitted field stays Prism, including the existing diagnostic and M2.2 example files. A declared specification backend that disagrees with `gabbro.bench.backend` fails before a server or a client starts. Session manifests record `backend`, window size, FPS limit, client and server JVM versions, and the Minecraft b1.7.3 hash. Headless manifests also record the merged game JAR hash. Matrix identity records the same backend, window, and, for headless, those two hashes. A pair whose cells used different backends is `incompatible`. A session with `diagnosticClientJfr=true` is not matrix evidence.

Prism remains the optional graphical reference. Do not compare a headless session with a historical graphical-client measurement, including the M2.1 and M2.2 tables.

## Headless backend

`headlessClientBenchmark` merges the verified Minecraft b1.7.3 JAR with the BTA jarmod, then launches that game JAR through `KnotClient`. It does not start Prism, a display server, or a software renderer.

The first headless launch prepares `run/headless` from the verified local inputs:

1. Check the Minecraft b1.7.3 JAR and the BTA client JAR against `client.lock`.
2. Merge those two JARs into `run/headless/game/bta-8.0.1.jar`. Vanilla entries stay unless the jarmod replaces them. Signature files are dropped. Directory entries are kept. Entry names are sorted and timestamps are zero, so the same inputs produce the same JAR. Publication of that destination is exclusive across threads and processes. The lock file is `run/headless/game/bta-8.0.1.jar.publish.lock`. After the lock is acquired, a JAR whose SHA-256 stamp already matches the merged bytes and the input hashes is left in place. Otherwise the publisher writes a unique partial JAR, records that hash in a stamp partial, moves the JAR into place, and then moves the stamp. The integrity check accepts the destination only when the stamp matches. Partial files are removed after success and after failure. A killed process can leave its own partial, and a kill between the two moves can leave a pair that the check rejects. The next publish rebuilds a rejected pair. `run/benchmarks/benchmark.lock` is separate. A second benchmark invocation fails immediately instead of sharing that run.
3. Extract the Fabric loader named by the instance zip and check its SHA-256.
4. Download each Fabric and Linux LWJGL 3.3.3 library named by the instance patches into `run/headless/libraries`, and check the patch hash. Existing files with a matching hash are reused. A mismatch stops the launch. These downloads are libraries, not the game client.
5. Extract Linux `.so` natives into `run/headless/natives`.

`HeadlessMixinPlugin` applies the headless mixins only when the orchestrator sets `-Dgabbro.testkit.headless=true`. The Prism backend does not apply those mixins. Runtime `HeadlessMode` guards remain as a second check. Common TestKit mixins, including `PlayerControllerMixin`, stay applied on both backends. Mandatory hooks use `require = 1` and `defaultRequire = 1`. They replace the GLFW window with a dummy `GameWindow`, skip sound, shader compilation, texture upload, lightmap setup, particle ticks, HUD drawing, resource download, skin and image downloads, and camera rendering. World ticks, player movement, collision, and packet processing stay on the original client loop. The dummy window sleeps to the same 30 FPS cap. Native OpenGL entry points cannot be Mixin targets. Remaining native calls are avoided by skipping the Java callers.

`verifyHeadlessMixins` inspects the same verified merged game JAR and loader classpath that the headless launcher uses. The audit checks that each named method exists and is not native. It does not prove that Mixin applied a hook at runtime, that the dummy window replaced GLFW, or that a remaining native call is unreachable.

Each headless run writes `client-native-maps.txt` at startup, READY, PREPARED, OPENED, and COMPLETED. Each phase records whether `/proc` inspection succeeded. Missing or unreadable `maps`, `fd`, `environ`, or Unix socket tables are unavailable inspection and fail the run. `/proc/PID/fd` socket links are `socket:[inode]`; display sockets are resolved through `/proc/net/unix` to paths such as `/tmp/.X11-unix` or Wayland. The run fails if the dummy window was not installed, if GLFW window initialization ran, if any required phase has a display socket, if `DISPLAY` or `WAYLAND_DISPLAY` is set, or if a software rasterizer is mapped. A clean later phase does not hide a violation in an earlier phase. GLFW or LWJGL class initialization may still map `libglfw` or other JNI libraries. That mapping is recorded. It is not by itself a created window or OpenGL context. These snapshots are sampled diagnostic evidence of the inspected `/proc` state at those five moments. They are not exhaustive proof of all native activity between samples.

`headlessClientProfile` records a diagnostic client JFR under `run/diagnostics/headless-client/<session>/`. That recording is not a benchmark session and is not comparable with server `profile` evidence.

## Repeated runs

The default is one Gabbro server, one client, two seconds of warmup, and five seconds of measurement. The client and the server share the workstation.

```bat
.\gradlew.bat clientBenchmark --console=plain
.\gradlew.bat clientBenchmark --console=plain "-Pgabbro.bench.workload=spawn-neighborhood"
.\gradlew.bat headlessClientBenchmark --console=plain
.\gradlew.bat clientBenchmark --console=plain "-Pgabbro.bench.backend=headless"
.\gradlew.bat headlessClientProfile --console=plain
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
| `gabbro.bench.backend` | `prism` | `prism` or `headless`. `clientBenchmarkMatrix` uses this when the specification omits `backend` |

`benchmark`, `profileSession`, and `smokeTest` are unchanged. Do not run them while a client benchmark holds `run/benchmarks/benchmark.lock`.

## What the client does

Both workloads join `127.0.0.1:35583` through `Minecraft.setServer`. The client waits until the player, the multiplayer world, and the chunk under the player are usable and the screen is clear. It then walks to the first point with held forward input and stops. Inside the 0.75 block arrival radius it releases forward and keeps that hold until it has settled, or until it leaves the 1.25 block idle limit. Within 1.5 blocks it only stops treating a slow step as a lack of progress. The first heading is applied immediately. After that, yaw changes by at most 15 degrees per client tick along the shortest arc, including across -180 and +180. Forward is released while more than 45 degrees of turn remain, so a corner is a turn and then a walk, not a camera flip. A route point is accepted once the player is inside 0.80 blocks and is not targeted again if momentum carries the player past it. That preparation finishes before the server arms the window. When the block ahead is one step higher and the two blocks above it are clear, the client holds jump. Spawn can place the player inside solid leaves. While preparing and moving, the client breaks blocking collision geometry that overlaps the player, and blocking geometry immediately ahead that is not a single jumpable step, one block at a time, using the normal dig action, until it can fall or walk. Ahead digs run only while the movement step is moving. A target must have a collision box and must be breakable: collide-checkable and hardness at least 0. Each attempt is logged as `GABBRO_TESTKIT_DIG`. `GABBRO_TESTKIT_DIG_CONFIRMED` is logged only when the block id or metadata at the original target coordinates changes. The player leaving that block's collision box is not a confirmation. Both lines are copied to `preparation-digs.txt`. `preparation.properties` records whether preparation finished, the prepared and completed Y, and the attempt and confirmed counts. That is the same break control a player uses. It does not teleport. The vanilla client clears break progress when the attack key is up, so TestKit keeps that preparation dig active until the blocking block is gone, then releases the dig on completion, target change, failure, and timeout. Water is not a collide-check target for breaking, so it is not treated as a breakable dig target.

Movement, or the idle hold, starts when the server logs `GABBRO_BENCH_ARMED` or, for a JFR run, `GABBRO_PROFILE_READY`. It continues through warmup and measurement. When the existing window closes, TestKit releases the inputs, disconnects, calls `Minecraft.shutdown()`, and then `System.exit(0)` so the game process ends. The orchestrator destroys the Prism process it started only after that game process has exited. Destroying the game process is not a completed run. The orchestrator then stops the server. Login and the initial chunk reception are not part of the steady-state window.

The client settings written for every run are a 854 by 480 window, pause-on-focus off, vsync off, a 30 FPS cap, clouds off, reduced particles, render distance 10, and master volume 0. The offline name is `GabbroTestKit`. Headless options also disable Discord rich presence and sound-file download.

## Workloads

`connected-idle` settles at block (-9, 48), which is the center (-8.5, 48.5), and keeps movement released. Drift farther than 1.25 blocks from that center fails the run. Preparation waits until both horizontal and vertical motion are below 0.05 blocks per tick, so a player who is still falling is not treated as settled. Spawn position can still differ across sessions. After settlement, the idle check is the horizontal hold, not a required Y.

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

The session directory records the offsets between client preparation, client action start, window open, window close, and client completion. One window is one server JVM. A failed or incomplete client does not become a completed measurement. An accepted cell must have finished preparation. Connected-idle also requires that prepared Y and completed Y differ by less than 0.05. Paired cells are not required to share positions or dig counts. Headless sessions also keep `client-native-maps.txt` in the run directory. Matrix acceptance and continuation revalidate that file and the headless JAR hashes.

The integrated server logs `GABBRO_CHUNK_GENERATION` at ready and at shutdown. A shutdown count above the ready count fails these two workloads. A new region file after the run also fails the run. A rewritten region file is recorded, because a chunk save is not new terrain. A missing generation line stays unavailable. It is not stored as zero.

## Control channel

The orchestrator listens on `127.0.0.1`. The client connects. Lines are UTF-8 and at most 512 characters. The first line is `HELLO token=<uuid> pid=<pid>`. The token is not written into the session files. Commands are `PREPARE`, `START`, `STOP`, and `DISCONNECT`. Reports include position, dimension, and client ticks. A mismatched token receives `REJECT` and the socket closes. The game thread is the only thread that changes movement.

## Evidence

Each invocation writes `run/benchmarks/sessions/<session>/`. `status.txt` stays `incomplete` until the manifest and the run evidence have been written, and it is written last. `completed` also requires server exit 0, `GABBRO_SHUTDOWN_COMPLETE` after a normal `stop`, no fatal server line, the measurement line before shutdown, client `COMPLETED` and `EXITING`, the server line `lost connection: disconnect.quitting`, and confirmed termination of the owned client without destroying it. Prism writes `Process exited with code N` for the game. That number is `clientExit` when the line is present. A missing line stays `unavailable` and is not stored as zero. `launcherExit` is Prism's own process code when Prism exits by itself. Stopping Prism after the game has already exited is `launcherForced` and does not supply either code. `clientProtocol=graceful` means the client messages and the server disconnect agreed. Destroying the game is recorded and is not a completed run. A live pid that does not belong to this instance is left alone. The summary is `summary.tsv`. `client-manifest.properties` records the Git revision, dirty state, server JAR, Babric zip, client JAR, and TestKit JAR hashes, both JVM versions, the requested server properties, and `hostShared=true`. The launch file omits the session token. The integrated server logs `GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=true|false`. That flag must match the requested `-Dgabbro.optimization.loaded-chunk-lookup` value, or the default `false` when the property is absent, and `workload.properties` when a profile wrote one. `enabled=true` also requires `applied=true` before the server is ready. Requesting `true` without the enabled line fails the run. Raw recordings, the Prism instance, and the world copy stay under `run/` or the Prism data directory and are not committed.

## Limits

The client and the server share one workstation. A 30 FPS cap avoids an uncapped renderer. The client still processes packets once per frame, so that cap is part of the comparison and must stay the same for every configuration. Identical waypoints do not make the simulation deterministic. Headless and Prism sessions are different measurement categories.

Passing `gabbro.bench.serverProperties` checks the tokens and adds `-D` flags on that one server. `gabbro.diagnostic.loaded-chunk-consistency` is rejected. Loaded-chunk lookup is integrated on current `dev`. A single session can request it directly:

```bat
.\gradlew.bat clientBenchmark --console=plain "-Pgabbro.bench.workload=connected-idle" "-Pgabbro.bench.warmup=2" "-Pgabbro.bench.measure=5" "-Pgabbro.bench.serverProperties=gabbro.optimization.loaded-chunk-lookup=true"
```

Ordered pairs belong to `clientBenchmarkMatrix`. The specification, continuation, and acceptance rules are in [the matrix runner](benchmarks/matrix.md). Historical M2.1 and M2.2 tables stay as they were recorded. A new matrix does not rewrite them.
