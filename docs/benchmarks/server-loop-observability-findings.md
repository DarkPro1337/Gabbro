# Server-loop observability findings

This is the overhead and runtime record for opt-in server-loop and tick-phase observability on `feature/server-loop-observability`. It is not an optimization result. MSPT stays active `doTick()` time. The metric definitions are in [server-loop observability](../observability.md).

The implementation commit is `f6707b8ce7714e5785d8c88118b518cb9d25c6a6`. The pre-change baseline is `06326ed685cc295623577f5e0ac79abb5f66a7a8`. All three matrices used that candidate revision with `gitDirty=false`. `classification=not-evaluated` on every matrix. Two pairs per workload are preliminary. They are not a significance test, and they do not establish zero overhead.

Profiled and unprofiled results stay separate. Combined overhead of loop, phases, and periodic reporting together was not isolated by these matrices.

| Commit | Role |
| --- | --- |
| `06326ed685cc295623577f5e0ac79abb5f66a7a8` | Pre-change baseline JAR used by the disabled-path matrix. |
| `f6707b8ce7714e5785d8c88118b518cb9d25c6a6` | Candidate revision for the VPS checks, the playtest, and all three matrices. |

## Acceptance review

Issue #21 asks for timestamps and a phase split so a slow tick can be placed in time. It does not ask for a server optimization, and it does not ask this work to explain Issue #24.

| Criterion | Status |
| --- | --- |
| Distinguish active `doTick()` duration from other server-loop work and sleep | Met. Loop records keep MSPT, tick-entry interval, sleep, outer network, and `tickSendChunks` apart. |
| Record tick intervals and timestamps for slow ticks | Met. `GABBRO_SLOW_TICK` carries sequence, `wallMs`, `nano`, active duration, and the preceding interval. |
| Identify chunk preparation, generation, compression, saving, and other relevant server-loop phases | Met. Phase ids and boundaries are documented. Active-tick and outer-loop buckets stay separate. |
| Preserve existing MSPT semantics | Met. Existing `GABBRO_TICK_STATS`, `GABBRO_BENCH`, and `over50ms` definitions are unchanged. |
| Keep detailed instrumentation independently configurable | Met. `loop`, `phases`, and `periodic` are independent and default to false. |
| Measure instrumentation overhead | Met for the matrices below. Combined loop+phases+periodic cost is still unisolated. |
| Add regression tests and document the new metrics | Met. Portable tests cover flags, store publication, phase accounting, and mixin contracts. |

The VPS playtest of `f6707b8` recorded one long interval of 284.905 ms after an active tick of 18.593 ms. Chunk sending occupied 263.362 ms of that interval. That observation keeps the active-tick and outer-loop split. It is not an `over50ms` event.

## Runtime verification

The VPS checks below were reported as passed on Linux with the pinned upstream JAR, Babric zip, and published fixture. They were not rerun for this document.

- `check`
- `smokeTest`, including the enabled-observability server and packet-class initialization
- `differentialCheck`: 4/4 cases passed
- Real BTA 8.0.1 client playtest
- Successful graceful shutdown

The final playtest recorded:

| Field | Value |
| --- | --- |
| Completed ticks | 5,443 |
| Mean MSPT | 15.137 |
| p95 | 34.180 ms |
| p99 | 115.939 ms |
| Max | 336.867 ms |
| Effective TPS | 20.000 |
| Slow ticks | 172 |
| Published slow-tick records | 172 |
| Omitted slow ticks | 0 |
| Diagnostic reporting periods | 54 |
| Incomplete ticks or phases | none |
| Chunks generated after server readiness | 425 |

Phase generation counts agreed with the global generation counter after accounting for world initialization. The playtest used an intentionally short autosave interval. That save frequency is not a normal hosting setting.

A local Windows `harnessTest` is not this runtime verification.

## Artifacts

| Item | Value |
| --- | --- |
| Candidate Gabbro JAR | `41bfdd255bdb2609bfcf6ebabec64fb459cc41624e883a43c0ca525a12347cc7` |
| Baseline Gabbro JAR | `8a313376df9b57bda526928dcc7ae6c0c1a0f23ae56a68ac360ed3b5f6596d22` |
| TestKit JAR | `4ef92f2645883548168f4e78c61783a3e11b804aead6a44e68d9c35d9409e861` |
| Upstream server JAR | `8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106` |
| Babric zip | `91b2d1a06d4f35fa8ae5bfeedbcd12147dd28e4879abb15c684bd3e4be7224d1` |
| Client JAR | `389f042bfd5c02f2bb282303a679a2371e6d6d8c80c6d7afec0a9f48c749b982` |
| Fixture | `20261212T145620273Z-3e99910e-prep` |
| Fixture `level.dat` | `4c3c71b3091e6a1c79ef7296b5b9fe71c55ddf014bbe30aa0e210e06e54da2e8` |
| Server JVM | `openjdk version "21.0.13.1" 2026-11-17 LTS` |
| Client JVM | `openjdk version "17.0.21.1" 2026-11-17` |
| Backend | headless |
| Warmup / measurement | 10 s / 120 s |

