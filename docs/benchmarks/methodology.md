# Idle baseline methodology

This is the measurement contract for milestone M2.0. It does not describe a performance patch. Numbers collected with this harness are process measurements of an idle dedicated server. They are not microbenchmarks, and they do not rank an `O(n)` operation as a bottleneck.

## Configurations

| Id | Process | What it includes |
| --- | --- | --- |
| A | Original BTA 8.0.1 dedicated server | The pinned JAR only |
| B | Babric 0.18.4-bta.11 | The verified zip's launch JAR and libraries, the pinned JAR copied to `server.jar`, and an empty `mods/` directory |
| C | Babric plus Gabbro | The same as B, with the Gabbro JAR and no performance patch |

A, B, and C share the JVM, heap, collector, seed, view distance, difficulty, and server properties below. MSPT exists only in C, because only C records `doTick()`. Do not compare C's MSPT with A or B. The metrics that are common to all three are wall-clock time to `Done (`, wall-clock shutdown time, and GC pauses taken from the JDK unified log.

Future optimization comparisons stay inside C: the same instrumentation with the patch disabled, then the same instrumentation with it enabled.

## What the window includes

Gabbro keeps the lifetime `GABBRO_TICK_STATS` line. That line still includes startup ticks and the final `doTick()` that parses `stop`.

The benchmark window is a second recorder. It starts on the first `doTick()` entry at or after `gabbro.bench.warmupSeconds` from the first tick, and it closes on the next `doTick()` entry at or after `gabbro.bench.measureSeconds` from the open. That closing tick is not recorded. A tick that starts inside the window is kept even if it runs past the deadline, including a GC pause that lands inside it.

`GABBRO_BENCH_OPEN` is written on the tick that opens the window, before that tick returns. It does not change which ticks are sampled. The harness accepts that line only when it comes from the Gabbro logger in the form `[HH:mm:ss] [Gabbro/INFO]: GABBRO_BENCH_OPEN ...`. Chat and other loggers can contain the same words and do not open or close a window. A line from an older session that has no open marker is still read from `GABBRO_BENCH` alone when that line has the same logger prefix.

The window therefore excludes:

- JVM and server startup, including world creation or world load before the tick loop
- the configured warmup
- shutdown, the stop command, and `stopServer()`

`GABBRO_BENCH` is written when the window closes, before `GABBRO_SHUTDOWN_BEGIN`. The harness rejects a run where that order is reversed.

Fields on that line:

| Field | Meaning |
| --- | --- |
| `elapsedMs` | Active sample span: window open to the last recorded tick return. This is not time through closure |
| `lastReturnMs` | Same span as `elapsedMs`, named as the final recorded return. `n/a` when no tick was recorded |
| `count` | Completed ticks inside the window. The closing tick is not included |
| `meanMspt`, `p50`, `p95`, `p99`, `max`, `over50ms` | Active `doTick()` time. Slow ticks stay in the sample. `over50ms` counts durations strictly above 50 ms |
| `tps` | Entries into recorded `doTick()` calls per second, using the lifetime interval rule. The gap from the last recorded entry to the closing entry is not an interval |
| `meanIntervalMs` | Mean time between those recorded entries |
| `intervalMinusMeanMs` | `meanIntervalMs` minus `meanMspt`. This estimates work and sleep outside `doTick()` among recorded entries. The last tick is in the mean and in no interval, so the estimate is not an exact outside-`doTick()` integral |
| `wallMs` | Actual wall-clock duration from window open to the closing `doTick()` entry |
| `nominalMs` | Configured measure duration, the nominal deadline offset from window open |
| `overshootMs` | `wallMs` past `nominalMs`. Millisecond truncation can differ from `wallMs - nominalMs` by 1 |
| `effectiveTps` | `count` divided by the `wallMs` span. Sleep, outer-loop work, and a stall before the closing entry lower this rate. A zero-length wall is `n/a`, not zero |

The four closure timestamps are stored as monotonic-clock offsets from window open: open is the origin, `nominalMs` is the deadline, `lastReturnMs` is the final recorded return, and `wallMs` is the closure. Absolute `nanoTime` values are not written, because they are not comparable across processes.

Optional observability records are defined in [server-loop observability](../observability.md). They do not change the fields on this line.

