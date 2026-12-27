# Local development

The Gradle server tasks use disposable worlds under `run/`. For a world that survives restarts, see [Persistent multiplayer server](#persistent-multiplayer-server-linux).

Artifact hashes stay in `upstream.lock` and `babric.lock`. Version strings are a separate check, described in [the loader ADR](adr/0001-loader-integration.md). Benchmark windows, `profileSession`, and measured results are in [the methodology](benchmarks/methodology.md), [the idle baseline](benchmarks/m2.0-findings.md), and [the connected-player profiles](benchmarks/m2.1-findings.md).

The build coordinates are `org.gabbromc:gabbro:0.0.1-SNAPSHOT`. `build` writes `build/libs/gabbro-0.0.1-SNAPSHOT.jar`. Nothing is published from this repository.

## Server tasks

`smokeTest` runs the three tasks below on the Java 21 toolchain. Each uses `-Xms512M -Xmx1G` and `--offline`. The world name is `baseline`. When `server.properties` is created, the seed is `gabbro-m0`. The launch deletes `logs/latest.log`, sets `server-ip=127.0.0.1`, waits for `Done (`, sends `stop`, and requires a non-empty `baseline/level.dat`. A failed launch keeps a copy at `logs/failed-*.log`.

| Task | Directory | Port | Start |
| --- | --- | --- | --- |
| `runOriginalServer` | `run/original-server` | `35565`, or `-Pgabbro.server.port=` | Cold when `baseline/level.dat` is absent, otherwise warm |
| `runBabricServer` | `run/babric-server` | `35571` | Cold. The directory is recreated from the zip |
| `runGabbroServer` | `run/gabbro-server` | `35572` | Cycle 1 cold. Cycle 2 warm on that world |
| `runGabbroObservabilityServer` | `run/gabbro-observability-server` | `35573` | Cold, with loop, phases, and periodic on |

`runBabricServer` and `runGabbroServer` delete their work directory at the start. The warm cycle is the second start inside the same `runGabbroServer` invocation. `runGabbroObservabilityServer` also deletes its work directory, waits for `Done (`, writes one packet-id byte on loopback so packet classes initialize, then stops.

Gabbro's generated `server.properties` sets `autosaveInterval=0`. The periodic save in `World.tick()` does not run when that interval times 20 is 0. The `stop` command still saves every world, and `stopServer()` saves again, so `level.dat_old` after a stop is that command's save, not the previous run's file. Cycle 2 checks that the log contains `Preparing level "baseline"` and that at least one `.mcr` file is byte-for-byte unchanged. An unchanged region hash only shows that some cycle 1 bytes were still on disk. It does not prove that the world loaded correctly or that every chunk persisted.

A `nogui` launch logs Log4j `CLASS_NOT_FOUND` for `Queue` and missing `ServerGuiConsole` / `IngameConsole` appenders. Those lines are ignored. `Unexpected exception while parsing console command` does not fail the run. `Unexpected exception`, `Caught throwable in shutdown sequence!`, `Failed to save level data to disk!`, `GABBRO_THREAD_MISMATCH`, and an unhandled exception while ticking a dimension, updating entities, or updating lighting do.

`GABBRO_INITIALIZED` means the server entrypoint ran. It does not mean the world is ready. Readiness is the game's `Done (` line. `GABBRO_SHUTDOWN_BEGIN` is the entry to `stopServer()`. `GABBRO_SHUTDOWN_COMPLETE` is a normal return from `stopServer()`. Tick stats are logged after that return, on the server thread. A thrown `stopServer()` does not log completion.

Bytecode of `MinecraftServer.run()` logs `Caught throwable in shutdown sequence!` when `stopServer()` throws, then executes `System.exit(0)`. The same exit runs after the `Unexpected exception` path. Exit code 0 is not evidence of a successful save. `stopServer()` logs `Stopping server`, then `saveServerWorld()` logs `Saving chunks`, then it closes worlds and returns. `Saving chunks` can appear before a failure in that close loop.

`doTick()V` and `stopServer()V` each have one `return` instruction. Each injection sets `require = 1`, `expect = 1`, and `allow = 1`. `main` starts the game on a new thread named `Server thread`. The Fabric entrypoint runs earlier, on the launcher thread. The first `doTick()` records the game thread. Later ticks and `stopServer()` must use that same thread. A mismatch logs `GABBRO_THREAD_MISMATCH` once and skips tick recording. It does not throw. The smoke check still rejects that line.

## Persistent multiplayer server (Linux)

For a private BTA 8.0.1 playtest, keep the server outside the checkout. The Gradle server tasks can delete their working directories. With JDK 21 and the [build inputs](../README.md#building) in place, run this **once** from the repository root. The setup stops if the target directory already exists.

```sh
(
  set -e
  ./gradlew build
  server="$HOME/servers/gabbro"
  mkdir -p "$HOME/servers"
  mkdir "$server"
  unzip -q upstream/babric/8.0.1/bta_fabric_server_8.0.1.zip \
    fabric-server-launch.jar 'libraries/*' -d "$server"
  cp upstream/jars/bta.v8.0.1.server.jar "$server/server.jar"
  mkdir "$server/mods"
  cp build/libs/gabbro-0.0.1-SNAPSHOT.jar "$server/mods/gabbro.jar"
)
```

In the server directory, set `server-ip=127.0.0.1`, `server-port=35575`, `online-mode=false` and `autosaveInterval=300` in `server.properties`. The interval is in seconds. Keep this offline server on loopback and use a tunnel for remote clients.

Start and restart from the same directory with the same world name. Do not repeat the setup.

```sh
cd "$HOME/servers/gabbro" && java -XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics \
  -Xms512M -Xmx1G -jar fabric-server-launch.jar nogui --offline --world baseline --port 35575
```

Check `logs/latest.log` for `GABBRO_INITIALIZED` and wait for `Done (` before joining. Loaded-chunk lookup is off by default. To enable it, add `-Dgabbro.optimization.loaded-chunk-lookup=true` before `-jar` and check for `applied=true`.

Before backing up or updating, enter `stop` in the server console. Check for `GABBRO_SHUTDOWN_COMPLETE` and wait for the process to exit. Back up the entire `baseline/` directory. To restore, stop the server, move the current world aside and restore the backup as `baseline/`. Restart and check the world and player inventories.

## Tick measurement

`TickStats` uses `System.nanoTime()` on the server thread. Recording does not allocate and does not log. Sorting happens only when a snapshot is taken at shutdown.

MSPT is the time from entry of `doTick()` to a normal return. It excludes the server loop's sleep and the work `run()` does outside `doTick()`. Effective TPS is the rate of entries into `doTick()`, so it includes that outer work and idle time. A tick of exactly 50 ms is inside budget. Percentiles use the last 4096 completed ticks, nearest-rank `ceil(fraction * n) - 1`. Count, mean, maximum, and the over-budget total cover the whole run.

On each loop, outside `doTick()`, `run()` calls `NetworkListenThread.handleNetworkListenThread()`, clamps wall-clock catch-up to 0..2000 ms, and then either runs one `doTick()` when enough players are fully asleep or, while more than 10 ms has accumulated, subtracts 10 ms, calls `PlayerServer.tickSendChunks()` for every player, and calls `doTick()` on every fifth step. The loop ends with `Thread.sleep(1)`. `doTick()` itself also handles network, dimension ticks, lighting, entities, the player list, entity trackers, and the command parser. MSPT is only that method.

An entry interval is stored only when another `doTick()` begins. The last completed tick is in the duration mean and maximum, and in no interval. A second `begin` before `end` drops the open duration and still records the interval. `end` without an open tick records nothing. A zero interval sum is non-finite and is logged as `tps=n/a`.

Optional loop, phase, and periodic records are documented in [server-loop observability](observability.md). Those flags are off by default. They do not change MSPT or `GABBRO_TICK_STATS`. Measured overhead is in [the observability findings](benchmarks/server-loop-observability-findings.md).

The M1 cold-start line was `count=101 meanMspt=65.838 max=5499.467 tps=20.012`. The durations sum to 6649.638 ms. Removing the maximum leaves 1150.171 ms across the other 100 ticks. One hundred entry intervals at 20.012 TPS sum to about 4997 ms, which is less than the 5499 ms maximum. That maximum cannot lie inside a recorded interval, so it is the final `doTick()`. That tick parses the stop command, and the loop then exits. It is a shutdown tick, not a startup tick. This explains that log. It is not a performance result.

Lifetime `GABBRO_TICK_STATS` still include startup and that final stop tick. Use `GABBRO_BENCH` for a measurement window. The window contract is [the methodology](benchmarks/methodology.md).

## Smoke run on 12 Dec 2026

`check` succeeded. `harnessTest smokeTest` succeeded in 2m 51s on Temurin 21. All three servers bound `127.0.0.1`, logged `Stopping server` before `Saving chunks`, left a non-empty `baseline/level.dat`, and exited 0.

- Original server, warm world, port 35565: `Done (4479706600ns)`.
- Babric, cold, empty `mods/`, port 35571: `Done (53901772500ns)`. The log does not mention Gabbro or HalpLibe.
- Gabbro cycle 1, cold: `GABBRO_INITIALIZED version=0.0.1-SNAPSHOT bta=8.0.1`, Mixin compatibility `JAVA_17`, `Done (49284346800ns)`, `GABBRO_SHUTDOWN_BEGIN`, `GABBRO_SHUTDOWN_COMPLETE`, `count=104 meanMspt=64.023 p50=6.403 p95=20.565 p99=24.084 max=5856.868 over50ms=1 tps=20.008 window=104`.
- Gabbro cycle 2, same world: `Preparing level "baseline"`, `Done (3919382100ns)`, `count=104 meanMspt=24.864 p50=0.850 p95=3.938 p99=62.860 max=2392.681 over50ms=2 tps=20.004 window=104`. At least one cycle 1 region file was unchanged. That hash check is a smoke heuristic, not a save-correctness proof.

The large maximums are single ticks. On these smoke runs the maximum is the final `doTick()`, which contains the stop command, and that tick is outside the entry intervals. They are not startup ticks and they are not a performance comparison.

JDK 17 has run `smokeTest` and one five-second profile probe. Those two runs are recorded in [the connected-player profiles](benchmarks/m2.1-findings.md). The connected-player workloads have not been run on JDK 17. The idle baseline has no connected player, and no performance patch is in this tree.

The 15 Java 21 class files in the pinned JAR are under `net.minecraft.datagen`, and no other class in the JAR references that package. That is not a Java 17 runtime test. Decompiled sources under `upstream/decompiled/8.0.1` are a reference. The Vineflower tree has 1,210 `net.minecraft` Java files. The JAR has 1,447 `net.minecraft` class files. Where they disagree, the JAR is authoritative.

## Differential checks

`differentialCheck` is separate from `smokeTest` and from the benchmark tasks. It repeats loaded-chunk cases on disposable fixture copies and writes `run/differential/<report-id>/`. The command, the case list, and the status rules are in [differential testing](differential.md). It does not record MSPT and it does not start a client. After each server process exits, it reuses the smoke shutdown checks. Exit code 0 and `Saving chunks` are not enough. Gabbro runs also need `GABBRO_SHUTDOWN_COMPLETE` after a normal `stopServer()` return. Original BTA runs use the upstream shutdown checks and are not asked for Gabbro markers.