Unprofiled launches used `-XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics -Xms1G -Xmx1G -XX:+UseG1GC -XX:+AlwaysPreTouch -Xlog:gc*:file=gc.log:time,uptime,level,tags`. The profiled matrix identity also lists `StartFlightRecording`. Each cell used a fresh JVM and an independent fixture copy. Effective TPS was 20.000 in every accepted session.

The phases matrices set only `gabbro.observability.phases`. Loop and periodic stayed absent, so they stayed false. The disabled-path matrix set no observability properties on either JAR.

Cell A is phases-on, or the candidate. A difference is A minus B. A negative difference is a lower A value. The sign does not flip with execution order.

## Unprofiled phases matrix

Matrix `20261220T150802793Z-a59787d1`. Same candidate JAR. Phases on minus phases off. JFR off.

One movement cell was rejected on attempt 1. The copied matrix result records `reason=bench-line` and `sessionStatus=incomplete` for `move-off-2` session `20261220T152345052Z-1f9b2a08`. Continuation retried that cell as attempt 2, session `20261220T153337850Z-7d3cff9c`, and accepted it. The verification note described that failed movement cell as stuck. The copied matrix directory does not include the session log.

Accepted chronology: idle off, idle on, idle on, idle off, movement on, movement off, movement on, movement off. Both movement pairs were accepted ON before OFF. Pair `move-2` was planned B-then-A. The retry made its accepted order A-then-B.

| Session | Workload | Side | Mean | p50 | p95 | p99 | Max | Over 50 ms | TPS | GC pauses | GC ms |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `20261220T150802823Z-e0562084` | connected-idle | phases-off | 11.724 | 10.862 | 18.156 | 21.538 | 35.894 | 0 | 20.000 | 9 | 25.366 |
| `20261220T151040973Z-1ceecffd` | connected-idle | phases-on | 13.154 | 13.056 | 18.782 | 22.642 | 34.245 | 0 | 20.000 | 7 | 30.028 |
| `20261220T151317684Z-74ec629d` | connected-idle | phases-on | 13.889 | 13.739 | 20.368 | 24.440 | 47.083 | 0 | 20.000 | 8 | 31.634 |
| `20261220T151552489Z-04f6c239` | connected-idle | phases-off | 14.364 | 14.442 | 20.305 | 24.199 | 35.221 | 0 | 20.000 | 7 | 26.600 |
| `20261220T151829206Z-d267ed41` | spawn-neighborhood | phases-on | 14.666 | 14.193 | 21.626 | 26.410 | 90.335 | 12 | 20.000 | 17 | 88.663 |
| `20261220T152107275Z-8626a642` | spawn-neighborhood | phases-off | 13.867 | 13.267 | 20.209 | 25.404 | 126.667 | 12 | 20.000 | 7 | 39.986 |
| `20261220T152431625Z-a723ce4d` | spawn-neighborhood | phases-on | 13.923 | 13.373 | 19.958 | 25.496 | 131.991 | 12 | 20.000 | 12 | 64.408 |
| `20261220T153337850Z-7d3cff9c` | spawn-neighborhood | phases-off | 14.076 | 13.735 | 20.063 | 25.401 | 127.698 | 12 | 20.000 | 16 | 85.679 |

| Pair | Workload | Planned order | Accepted order | Mean | p95 | p99 | Over 50 ms |
| --- | --- | --- | --- | ---: | ---: | ---: | ---: |
| idle-1 | connected-idle | B-then-A | B-then-A | +1.430 | +0.626 | +1.104 | 0 |
| idle-2 | connected-idle | A-then-B | A-then-B | −0.475 | +0.063 | +0.241 | 0 |
| move-1 | spawn-neighborhood | A-then-B | A-then-B | +0.799 | +1.417 | +1.006 | 0 |
| move-2 | spawn-neighborhood | B-then-A | A-then-B | −0.153 | −0.105 | +0.095 | 0 |

Median paired differences:

