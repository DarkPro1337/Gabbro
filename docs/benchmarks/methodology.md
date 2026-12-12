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
| `gabbro.bench.jfr` | unset, meaning false | `true` or `false`. `true` adds a profile recording. Those runs are not baseline numbers |

An explicit JVM property `gabbro.bench.warmupSeconds` or `gabbro.bench.measureSeconds` uses the same integer rule. An absent JVM property means zero, which leaves the in-process window disabled. A malformed explicit value aborts server startup instead of disabling the window.

Each `benchmark` invocation creates a new directory under `run/benchmarks/sessions/<timestamp>-<id>/`. That directory holds `manifest.properties`, `git-status.txt`, `summary.tsv` or `summary-jfr.tsv`, and one subdirectory per configuration, scenario, and run. The run directory holds the game log, stdout, stderr, `gc.log`, `result.properties`, and `recording.jfr` when JFR is enabled. The manifest records the Git revision or `unavailable`, whether the work tree was dirty, the upstream JAR and Babric zip SHA-256 values, the JVM version and arguments, the workload parameters, and the prepared-world identity when a warm run used one. A failed or interrupted invocation leaves the directory in place with `status=failed` or `status=incomplete`. A later invocation does not delete or rewrite it.

Cold lets the server create `baseline` in that run directory. Warm copies a published fixture. The fixture is reusable only after the original server's preparation passes `RunChecks.requireRun`, `level.dat` is non-empty, and `fixture.properties` matches the current upstream SHA-256, seed, view distance, difficulty, and `spawn-monsters`. A stale or incomplete fixture is left on disk and is not copied. Preparation then writes a new fixture directory. The copy is hashed against the fixture before the benchmark JVM starts. Older trees such as `run/benchmarks/prepared-world/` and `run/benchmarks/results/` are not migrated or deleted.

Raw logs, GC logs, recordings, fixtures, and session files stay under `run/`, which is gitignored. `result.properties` repeats `over50ms` and the wall-clock fields. MSPT fields on configurations A and B are `n/a`. They are not stored as zero.

A and B have no `GABBRO_BENCH` line. After `Done (` they stay up for warmup plus measure seconds and then stop. Their comparable outputs are ready time, shutdown time, and the GC cut.

## JFR

Profile recordings use the JDK 21 flag:

```text
-XX:StartFlightRecording=filename=recording.jfr,settings=profile,dumponexit=true,disk=true
```

`settings=profile` enables allocation and CPU sampling. That has overhead, so a JFR run is stored separately (`summary-jfr.tsv`) and is not mixed into the baseline table. Recordings stay local. Inspection uses `jfr summary` and `jfr print` from the same JDK. async-profiler is not used.

## What this workload cannot answer

An empty server does not fill `NetworkManager`'s packet lists, does not call `PlayerServer.tickSendChunks()` for a connected player, and does not stream chunks. A quiet spawn also may not fill the lighting queue. Those paths can be described from bytecode and still have no measured cost here.