`elapsedMs`, `tps`, and the MSPT fields keep the meanings used by the 12 Dec 2026 baseline. `wallMs`, `overshootMs`, `lastReturnMs`, and `effectiveTps` were added later. A historical line that lacks them must not be reinterpreted as if the new fields had been present.

Startup duration is the harness wall clock from process start to `Done (`, plus the game's own `Done (<nanos>ns)` timer. Shutdown duration is the wall clock from sending `stop` until the process exits. That shutdown interval includes the stop command's world save and the later `stopServer()` save. It is not a pure compression benchmark.

`autosaveInterval=0`, so the periodic save inside `World.tick()` does not run. Idle-window samples do not include a periodic region write. The save cost measured here is the shutdown save only.

## Cross-configuration GC window

Each process logs JDK unified GC to `gc.log` in its working directory. A completed pause looks like `[2026-12-12T17:00:25.536+0400][1.275s][info][gc          ] GC(0) Pause Young (Normal) (G1 Evacuation Pause) 53M->7M(1024M) 4.806ms`. The parser reads the `[<seconds>s]` uptime, not the date field, and only a `[gc]` line of the form `GC(<id>) Pause ... <duration>ms`. `[gc,start]` lines and `[gc,phases]` sub-phases are not added to that pause. A pause line without the uptime field is ignored. Pauses whose uptime falls between ready-plus-warmup and ready-plus-warmup-plus-measure are summed.

A missing or unreadable `gc.log` is recorded as `unavailable`. A readable log with no completed pause in the cut is zero pauses. Those are different results.

Ready time is the harness wall clock, while the log timestamp is JVM uptime, so this cut is approximate by the time between process start and JVM log start. This correction does not make that cut exact. These pauses are comparable across A, B, and C only as that approximation. They are not the same sample as C's MSPT window: MSPT starts at the first post-warmup tick, and the GC cut starts at the wall-clock warmup boundary.

## Pinned inputs

- JDK: the Java 21 toolchain used for the server, unless `-Pgabbro.server.java` or `GABBRO_SERVER_JAVA` selects another Java 17+ binary
- Heap and collector: `-Xms1G -Xmx1G -XX:+UseG1GC -XX:+AlwaysPreTouch`
- The same diagnostic flags used by the smoke launch: `-XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics`
- Seed `gabbro-m2`, `view-distance=10`, `difficulty=2`, `max-players=20`, `spawn-monsters=true`, `server-ip=127.0.0.1`, `online-mode=false`, world name `baseline`
- No players. This does not exercise packet queues or player chunk streaming

`AlwaysPreTouch` and a fixed 1G heap make runs more alike. They also make startup slower than the 512M smoke launch. Smoke timings are not benchmark timings.

## Scenarios and runs

`benchmark` is not part of `check` or `smokeTest`.

```bat
.\gradlew.bat benchmark "-Pgabbro.bench.warmup=60" "-Pgabbro.bench.measure=120" "-Pgabbro.bench.runs=3" "-Pgabbro.bench.scenario=warm"
```

PowerShell splits an unquoted `-Pgabbro.bench.warmup=60` at the dot, so quote each `-P` argument.

| Property | Default | Accepted explicit values |
| --- | --- | --- |
| `gabbro.bench.warmup` | 60 | Integer seconds, 0 through 86400. A missing property uses the default. `abc`, a blank value, a negative value, or a value that overflows is rejected |
| `gabbro.bench.measure` | 120 | Integer seconds, 1 through 86400, with the same rejection rule |
| `gabbro.bench.runs` | 3 | Integer 1 through 100 |
| `gabbro.bench.scenario` | `warm` | `warm`, `cold`, or `both` |
| `gabbro.bench.configs` | `original,babric,gabbro` | Comma-separated `original`, `babric`, and `gabbro`, in the requested order, without duplicates. Omitting the property runs that full matrix |
| `gabbro.bench.jfr` | unset, meaning false | `true` or `false`. `true` adds a profile recording. Those runs are not baseline numbers |
| `gabbro.bench.windows` | unset | One or more `warmup:measure` pairs, comma-separated, at most 20. This is an interactive Gabbro session, not a formal comparison. It requires `gabbro.bench.configs=gabbro`, `gabbro.bench.runs=1`, and `gabbro.bench.scenario=warm` or `cold`. Do not also set `gabbro.bench.warmup` or `gabbro.bench.measure` |