- Connected-idle: mean MSPT +0.4775 ms, p95 +0.3445 ms, p99 +0.6725 ms.
- Spawn-neighborhood: mean MSPT +0.323 ms, p95 +0.656 ms, p99 +0.5505 ms.

Slow-tick difference was zero in all four pairs. Mean MSPT pair signs are mixed. These medians are observations. They are not a proven phases-on cost, and they are not zero overhead.

## Disabled-path matrix

Matrix `20261220T154026869Z-815590d6`. Candidate minus pre-change baseline. Observability flags absent. JFR off. All eight cells passed on the first attempt. Accepted order matches the plan.

| Session | Workload | Side | Mean | p50 | p95 | p99 | Max | Over 50 ms | TPS | GC pauses | GC ms |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `20261220T154026917Z-e5a026c0` | connected-idle | baseline | 14.018 | 14.072 | 20.223 | 24.394 | 60.553 | 3 | 20.000 | 11 | 55.768 |
| `20261220T154305602Z-11dc2d08` | connected-idle | candidate | 13.305 | 13.323 | 19.167 | 23.799 | 54.288 | 1 | 20.000 | 7 | 33.665 |
| `20261220T154542194Z-b8776d4b` | connected-idle | candidate | 14.065 | 13.922 | 20.320 | 24.087 | 58.595 | 1 | 20.000 | 7 | 34.172 |
| `20261220T154820946Z-33467e87` | connected-idle | baseline | 13.148 | 12.702 | 19.745 | 23.320 | 37.947 | 0 | 20.000 | 7 | 26.729 |
| `20261220T155057456Z-e639e490` | spawn-neighborhood | candidate | 12.313 | 11.186 | 18.518 | 23.810 | 124.072 | 13 | 20.000 | 10 | 37.495 |
| `20261220T155333460Z-ab07cb45` | spawn-neighborhood | baseline | 10.095 | 8.987 | 15.297 | 19.221 | 113.522 | 12 | 20.000 | 17 | 53.135 |
| `20261220T155609340Z-5378616f` | spawn-neighborhood | baseline | 12.522 | 11.342 | 18.829 | 23.611 | 115.129 | 13 | 20.000 | 7 | 30.196 |
| `20261220T155845334Z-8c69d062` | spawn-neighborhood | candidate | 10.538 | 9.328 | 15.799 | 21.047 | 100.277 | 12 | 20.000 | 9 | 28.785 |

| Pair | Workload | Planned order | Accepted order | Mean | p95 | p99 | Over 50 ms |
| --- | --- | --- | --- | ---: | ---: | ---: | ---: |
| idle-1 | connected-idle | B-then-A | B-then-A | −0.713 | −1.056 | −0.595 | −2 |
| idle-2 | connected-idle | A-then-B | A-then-B | +0.917 | +0.575 | +0.767 | +1 |
| move-1 | spawn-neighborhood | A-then-B | A-then-B | +2.218 | +3.221 | +4.589 | +1 |
| move-2 | spawn-neighborhood | B-then-A | B-then-A | −1.984 | −3.030 | −2.564 | −1 |

Median paired differences:

- Connected-idle: mean MSPT +0.102 ms, p95 −0.2405 ms, p99 +0.086 ms.
- Spawn-neighborhood: mean MSPT +0.117 ms, p95 +0.0955 ms, p99 +1.0125 ms.

Mean MSPT pair differences were idle −0.713 and +0.917 ms, and movement +2.218 and −1.984 ms. The signs change with the pair. Disabled-path cost is not assumed to be zero: the mixin plugin still reads the new properties, the server logs `GABBRO_OBS_CONFIG`, and `doTick()` still calls an inactive observability object. These pairs do not isolate that cost from ordinary session variation.

Every accepted spawn-neighborhood cell in this matrix recorded `over50ms` 12 or 13. That is the same movement pattern already noted in M2.2. This matrix does not explain those ticks.

## Profiled phases matrix

Matrix `20261220T160430490Z-cce12517`. Same candidate JAR. Phases on minus phases off. JFR on. All eight cells passed on the first attempt. Accepted order matches the plan.

These means include sampling overhead. They are not combined with the unprofiled means, and they are not a revision of the unprofiled phases matrix.

