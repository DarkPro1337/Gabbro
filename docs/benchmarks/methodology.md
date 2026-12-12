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

The window therefore excludes:

- JVM and server startup, including world creation or world load before the tick loop
- the configured warmup
- shutdown, the stop command, and `stopServer()`

`GABBRO_BENCH` is written when the window closes, before `GABBRO_SHUTDOWN_BEGIN`. The harness rejects a run where that order is reversed.

Fields on that line:

| Field | Meaning |
| --- | --- |
| `elapsedMs` | Time from the first recorded tick entry to the last recorded tick return |
| `count` | Completed ticks inside the window |
| `meanMspt`, `p50`, `p95`, `p99`, `max`, `over50ms` | Active `doTick()` time. Slow ticks stay in the sample |
| `tps` | Entries into `doTick()` per second, from the same interval rule as the lifetime stats |
| `meanIntervalMs` | Mean time between those entries |
| `intervalMinusMeanMs` | `meanIntervalMs` minus `meanMspt`. This is an estimate of work and sleep outside `doTick()`. The last tick is in the mean and in no interval, so the estimate is not an exact outside-`doTick()` integral |

Startup duration is the harness wall clock from process start to `Done (`, plus the game's own `Done (<nanos>ns)` timer. Shutdown duration is the wall clock from sending `stop` until the process exits. That shutdown interval includes the stop command's world save and the later `stopServer()` save. It is not a pure compression benchmark.

`autosaveInterval=0`, so the periodic save inside `World.tick()` does not run. Idle-window samples do not include a periodic region write. The save cost measured here is the shutdown save only.

## Cross-configuration GC window

Each process logs JDK unified GC to `gc.log` in its working directory. A pause line looks like `[2026-12-12T16:23:42.516+0400][0.016s][info][gc]`. The parser reads the `[<seconds>s]` uptime, not the date field. Pauses whose uptime falls between ready-plus-warmup and ready-plus-warmup-plus-measure are summed. A pause line without that uptime is ignored. Ready time is the harness wall clock, while the log timestamp is JVM uptime, so this cut is approximate by the time between process start and JVM log start. These pauses are comparable across A, B, and C. They are not the same sample as C's MSPT window: MSPT starts at the first post-warmup tick, and the GC cut starts at the wall-clock warmup boundary.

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

| Property | Default | Meaning |
| --- | --- | --- |
| `gabbro.bench.warmup` | 60 | Seconds of ticks discarded after the first `doTick()` |
| `gabbro.bench.measure` | 120 | Seconds of ticks kept after warmup |
| `gabbro.bench.runs` | 3 | Independent JVMs. Each run has its own directory |
| `gabbro.bench.scenario` | `warm` | `warm`, `cold`, or `both` |
| `gabbro.bench.jfr` | unset | `true` adds a profile recording. Those runs are not baseline numbers |

Cold deletes any copied world and lets the server create `baseline`. Warm copies `run/benchmarks/prepared-world/baseline`, which the original server generates once with the same seed and properties, then stops. Later warm runs reuse that directory when `level.dat` is already present. Raw logs, GC logs, recordings, and `run/benchmarks/results` stay under `run/`, which is gitignored.

A and B have no `GABBRO_BENCH` line. After `Done (` they stay up for warmup plus measure seconds and then stop. Their comparable outputs are ready time, shutdown time, and the GC cut.

## JFR

Profile recordings use the JDK 21 flag:

```text
-XX:StartFlightRecording=filename=recording.jfr,settings=profile,dumponexit=true,disk=true
```

`settings=profile` enables allocation and CPU sampling. That has overhead, so a JFR run is stored separately (`summary-jfr.tsv`) and is not mixed into the baseline table. Recordings stay local. Inspection uses `jfr summary` and `jfr print` from the same JDK. async-profiler is not used.

## What this workload cannot answer

An empty server does not fill `NetworkManager`'s packet lists, does not call `PlayerServer.tickSendChunks()` for a connected player, and does not stream chunks. A quiet spawn also may not fill the lighting queue. Those paths can be described from bytecode and still have no measured cost here.