An explicit JVM property `gabbro.bench.warmupSeconds` or `gabbro.bench.measureSeconds` uses the same integer rule. An absent JVM property means zero, which leaves the in-process window disabled. A malformed explicit value aborts server startup instead of disabling the window.

Each `benchmark` invocation creates a new directory under `run/benchmarks/sessions/<timestamp>-<id>/`. That directory holds `manifest.properties`, `git-status.txt`, and one summary file: `summary.tsv`, `summary-jfr.tsv`, `summary-interactive.tsv`, or `summary-interactive-jfr.tsv`. It also holds one subdirectory per configuration, scenario, and run. The run directory holds the game log, stdout, stderr, `gc.log`, `result.properties`, and `recording.jfr` when JFR is enabled. An interactive session writes `result-1.properties`, `result-2.properties`, and so on, because those windows share one JVM. The manifest records the Git revision or `unavailable`, whether the work tree was dirty, the upstream JAR and Babric zip SHA-256 values, the JVM version and arguments, the selected configurations, the workload parameters, and the prepared-world identity when a warm run used one. Formal manifests store `warmupSeconds` and `measureSeconds` as the schedule. Interactive manifests store `per-window` in those two fields and the schedule in `windows`. A failed or interrupted invocation leaves the directory in place with `status=failed` or `status=incomplete`. A later invocation does not delete or rewrite it.

The summary header names `setupMs`, `startupMs`, `warmupMs`, `measurementMs`, `shutdownMs`, and `processingMs`. `readyMs` is the same span as `startupMs`. Sessions written before those columns existed do not have them. Do not fill the new columns in from an older file. `runtimeSetupMs` and `worldCopyMs` are the two parts of setup that are written on `result.properties`: extracting the Babric runtime, and copying the warm world. Their sum is not required to equal `setupMs`, because directory creation and the property file sit in the remainder.

Cold lets the server create `baseline` in that run directory. Warm copies a published fixture. The fixture is reusable only after the original server's preparation passes `RunChecks.requireRun`, `level.dat` is non-empty, and `fixture.properties` matches the current upstream SHA-256, seed, view distance, difficulty, and `spawn-monsters`. A stale or incomplete fixture is left on disk and is not copied. Preparation then writes a new fixture directory. The copy is hashed against the fixture before the benchmark JVM starts. Older trees such as `run/benchmarks/prepared-world/` and `run/benchmarks/results/` are not migrated or deleted.

Raw logs, GC logs, recordings, fixtures, and session files stay under `run/`, which is gitignored. `result.properties` repeats `over50ms` and the wall-clock fields. MSPT fields on configurations A and B are `n/a`. They are not stored as zero.

A and B have no `GABBRO_BENCH` line. After `Done (` they stay up for warmup plus measure seconds and then stop. Their comparable outputs are ready time, shutdown time, and the GC cut.

## Developer workflows

Quote every `-P` argument in PowerShell. These three workflows use the same JVM flags, the same world inputs, and the same validation. They differ in which configurations run and how long the window is. A diagnostic or a profile is not a baseline, and it does not replace the three-run warm table in `docs/benchmarks/m2.0-findings.md`.

Quick diagnostic. One Gabbro JVM, one short window, warm world:

```bat
.\gradlew.bat benchmark "-Pgabbro.bench.configs=gabbro" "-Pgabbro.bench.warmup=5" "-Pgabbro.bench.measure=15" "-Pgabbro.bench.runs=1" "-Pgabbro.bench.scenario=warm"
```

Profiling. Same shape, with the profile recording. The recording still starts at process launch, so it includes startup. Those rows go to `summary-jfr.tsv` and are not baseline numbers.

```bat
.\gradlew.bat benchmark "-Pgabbro.bench.configs=gabbro" "-Pgabbro.bench.warmup=10" "-Pgabbro.bench.measure=20" "-Pgabbro.bench.runs=1" "-Pgabbro.bench.scenario=warm" "-Pgabbro.bench.jfr=true"
```

Full baseline. Omit `gabbro.bench.configs`. The task then runs original, Babric, and Gabbro, for the default 60 seconds of warmup, 120 seconds of measurement, and 3 runs. Run that only when the measurement method or the server configuration changed in a way that would make the previous baseline incomparable. A tooling change that leaves the sampled ticks, the JVM flags, and the workload alone does not require a new full baseline.