| Session | Workload | Side | Mean | p50 | p95 | p99 | Max | Over 50 ms | TPS | GC pauses | GC ms |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `20261220T160430535Z-9c44d6cf` | connected-idle | phases-off | 10.622 | 10.062 | 16.104 | 19.148 | 28.627 | 0 | 20.000 | 11 | 56.523 |
| `20261220T160707252Z-6c7fcf5b` | connected-idle | phases-on | 14.189 | 13.748 | 21.308 | 25.277 | 39.078 | 0 | 20.000 | 7 | 44.043 |
| `20261220T160943539Z-783b5d34` | connected-idle | phases-on | 14.445 | 14.271 | 21.000 | 25.164 | 73.191 | 1 | 20.000 | 7 | 35.231 |
| `20261220T161221039Z-92c12083` | connected-idle | phases-off | 13.936 | 13.809 | 20.315 | 24.578 | 58.561 | 1 | 20.000 | 10 | 61.328 |
| `20261220T161500019Z-c12d4faa` | spawn-neighborhood | phases-on | 17.889 | 16.831 | 26.510 | 33.363 | 116.290 | 12 | 20.000 | 20 | 109.305 |
| `20261220T161736288Z-f0fff7dc` | spawn-neighborhood | phases-off | 12.814 | 11.727 | 19.422 | 25.062 | 104.489 | 12 | 20.000 | 17 | 83.567 |
| `20261220T162011211Z-f1688fce` | spawn-neighborhood | phases-off | 13.656 | 12.816 | 19.885 | 24.753 | 102.958 | 12 | 20.000 | 13 | 73.948 |
| `20261220T162248658Z-3dc9116b` | spawn-neighborhood | phases-on | 13.680 | 12.690 | 20.515 | 27.761 | 132.820 | 15 | 20.000 | 17 | 107.305 |

| Pair | Workload | Planned order | Accepted order | Mean | p95 | p99 | Over 50 ms |
| --- | --- | --- | --- | ---: | ---: | ---: | ---: |
| idle-1 | connected-idle | B-then-A | B-then-A | +3.567 | +5.204 | +6.129 | 0 |
| idle-2 | connected-idle | A-then-B | A-then-B | +0.509 | +0.685 | +0.586 | 0 |
| move-1 | spawn-neighborhood | A-then-B | A-then-B | +5.075 | +7.088 | +8.301 | 0 |
| move-2 | spawn-neighborhood | B-then-A | B-then-A | +0.024 | +0.630 | +3.008 | +3 |

Median paired differences:

- Connected-idle: mean MSPT +2.038 ms, p95 +2.9445 ms, p99 +3.3575 ms.
- Spawn-neighborhood: mean MSPT +2.5495 ms, p95 +3.859 ms, p99 +5.6545 ms.

Mean MSPT pair differences were idle +3.567 and +0.509 ms, and movement +5.075 and +0.024 ms. Movement slow-tick differences were 0 and +3. The profiled medians are larger than the unprofiled phases medians. That comparison is descriptive. It does not isolate JFR cost from phases cost, because the unprofiled and profiled matrices are separate runs.

## What the matrices do not measure

The phases matrices leave loop and periodic off. The disabled-path matrix leaves every observability flag absent. No matrix enabled loop, phases, and periodic together. Combined overhead of those three flags is therefore unmeasured.

The playtest enabled the diagnostic path, including a short autosave interval. Its MSPT table is a functional record, not an overhead pair.

## Recommendation

Keep every observability flag off by default. Leave optimization defaults unchanged.

For ordinary hosting, leave observability off unless a diagnosis needs it. When a slow tick or a long interval needs timestamps, enable loop and periodic reporting. Add phases when that record needs a phase split. Keep JFR as a separate measurement. Do not treat a default Gabbro launch as an observability session.

These pairs do not justify enabling phases for ordinary hosting, and they do not justify a claim that the disabled path is free. Issue #21 can be closed only after the maintainer accepts this record and the change is integrated. Issue #24 stays a separate investigation. These records make that investigation possible. They do not explain the twelve movement ticks.

## Limitations

- Two pairs per workload are preliminary. They are not a significance test.
- Profiled and unprofiled results are separate. They are not mixed into one overhead number.
- Combined overhead of loop, phases, and periodic reporting was not isolated.
- Disabled-path medians are near zero, with mixed pair signs. That is not a proof of zero overhead.
- The unprofiled phases matrix accepted both movement pairs ON before OFF after one continuation.
- The copied matrix directory records the failed movement attempt as `bench-line`. It does not include that session log.
- The playtest figures above were supplied with the completed VPS verification. The copied matrix directories do not contain that playtest log.
- The playtest autosave interval was intentionally short. Do not extrapolate its save frequency to normal hosting.
- `NetworkManager` read and write threads are not instrumented.
- Issue #24 still needs a runtime correlation.
- Raw session directories stay on the VPS. They are not in the published commits.
