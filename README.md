# Gabbro

Server-side development foundation for Better than Adventure! 8.0.1. Gabbro is an unofficial project. It is not affiliated with the BTA team or Mojang.

This tree is milestone M2.2. M0, M1, M1.1, M2.0, and M2.1 remain in place: upstream checks, a server-only Babric mod, tick instrumentation, stricter startup checks, an idle benchmark harness, and connected-player profiling. M2.2 adds one opt-in loaded-chunk lookup. It is disabled unless the startup property is set. One connected-player profile pair is in `docs/benchmarks/m2.2-findings.md`. That pair does not establish a speedup. There is no plugin API.

The Maven group `org.gabbromc` and the version `0.0.1-SNAPSHOT` are local build coordinates. Nothing is published from this repository. License, name, and the namespace are unresolved, so this tree has no license file and is not a release.

The loader decision is recorded in [docs/adr/0001-loader-integration.md](docs/adr/0001-loader-integration.md).

## Requirements

- The supplied server JAR at `upstream/jars/bta.v8.0.1.server.jar`. The build does not download it. `upstream.lock` records size `32396643` and SHA-256 `8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106`.
- The Babric server zip at `upstream/babric/8.0.1/bta_fabric_server_8.0.1.zip`. The build does not download it. `babric.lock` records size `37176665` and SHA-256 `91b2d1a06d4f35fa8ae5bfeedbcd12147dd28e4879abb15c684bd3e4be7224d1`. Provenance: [bta-fabric-instance-repo v8.0.1](https://github.com/Turnip-Labs/bta-fabric-instance-repo/releases/tag/v8.0.1).
- A JDK that can run Gradle 9.9.4. The wrapper runs on the installed Temurin 25.
- Temurin 21 for the server tasks. Gradle selects it with the Java 21 toolchain. Override it with `-Pgabbro.server.java=` or `GABBRO_SERVER_JAVA`. The override must be Java 17 or newer. JDK 17 is installed. A Java 17 `smokeTest` and a five-second profile probe have been run. The connected-player profile has not been repeated on Java 17. Gabbro class files are Java 17 bytecode (`javac --release 17`).

`upstream/`, `run/`, and build outputs are gitignored. Worlds under `run/` are disposable.

On a POSIX checkout, `gradlew` is tracked as executable. `.gitattributes` marks it as LF text. The CI workflow also runs `chmod +x gradlew`.

## Version string and JAR hash

These are different checks.

| Check | What it accepts |
| --- | --- |
| `fabric.mod.json` depends on `minecraft` `8.0.1` | The loader's builtin mod id is `minecraft`, and its version is the normalized game version. A hand-installed Gabbro JAR fails to load when that version is not `8.0.1`. |
| `Global.VERSION` at initialization | The game's own version string must be `8.0.1`. This still does not hash the JAR. |
| `verifyUpstream` and `verifyBabric` | Size and SHA-256 of the pinned JAR, the Babric zip, and the launch, loader, mixin, and `server.jar` entries inside that zip. `compileJava` depends on `verifyUpstream`. |

A repackaged JAR that still reports `8.0.1` passes the mod metadata and fails the Gradle hash checks. Server launches extract `fabric-server-launch.jar` and `libraries/` from the hashed zip into a clean directory. They copy the pinned JAR to `server.jar`. They do not use a previously extracted tree, and they do not extract `mods/halplibe`.

`verifyGabbroJar` rejects unexpected entry names, `net/minecraft` paths, nested `.jar` names, and entries whose bytes are a zip archive.

## Lifecycle

`GABBRO_INITIALIZED` means the server entrypoint ran. It does not mean the world is ready. Readiness is the game's `Done (` line.

`GABBRO_SHUTDOWN_BEGIN` is the entry to `stopServer()`. `GABBRO_SHUTDOWN_COMPLETE` is a normal return from `stopServer()`. Tick stats are logged after that return. A thrown `stopServer()` does not log completion.

Bytecode of `MinecraftServer.run()` logs `Caught throwable in shutdown sequence!` when `stopServer()` throws, then executes `System.exit(0)`. The same exit runs after the `Unexpected exception` path. Exit code 0 is not evidence of a successful save. `stopServer()` logs `Stopping server`, then `saveServerWorld()` logs `Saving chunks`, then it closes worlds and returns. `Saving chunks` can appear before a failure in that close loop.

`doTick()V` and `stopServer()V` each have one `return` instruction. Each injection sets `require = 1`, `expect = 1`, and `allow = 1`. The mixin config is `required: true` with `defaultRequire` 1. `main` starts the game on a new thread named `Server thread`. The Fabric entrypoint runs earlier, on the launcher thread. The first `doTick()` records the game thread. Later ticks and `stopServer()` must use that same thread. A mismatch logs `GABBRO_THREAD_MISMATCH` once and skips tick recording. It does not throw. The smoke check still rejects that line.

## Tick measurement

`TickStats` uses `System.nanoTime()` on the server thread. Recording does not allocate and does not log. Sorting happens only when a snapshot is taken at shutdown.

MSPT is the time from entry of `doTick()` to a normal return. It excludes the server loop's sleep and the work `run()` does outside `doTick()`. Effective TPS is the rate of entries into `doTick()`, so it includes that outer work and idle time. A tick of exactly 50 ms is inside budget. Percentiles use the last 4096 completed ticks, nearest-rank `ceil(fraction * n) - 1`. Count, mean, maximum, and the over-budget total cover the whole run.

`run()` does the following outside `doTick()` on each loop:

- `NetworkListenThread.handleNetworkListenThread()`
- wall-clock catch-up clamped to 0..2000 ms
- if the overworld reports enough players fully asleep, one `doTick()` and the accumulator is cleared
- otherwise, while more than 10 ms has accumulated: subtract 10 ms, call `PlayerServer.tickSendChunks()` for every player, and call `doTick()` on every fifth step
- `Thread.sleep(1)`

`doTick()` itself also handles network, dimension ticks, lighting, entities, the player list, entity trackers, and the command parser. MSPT is only that method. It is not the whole server iteration.

An entry interval is stored only when another `doTick()` begins. The last completed tick is in the duration mean and maximum, and in no interval. A second `begin` before `end` drops the open duration and still records the interval. `end` without an open tick records nothing. A zero interval sum is non-finite and is logged as `tps=n/a`. The formulas were not changed to force the smoke numbers toward 20 TPS or a small MSPT.

The M1 cold-start line was `count=101 meanMspt=65.838 max=5499.467 tps=20.012`. The durations sum to 6649.638 ms. Removing the maximum leaves 1150.171 ms across the other 100 ticks. One hundred entry intervals at 20.012 TPS sum to about 4997 ms, which is less than the 5499 ms maximum. That maximum cannot lie inside a recorded interval, so it is the final `doTick()`. That tick parses the stop command, and the loop then exits. It is a shutdown tick, not a startup tick. This explains that log. It is not a performance result.

`benchmark` is separate from `smokeTest`. It records an idle window that starts after warmup and closes before `stop`. Lifetime `GABBRO_TICK_STATS` still include startup and that final stop tick. Omitting `gabbro.bench.configs` runs original, Babric, and Gabbro. A short Gabbro-only diagnostic, a JFR profile, and the full baseline are written up in `docs/benchmarks/methodology.md`. `profileSession` leaves one loopback server up. Its console command `profile <workload> <warmupSeconds> <measureSeconds>` records the window and a JFR file, then leaves the server running. Do not run two benchmarks at once.

## Check and test

```bat
.\gradlew.bat harnessTest
.\gradlew.bat check
.\gradlew.bat smokeTest
```

`harnessTest` does not need the BTA JAR. It covers empty snapshots, ring eviction, wraparound, lifetime aggregates versus percentiles, incomplete ticks, zero durations and intervals, exit code 0 with a failed shutdown, stale-shaped logs, the wrong port, known Log4j noise, zip traversal, and unexpected mod-jar entries.

`check` also verifies the upstream JAR, the Babric zip and its entries, the Gabbro JAR, and the main test task.

`smokeTest` uses Temurin 21, `-Xms512M -Xmx1G`, `--offline`, world name `baseline`, and seed `gabbro-m0` when `server.properties` is created. Each run deletes `logs/latest.log` before launch, forces `server-ip=127.0.0.1`, waits for `Done (`, sends `stop`, and requires the shutdown order above plus a non-empty `baseline/level.dat`. A failed launch keeps a copy under `logs/failed-*.log`.

| Task | Directory | Port | Start |
| --- | --- | --- | --- |
| `runOriginalServer` | `run/original-server` | `35565`, or `-Pgabbro.server.port=` | Cold when `baseline/level.dat` is absent, otherwise warm |
| `runBabricServer` | `run/babric-server` | `35571` | Cold. The directory is recreated from the zip |
| `runGabbroServer` | `run/gabbro-server` | `35572` | Cycle 1 cold. Cycle 2 warm on that world |

Gabbro's generated `server.properties` sets `autosaveInterval=0`. Bytecode of `World.tick()` skips the periodic save when that interval times 20 is 0. The `stop` command still saves every world and then `stopServer()` saves again, so `level.dat_old` after a stop is that command's save, not the previous run's file. Cycle 2 checks that the log contains `Preparing level "baseline"` and that at least one `.mcr` file is byte-for-byte unchanged. An unchanged region hash only shows that some cycle 1 bytes were still on disk. It does not prove that the world loaded correctly or that every chunk persisted.

The Babric distribution's Log4j config refers to GUI appenders. A `nogui` launch logs `CLASS_NOT_FOUND` for `Queue` and missing `ServerGuiConsole` / `IngameConsole` appenders. Those lines are ignored. `Unexpected exception`, `Caught throwable in shutdown sequence!`, dimension tick failures, and `Failed to save level data to disk!` fail the run. `Unexpected exception while parsing console command` does not.

## Run the original server

```bat
.\gradlew.bat runOriginalServer
```

```bat
.\gradlew.bat runOriginalServer -Pgabbro.server.java="C:\path\to\java.exe" -Pgabbro.server.port=35565
```

An interactive session uses the same JAR. `java` on PATH may be Temurin 25. Use an empty working directory:

```bat
"C:\Program Files\Eclipse Adoptium\jdk-21.0.4.7-hotspot\bin\java.exe" -Xms512M -Xmx1G -jar D:\Projects\java\Gabbro\upstream\jars\bta.v8.0.1.server.jar --nogui --offline --world baseline --port 35565
```

`--offline` leaves authentication disabled for a local process. Put `server-ip=127.0.0.1` in `server.properties` before opening the port.

## Run Gabbro

`.\gradlew.bat runGabbroServer` builds `build/libs/gabbro-0.0.1-SNAPSHOT.jar`, extracts the loader from the verified zip, copies the pinned JAR to `server.jar`, and places only `mods/gabbro.jar` in `run/gabbro-server`.

The same layout by hand, from a directory that contains `fabric-server-launch.jar`, `libraries/`, the pinned file as `server.jar`, and only the Gabbro JAR under `mods/`:

```bat
"C:\Program Files\Eclipse Adoptium\jdk-21.0.4.7-hotspot\bin\java.exe" -XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics -Xms512M -Xmx1G -jar fabric-server-launch.jar nogui --offline --world baseline --port 35572
```

## Manual client check

One unmodified BTA 8.0.1 client has joined a loopback Gabbro server. Connection, movement, chunk traffic, chat, disconnect, and a clean `stop` are recorded in `docs/benchmarks/m2.1-findings.md`. A white wood plank placed at (-7, 128, 51) was still there after a restart of that disposable world, as were operator status and the compass. The connection steps are:

1. Start Gabbro with `--offline`, `server-ip=127.0.0.1`, and a chosen port. Do not put Gabbro on a client.
2. Launch an unmodified BTA 8.0.1 client. Do not use a Fabric/Babric client instance for this check.
3. Connect to `127.0.0.1` and that port.
4. Confirm the player joins, a chat line arrives, the player disconnects, and the server log then shows a normal shutdown if you stop it.
5. The mod metadata says `"environment": "server"`. That only means the loader will not require the mod on a client. It is not a connection test.

## What was verified on 12 Dec 2026

`.\gradlew.bat check` succeeded. `.\gradlew.bat harnessTest smokeTest` succeeded in 2m 51s on Temurin 21. All three servers bound `127.0.0.1`, logged `Stopping server` before `Saving chunks`, left a non-empty `baseline/level.dat`, and exited 0.

- Original server, warm world, port 35565: `Done (4479706600ns)`.
- Babric, cold, empty `mods/`, port 35571: `Done (53901772500ns)`. The log does not mention Gabbro or HalpLibe.
- Gabbro cycle 1, cold: `GABBRO_INITIALIZED version=0.0.1-SNAPSHOT bta=8.0.1`, Mixin compatibility `JAVA_17`, `Done (49284346800ns)`, `GABBRO_SHUTDOWN_BEGIN`, `GABBRO_SHUTDOWN_COMPLETE`, `count=104 meanMspt=64.023 p50=6.403 p95=20.565 p99=24.084 max=5856.868 over50ms=1 tps=20.008 window=104`.
- Gabbro cycle 2, same world: `Preparing level "baseline"`, `Done (3919382100ns)`, `count=104 meanMspt=24.864 p50=0.850 p95=3.938 p99=62.860 max=2392.681 over50ms=2 tps=20.004 window=104`. At least one cycle 1 region file was unchanged. That hash check is a smoke heuristic, not a save-correctness proof.

The large maximums are single ticks. On these smoke runs the maximum is the final `doTick()`, which contains the stop command, and that tick is outside the entry intervals. They are not startup ticks and they are not a performance comparison.

JDK 17 is installed. `smokeTest` on Temurin 17.0.21.1 completed as a lifecycle run, and a five-second `profile diagnostic 1 5` completed on that same runtime. The connected-player profile ran on Temurin 21 and has not been repeated on Java 17. Client connection and the placed-block restart are recorded in `docs/benchmarks/m2.1-findings.md`.

The idle baseline is in `docs/benchmarks/m2.0-findings.md`. On Temurin 21.0.4, a warm world, 60 seconds of warmup, and 120 seconds of measurement, three Gabbro windows had a mean `doTick()` of 0.305–0.350 ms. That spread is preliminary evidence from those three runs. It is not a regression threshold and it is not a comparison with the original server. Those runs did not set `gabbro.optimization.loaded-chunk-lookup`, so the lookup patch was not applied. The measurement contract, including wall-clock closure and session retention, is `docs/benchmarks/methodology.md`.

## Current limits

- An unmodified BTA client has connected, disconnected, and a placed white wood plank persisted across a restart. See `docs/benchmarks/m2.1-findings.md`.
- JDK 17 has run `smokeTest` and one five-second profile probe. The connected-player workloads have not been run on JDK 17.
- The 15 Java 21 class files in the pinned JAR are under `net.minecraft.datagen`, and no other class in the JAR references that package. That is not a Java 17 runtime test.
- Decompiled sources under `upstream/decompiled/8.0.1` are a reference. The Vineflower tree has 1,210 `net.minecraft` Java files. The JAR has 1,447 `net.minecraft` class files. Where they disagree, the JAR is authoritative.
- License, name, and the `org.gabbromc` namespace are unresolved.
- The idle baseline has no connected player. Connected-player samples are in `docs/benchmarks/m2.1-findings.md` and are not part of that baseline.
- The loaded-chunk lookup is off by default. Its design is `docs/adr/0002-loaded-chunk-lookup.md`. The first flag-off and flag-on profile pair is `docs/benchmarks/m2.2-findings.md`. The commands for a further pair are in `docs/benchmarks/methodology.md`.
- Empty-world smoke tick lines still include startup and the stop tick. Use `GABBRO_BENCH` for a measurement window.