```bat
.\gradlew.bat benchmark "-Pgabbro.bench.warmup=60" "-Pgabbro.bench.measure=120" "-Pgabbro.bench.runs=3" "-Pgabbro.bench.scenario=warm"
```

Do not start a second `benchmark` while one is running. The task tries `run/benchmarks/benchmark.lock` and stops immediately when another invocation holds it. It does not wait. A normal interrupt destroys the managed server and waits for that process to exit before the lock is released. If the driver JVM is killed without running its shutdown hook, the operating system releases the lock even if the server is still running. The hook is best-effort and does not run after an uncatchable termination. `smokeTest` does not take that lock. Do not run it beside a benchmark whose numbers you intend to keep: it competes for the same machine.

## Phase timings

Each row records harness wall-clock durations, separately from the in-process `wallMs`:

| Field | From | To |
| --- | --- | --- |
| `setupMs` | Start of this run's directory, runtime extract, and world copy | `ProcessBuilder.start` |
| `startupMs`, `readyMs` | Process start | The harness observes `Done (` |
| `warmupMs` | `Done (` for a formal run, or the moment the interactive command is written | `GABBRO_BENCH_OPEN`, or the configured warmup hold for A and B. Zero on a formal run when the window had already opened before ready was observed |
| `measurementMs` | End of that warmup observation | `GABBRO_BENCH`, or the configured measure hold for A and B |
| `shutdownMs` | `stop` is written | The process exits |
| `processingMs` | Process exit | The result text is validated, immediately before it is written |

The harness polls the log every 400 ms, so `warmupMs` and `measurementMs` can be short by about one poll. `wallMs` is still the in-process duration from window open to the closing tick. Formal GC cuts still use ready time plus the configured warmup and measure. They do not use these observed phases. Interactive GC cuts use the harness offsets from process start to the observed open and close of that window, so an earlier window and the gap before the next one are not included. Those offsets are still harness time, not JVM uptime. The same approximation between process start and the GC log clock remains. Identical metric definitions do not mean the instrumentation overhead is unchanged: the tick path no longer allocates a list on every tick, and that difference is not itself a measured speedup.

`runtimeSetupMs` and `worldCopyMs` exist so a later change can see whether extracting the Babric zip, or copying the fixture, dominates setup.

On 12 Dec 2026 a warm Gabbro diagnostic, 5 seconds of warmup and 15 seconds of measurement, reused an existing fixture (`fixtureSetupMs=14`). That run recorded `setupMs=333`, of which `runtimeSetupMs=119` and `worldCopyMs=209`. Startup was 10198 ms, the harness measurement wait was 15046 ms, shutdown was 2402 ms, and result processing was 14 ms. Setup is a fraction of a second next to startup and next to a 15 second window. A cache of the extracted runtime is not justified by that measurement. The world copy stays per run, because each JVM needs its own copy of the fixture. A later machine can revisit a cache if its `setupMs` becomes large beside the window.

## Interactive windows

Formal comparisons stay one JVM per run, with one automatic window armed by `-Dgabbro.bench.warmupSeconds` and `-Dgabbro.bench.measureSeconds`. The `benchmark` task still does that unless `gabbro.bench.windows` is set.

An interactive session starts Gabbro without those two properties. The console command `gabbro-bench window <warmupSeconds> <measureSeconds>` arms the next window. Warmup starts on the next `doTick()` after the command is accepted, not at server startup. A second command is rejected with `GABBRO_BENCH_REJECTED reason=window-active` until the open window closes. `gabbro-bench status` prints the current state. The same commands are rejected with `reason=automatic-window` while a formal window is armed. `stop` is unchanged and is not claimed by Gabbro.

The task can send those commands itself:

```bat
.\gradlew.bat benchmark "-Pgabbro.bench.configs=gabbro" "-Pgabbro.bench.runs=1" "-Pgabbro.bench.scenario=warm" "-Pgabbro.bench.windows=5:15,0:15"
```

That is one JVM and two windows. The summary is `summary-interactive.tsv`. It is not a formal comparison. A and B cannot arm windows, because they do not load Gabbro.

From a manual server console, with the benchmark JVM flags and without the automatic window properties, the same commands are:

```text
gabbro-bench window 5 15
gabbro-bench window 0 15
gabbro-bench status
stop
```

## Where the task lives

