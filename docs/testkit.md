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

Both workloads join `127.0.0.1:35583` through `Minecraft.setServer`. The client waits until the player, the multiplayer world, and the chunk under the player are usable and the screen is clear. It then walks to the first point with held forward input and stops. Inside the 0.75 block arrival radius it releases forward so it can come to rest. Within 1.5 blocks it only stops treating a slow step as a lack of progress, and it keeps steering if it is still outside 0.75. That preparation finishes before the server arms the window. When the block ahead is one step higher and the two blocks above it are clear, the client holds jump. Spawn can place the player inside solid leaves. While preparing, the client breaks a collidable block it is standing inside, using the normal dig action, until it can fall or walk. That is the same break control a player uses. It does not teleport.

Movement, or the idle hold, starts when the server logs `GABBRO_BENCH_ARMED` or, for a JFR run, `GABBRO_PROFILE_READY`. It continues through warmup and measurement. When the existing window closes, TestKit releases the inputs, disconnects, and the orchestrator stops the server. Login and the initial chunk reception are not part of the steady-state window.

The client settings written for every run are a 854 by 480 window, pause-on-focus off, vsync off, a 30 FPS cap, clouds off, reduced particles, render distance 10, and master volume 0. The offline name is `GabbroTestKit`.

## Workloads

`connected-idle` settles at block (-9, 48), which is the center (-8.5, 48.5), and keeps movement released. Drift farther than 1.25 blocks from that center fails the run.

`spawn-neighborhood` uses fixture `20261212T145620273Z-3e99910e-prep`. The route, in block coordinates, is:

1. (-9, 48)
2. (-25, 48)
3. (-25, 56)
4. (-9, 56)

The controller walks to each block center and then the next. Arrival is 0.80 blocks. The allowed floored blocks are X -32 through 15 and Z 16 through 63. The same four points are used for every configuration. There is no pathfinder. A player that stops making progress, jumps more than 4 blocks horizontally or 6 blocks vertically in one client tick, changes dimension, or leaves the fence fails the run. Leaving the straight segment by more than 2.5 blocks is recorded and does not by itself fail the run.

## Server window

Unprofiled runs send `gabbro-bench window <warmup> <measure>`. Profiled runs send `profile <workload> <warmup> <measure>`. Both use the server's existing window and, when requested, the existing JFR profile path. TestKit does not record a second MSPT series.

The session directory records the offsets between client preparation, client action start, window open, window close, and client completion. One window is one server JVM. A failed or incomplete client does not become a completed measurement.

If the server log contains `GABBRO_CHUNK_GENERATION`, a shutdown count above the ready count fails these two workloads. This branch does not emit that line. A new region file after the run also fails the run. A rewritten region file is recorded, because a chunk save is not new terrain. A missing generation line stays unavailable. It is not stored as zero.

## Control channel

The orchestrator listens on `127.0.0.1`. The client connects. Lines are UTF-8 and at most 512 characters. The first line is `HELLO token=<uuid> pid=<pid>`. The token is not written into the session files. Commands are `PREPARE`, `START`, `STOP`, and `DISCONNECT`. Reports include position, dimension, and client ticks. A mismatched token receives `REJECT` and the socket closes. The game thread is the only thread that changes movement.

## Evidence

Each invocation writes `run/benchmarks/sessions/<session>/`. `status.txt` stays `incomplete` until the server log, the client log, the scenario, and the launch configuration are present and the window closed. The summary is `summary.tsv`. `client-manifest.properties` records the fixture hash, the client and server JAR hashes, and `hostShared=true`. The launch file omits the session token. Raw recordings, the Prism instance, and the world copy stay under `run/` or the Prism data directory and are not committed.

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

Resolve any conflicts in favor of keeping both the TestKit files and the loaded-chunk server changes. Do not push `experiment/testkit-loaded-chunk`. Run the same `clientBenchmark` workload, warmup, measure, and runs twice, with the same fixture and the same client, changing only the server property that branch documents for the optimization. Keep the two session directories. Do not merge those results into the historical M2.1 or M2.2 tables.