`benchmark` is still the Gradle task. It checks the upstream JAR, the Babric zip, and the Gabbro JAR, then runs `org.gabbromc.gabbro.harness.bench.BenchmarkDriver`. Process startup, the session directory, the fixture, the lock, and result validation live in that driver. Smoke launches and the verification tasks stay in `build.gradle.kts`. That split is the accepted scope. It does not leave the benchmark-orchestration criteria unfinished.

## JFR

Profile recordings use the JDK 21 flag:

```text
-XX:StartFlightRecording=filename=recording.jfr,settings=profile,dumponexit=true,disk=true
```

`settings=profile` enables allocation and CPU sampling. That has overhead, so a JFR run is stored separately (`summary-jfr.tsv`) and is not mixed into the baseline table. Recordings stay local. Inspection uses `jfr summary` and `jfr print` from the same JDK. async-profiler is not used. The connected-player session below does not use this launch flag. It starts a recording from the console after warmup.

## Manual connected-player session

`gabbro.bench.windows` sends a fixed schedule and then stops the server. It is not the session used while a person is connected. `profileSession` starts one Gabbro JVM with the benchmark heap, GC log, and loopback world. It does not pass `gabbro.bench.measureSeconds`, and it does not pass `-XX:StartFlightRecording`. Java 21 remains the runtime for a connected-player session. The short unattended probe below may point `gabbro.server.java` at Java 17. That does not change the Java 21 compilation toolchain or the primary benchmark runtime.

Start it from the repository in its own terminal, and leave that terminal open:

```bat
.\gradlew.bat profileSession --console=plain
```

The task prints `GABBRO_PROFILE pid=<pid> address=127.0.0.1 directory=<session>`. The dedicated-server port is 35583. Connect an unmodified BTA 8.0.1 client to `127.0.0.1:35583`. The world is a disposable copy of the warm benchmark fixture. Walking away from that spawn is what generates new chunks.

In that same server console, one command arms the window, starts a JDK `profile` recording when warmup ends, and writes the evidence when the window closes. A second terminal, `jcmd`, and the server PID are not required. The recording is created with `jdk.jfr.Recording` inside the server process. Ordinary launches and formal benchmarks do not create one.

```text
profile connected-idle 10 120
profile existing-chunks 10 120
profile new-chunks 10 120
profile status
```

`10` is warmup seconds and `120` is measurement seconds. Warmup starts on the next tick after the recording has been prepared. The JFR recording starts at the end of warmup, on a background thread, and stops after the measurement window closes. Startup, the warmup ticks, and shutdown are outside that recording. The log reports `startDiscrepancyMs` and `stopDiscrepancyMs`, which are the differences between the tick window and the recording. Progress lines are about five seconds apart. The server stays up after `GABBRO_PROFILE_COMPLETED`.

A workload name is a lowercase letter, then lowercase letters, digits, or hyphens. Names that would be a path, a Windows device name, or `status` are rejected. Repeating a name writes `profiles/<workload>/1`, then `profiles/<workload>/2`, and so on, under the printed session directory. Each directory holds `recording.jfr`, `metrics.properties`, `gc.properties`, and `workload.properties`. `status=completed` is written only after the window closed, the recording file is non-empty, and `metrics.properties` and `gc.properties` have been written. The workload file is the last of those files to be published. A `stop` during an open window writes `status=incomplete`. A failure while writing the evidence does not leave `status=completed` behind. The session `manifest.properties` and `logs/latest.log` stay beside that tree.

`gc.properties` uses `RuntimeMXBean` uptime at the tick-window boundaries. That is the GC log clock. It is not the JFR interval. The discrepancy fields are the difference.

`profile` and `gabbro-bench` lines are taken from the dedicated-server console queue before the game command parser runs. Connected players do not submit that queue. A second profile, or a `gabbro-bench window`, is rejected while one profile is active. Formal runs still reject console windows because their automatic window is already armed.

Suggested order, all on the same server and the same disposable world:

1. Connect the unmodified client. Confirm the client reaches the world. No Gabbro mod belongs on the client.
2. Stand still and run `profile connected-idle 10 120`. Wait for `GABBRO_PROFILE_COMPLETED`.
3. Walk through chunks that are already generated and run `profile existing-chunks 10 120`.
4. Walk into terrain that has not been generated and run `profile new-chunks 10 120`.
5. Place one block that is not already the terrain at that spot. Write down the block and the x, y, and z the client shows before doing anything else. A chat line containing those three numbers is a convenient copy; write them down as well, because the next launch replaces `logs/latest.log`.
6. Disconnect, then type `stop`. Wait until the process exits. Do not start another `profileSession`. That task copies a fresh fixture and will not load this world.
7. The printed `directory=` is the server working directory (`<session>\gabbro\warm\1` when the config is Gabbro). It contains `fabric-server-launch.jar` and `baseline`. From that directory, with Java 21, restart the same world. Do not pass `gabbro.profile.directory`, and do not reuse `gc.log`, so the profile evidence stays intact:

```bat
"C:\Program Files\Eclipse Adoptium\jdk-21.0.4.7-hotspot\bin\java.exe" -XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics -Xms1G -Xmx1G -XX:+UseG1GC -XX:+AlwaysPreTouch -Xlog:gc*:file=gc-restart.log:time,uptime,level,tags -jar fabric-server-launch.jar nogui --offline --world baseline --port 35583
```

8. Connect to `127.0.0.1:35583`. Look at the written coordinates. Record whether that block is still the block you placed. Type `stop`.

Do not run this restart inside `20261212T173303754Z-2ceb1429`. That session has no recorded placed-block coordinate, and a restart there would replace its log. The 12 Dec `existing-chunks` window also generated chunks; the name alone does not mean the player stayed in resident terrain.

Do not run `benchmark` or `smokeTest` while this server is up.

A disposable tooling check, with no connected player, is `.\gradlew.bat profileSession --console=plain "-Pgabbro.bench.profileProbe=true"`. It sends `profile diagnostic 1 5`, waits for `GABBRO_PROFILE_COMPLETED`, and then stops. That recording is not a connected-player result. Pointing `-Pgabbro.server.java` at Temurin 17 runs that same probe on Java 17. Java 21 stays the default server runtime. The 12 Dec 2026 Java 17 probe is in `docs/benchmarks/m2.1-findings.md`.

The 12 Dec 2026 session that used the console commands above is `docs/benchmarks/m2.1-findings.md`. That write-up is one manual JVM. It is not a formal repetition of the idle baseline.

## Client TestKit workloads

`clientBenchmark` is a separate workload category. It connects a disposable BTA 8.0.1 client that carries the Gabbro TestKit mod. Those runs are not part of the idle baseline and are not combined with the manual connected-player sessions in the M2.1 or M2.2 findings. A TestKit client is not an unmodified-client compatibility check.

The client prepares, then the server arms its existing window. For both MVP workloads the client action starts when warmup is armed and continues until the window closes. Login and the initial chunk download stay outside that window. The same warmup and measurement durations are used for every configuration in a comparison. Details, the spawn route, and the one-time Prism setup are in `docs/testkit.md`.

`clientBenchmarkMatrix` repeats that single-session path in an explicit order. Each cell still gets its own JVM and fixture copy. Pair membership is declared in the specification. It is not inferred from directory timestamps. See `docs/benchmarks/matrix.md`.

TestKit does not add `-XX:StartFlightRecording`. A profiled run has one recording, started by the existing `profile` command, and `completed` requires `GABBRO_PROFILE_COMPLETED` plus the profile evidence files. The GC summary keeps whole-process pauses separate from the measurement window. An unprofiled window cut is labeled approximate. `completed` also requires a normal server shutdown and a client process that exited without being killed. The time `START` is written is recorded separately from the client's first running tick.

## Loaded-chunk lookup comparison

The optimization id is `loaded-chunk-lookup`. It is off when `gabbro.optimization.loaded-chunk-lookup` is absent. The only explicit values are `true` and `false`. The mixin plugin reads the property once, before it transforms `ChunkProviderServer` and `World`. Logs, profile `workload.properties`, and per-run results use that stored choice. A running server cannot switch it. The harness rejects a Gabbro session when the requested flag, the `enabled=` line, and `applied=true` do not agree, and when a profile workload file records a different value.

Flag-off Gabbro uses the same JVM argument string as earlier benchmark sessions. Flag-on Gabbro adds `-Dgabbro.optimization.loaded-chunk-lookup=true` and nothing else. Do not set `gabbro.diagnostic.loaded-chunk-consistency` on these sessions. That property walks the chunk map after mutations and runs an extra chunk probe. `benchmark`, `profileSession`, `clientBenchmark`, and `clientBenchmarkMatrix` refuse to start when it is set. Correctness comparisons that need the probe use `differentialCheck`, which is not an MSPT session. See [differential testing](../differential.md).

Use two separate `profileSession` processes. Each one copies the warm fixture into a new session directory. Do not put both flags in one JVM, and do not reuse one world copy for both flags.

Flag off:

```bat
.\gradlew.bat profileSession --console=plain
```

Flag on:

```bat
.\gradlew.bat profileSession --console=plain "-Pgabbro.optimization.loaded-chunk-lookup=true"
```

Quote the `-P` argument in PowerShell. Both use Temurin 21, `-Xms1G -Xmx1G -XX:+UseG1GC -XX:+AlwaysPreTouch`, the diagnostic flags, seed `gabbro-m2`, view distance 10, and an independent disposable copy of fixture `20261212T145620273Z-3e99910e-prep`. Connect an unmodified BTA 8.0.1 client to `127.0.0.1:35583`. Stay in the overworld. Do not enter a portal.

The fixture's overworld spawn block is x=-9, y=127, z=48. View distance 10 loads a square of 10 chunks in each direction around the player's chunk. Decoration can request one chunk past that square. The overworld region headers contain every chunk from x=-13 through 11 and z=-10 through 14, with no holes in that rectangle. A player whose block position stays inside x=-32 through 15 and z=16 through 63 keeps that view square and the decoration chunk inside the rectangle. Those chunks are generated on disk. They are not already loaded into memory until the server asks for them. This is not a resident-only workload. The four walk targets below stay at least seven blocks inside the fence.

The server logs `GABBRO_CHUNK_GENERATION phase=ready count=` when world init finishes, and `phase=shutdown count=` at shutdown. `count` is how many times `ChunkGenerator.generate` ran in that JVM. Loading a chunk from a region file does not increment it. Record both lines. Generation after world init is the shutdown count minus the ready count. That difference includes the player session. A zero difference means this JVM did not generate a chunk after world init.

In each session, after the client is in the world:

1. Stand on the spawn block and run `profile connected-idle 10 120`. Do not move. Wait for `GABBRO_PROFILE_COMPLETED`.
2. Run `profile spawn-neighborhood 10 120`. During the 120-second measurement, walk this loop and repeat it until the window ends. On the coordinate display, +x is east and +z is south.
   - Decrease x by 16.
   - Increase z by 8.
   - Increase x by 16.
   - Decrease z by 8.
   Stay inside x=-32 through 15 and z=16 through 63. One glance at those fences is enough. Do not calculate chunk coordinates.

`profile` starts a JDK `profile` recording for the measurement window. Compare those files only with other `profile` windows. For an unprofiled pair, do not run `profile`. In a flag-off session and a flag-on session, stand on the spawn block through `gabbro-bench window 10 120`, then walk the same loop through a second `gabbro-bench window 10 120`. Write down which window was standing and which was walking. Do not compare a `gabbro-bench` window with a `profile` window.

Report, for each window, mean MSPT, p50, p95, p99, maximum, ticks over 50 ms, effective TPS, and GC pauses. For the recordings, also report server-thread execution samples per second of recording and that count's share of the server-thread samples, plus `ChunkPos` allocation sample weights and counts after setting aside the opening sample described in `docs/benchmarks/m2.1-findings.md`. Note work outside `doTick` when it shows up. Record the two generation counts. The M2.0 idle spread is not a pass/fail gate. One pair is not a speedup claim.

When the pair is repeated, alternate the order: flag off then flag on, then flag on then flag off. Each `profileSession` is its own JVM and its own world copy.

The first profiled pair, flag off then flag on, is `docs/benchmarks/m2.2-findings.md`. That write-up is one manual pair. It is not a speedup claim.

A disposable tooling check with no player is still `.\gradlew.bat profileSession --console=plain "-Pgabbro.bench.profileProbe=true"`. Add `"-Pgabbro.optimization.loaded-chunk-lookup=true"` on a second probe when the transformed startup path is the thing being checked. That probe is not a connected-player result.

## What this workload cannot answer

An empty server does not fill `NetworkManager`'s packet lists, does not call `PlayerServer.tickSendChunks()` for a connected player, and does not stream chunks. A quiet spawn also may not fill the lighting queue. Those paths can be described from bytecode and still have no measured cost here.
