# Paired benchmark matrix

`clientBenchmarkMatrix` runs ordered TestKit pairs by calling the existing `clientBenchmark` session path. It does not start a second server driver, a second client driver, or a second session format.

`benchmark`, `profileSession`, `smokeTest`, and `clientBenchmark` keep their current meanings. The matrix holds the same `run/benchmarks/benchmark.lock`. A second benchmark fails immediately instead of waiting. The matrix does not acquire that lock again while a cell is running.

This is infrastructure. A pair that favors one configuration is not a classification that the configuration is beneficial. `summary.properties` records `classification=not-evaluated`.

## Specification

The file is UTF-8 text without a BOM. Blank lines and `#` comments are ignored. The runner validates the whole file before it acquires the lock and before it starts a server or a client.

```
format=1
warmupSeconds=10
measureSeconds=120
jfr=false
backend=prism

configuration lookup-on
serverProperties=gabbro.optimization.loaded-chunk-lookup=true
artifact=current

configuration lookup-off
serverProperties=gabbro.optimization.loaded-chunk-lookup=false
artifact=current

workload connected-idle
minLaps=0
maxLaps=0
maxFenceViolations=0
requireNoGeneration=true

cell idle-on configuration=lookup-on workload=connected-idle
cell idle-off configuration=lookup-off workload=connected-idle
pair idle a=idle-on b=idle-off

order idle-on
order idle-off
```

`order` is the planned cell sequence. `pair` names cell A and cell B. `executionOrder` records that plan: `A-then-B` when cell A is earlier in `order`, and `B-then-A` when cell B is earlier. `acceptedOrder` records the chronology of the two accepted session ids. A rejected attempt that is retried can make the accepted sessions occur in the other order. The runner does not infer a pair from timestamps, from adjacency in a result file, or from the loaded-chunk property.

Identifiers are short lowercase tokens. Configurations, workloads, cells, pairs, and order entries cannot repeat. Every cell appears once in `order`. A cell belongs to at most one pair. The two cells in a pair use the same workload. Workload names are `connected-idle` and `spawn-neighborhood`.

`artifact=current` is the Gabbro JAR of this process. `artifact=explicit` is a prebuilt JAR. It requires `artifactPath`, `artifactSha256`, and `artifactRevision` on that configuration. The path is a file path, relative to the project directory or absolute. `ArtifactReference.resolve` reads the file and rejects it when the SHA-256 differs from `artifactSha256`. The selected file is then copied to the session's `mods/gabbro.jar`. That installed file is hashed again and must equal the configuration SHA-256 before the server process starts. The session manifest's `gabbroJarSha256` is the hash of the installed file. `artifactRevision` is the source revision recorded for that JAR. The runner does not check out another Git revision, run a build, or execute a shell command. Upstream, Babric, the client, and TestKit stay the single artifacts of this process.

`serverProperties=none` passes no extra `-D` flags. `gabbro.diagnostic.loaded-chunk-consistency` is rejected. Configuration identity is the configuration id. Server properties are one field on that configuration, not the identity itself. Differential cases are not matrix cells. They are described in [differential testing](../differential.md).

`jfr` is a property of the whole matrix. A profiled comparison is a separate matrix from an unprofiled one. The runner does not publish one median across those two kinds of observation.

`backend` is optional. `prism` and `headless` are the accepted values. An omitted field is Prism, so existing specifications keep the graphical backend. `gabbro.bench.backend` selects the backend when the specification omits the field. A declared specification backend that disagrees with that property fails before a server or a client starts. Continuation identity includes the backend, the 854 by 480 window, and the 30 FPS limit. Headless identity also includes the Minecraft b1.7.3 hash and the merged game JAR hash. A pair whose accepted cells recorded different backends is `incompatible`. A diagnostic client JFR session is not accepted as matrix evidence. An accepted cell must have finished preparation. Headless acceptance revalidates `client-native-maps.txt` for every required phase. Headless and Prism matrices are different measurement categories. Do not compare a headless matrix with a historical graphical-client matrix.

Warmup and measurement durations are also properties of the whole matrix. Each cell is one fresh server JVM and one fixture copy. Repetitions are additional cells and pairs, not extra runs inside one session.

## Acceptance thresholds

Omitted threshold fields are not checked. That is what keeps a short diagnostic from inheriting the 120-second M2.2 lap count or distance band. The fields that are present are enforced.

| Field | Meaning |
| --- | --- |
| `minLaps`, `maxLaps` | Inclusive lap bounds |
| `minDistance`, `maxDistance` | Inclusive distance bounds |
| `minClientTicks`, `maxClientTicks` | Inclusive client tick bounds |
| `maxDeviationCount` | Maximum recorded samples farther than the client's route threshold |
| `requireWaypointOrder` | Waypoints are read from `MOVING` onward. Preparation lines before that are not the route. A loop then follows 1, 2, …, wrapping to 0. A prefix is enough. Idle stays on 0 |
| `maxFenceViolations` | Maximum `FAILED reason=bounds` lines. Omitted means zero |
| `requireNoGeneration` | Recorded generation and `newRegions` must be 0. `unavailable` fails this check. It is not stored as zero |

Waypoint order is read from `progress.txt`, not from a column of `summary.tsv`. Summary columns are read by header name. A missing required column, a header that does not match the harness header, or a row with a different field count is a failed check. A missing metric is `absent` in the matrix table. It is not published as zero.

A completed process is not an accepted cell. Acceptance also requires the existing session result: measurement line, requested and effective optimization flag, graceful client protocol, confirmed client termination without a forced game exit, graceful server shutdown, and, when `jfr=true`, the existing profile evidence. `clientExit=unavailable` stays unavailable.

An accepted cell, a comparable pair, and a complete matrix are separate. A pair is comparable only when both cells are accepted and share workload, window, JFR state, backend, and fixture hash. A same-artifact pair also requires one Gabbro JAR hash. A cross-artifact pair may record two Gabbro JAR hashes when each launched hash is the SHA-256 that configuration declared. Any other artifact difference is `incompatible` and has no paired difference. `executionOrder` stays the planned cell order. `acceptedOrder` stays the chronology of the accepted session ids.

## Difference and aggregation

For a comparable pair the difference of a metric is `value(cell A) - value(cell B)`. The sign does not flip when the planned order is B-then-A, and it does not flip when a retry makes the accepted session for B earlier than the accepted session for A. A negative difference means A recorded a lower value than B. The runner does not decide whether that is an improvement.

Published metrics are mean MSPT, p50, p95, p99, maximum, ticks over 50 ms, effective TPS, the measurement-window GC pauses, and the workload evidence that both cells actually recorded. A metric that is missing or `unavailable` on either cell is omitted. It is not treated as zero.

Independent pairs with the same workload, configurations, JFR state, and window are aggregated by the median paired difference, the minimum, the maximum, and the span. The repetitions are the pairs. Ticks inside one window are not repetitions. Profiled and unprofiled pairs stay in separate groups.

## Invocation

PowerShell needs the quotes.

```bat
.\gradlew.bat clientBenchmarkMatrix --console=plain "-Pgabbro.bench.matrix=docs/benchmarks/examples/diagnostic-matrix.matrix"
```

The twelve-session order from 14 Dec 2026 is `docs/benchmarks/examples/m22-chronological-order.matrix`. Running that file would repeat the measurement. It is an example of the specification, not a new result.

Do not pass `gabbro.bench.workload`, `gabbro.bench.warmup`, `gabbro.bench.measure`, `gabbro.bench.runs`, `gabbro.bench.jfr`, or `gabbro.bench.serverProperties` to this task. Those values live in the specification. `gabbro.bench.prism`, `gabbro.bench.prismData`, `gabbro.bench.instance`, `gabbro.bench.clientJava`, and `gabbro.bench.backend` still select the client, as they do for `clientBenchmark`. A headless matrix can also set `backend=headless` in the specification.

## Continuation

```bat
.\gradlew.bat clientBenchmarkMatrix --console=plain "-Pgabbro.bench.matrixId=<matrixId>"
```

Continuation requires the same specification bytes and the same execution identity: Git revision, dirty state, porcelain hash, the process Gabbro JAR, the artifact plan (each configuration's reference, SHA-256, and source revision), TestKit JAR, upstream JAR, Babric zip, client JAR, Minecraft b1.7.3 hash, merged game JAR hash, fixture id and `level.dat` hash, server and client JVM versions, the pinned server JVM arguments, the backend, the window size, the FPS limit, and the specification hash. Prism records the merged game JAR hash as `none`. A changed explicit JAR fails that check before a server or a client starts. Start a new matrix for a different environment. Accepted headless sessions are revalidated, including native-map evidence and the recorded JAR hashes.

Accepted cells are not rerun. If an accepted session directory is gone, or its evidence no longer meets acceptance, continuation stops instead of inventing that evidence. A failed or incomplete cell is retried with a new session id and the same cell id. The earlier attempt stays on disk. Continuation keeps `executionOrder` as the planned cell sequence. The published `acceptedOrder` follows the session ids that were actually accepted.

If a session finished and the matrix result file was not written, continuation judges the recorded session. A session that still meets acceptance is kept. It is not run again. A missing session is not reconstructed.

## Artifacts

```
run/benchmarks/matrices/<matrixId>/
  specification.matrix
  identity.properties
  plan.properties
  state.properties
  matrix.log
  cells.tsv
  pairs.tsv
  summary.properties
  cells/<cellId>/attempt-<n>.association.properties
  cells/<cellId>/attempt-<n>.result.properties

run/benchmarks/sessions/<sessionId>/
```

The association file is written when the session id is allocated and before the server and client processes start. The session id comes from `ClientBenchmark.allocate`. The matrix does not choose it by listing directories.

Session manifests stay in the session directory. The matrix does not rewrite them. A new matrix id gets a new directory. `state.properties`, results, and the published tables are replaced by an atomic move so a torn write is not a completed matrix.

`state=completed` means every cell was accepted and every pair was comparable. `incomplete` means the matrix stopped with a rejected cell or a withheld pair. Failed attempts remain inspectable.

## Failure handling

A rejected cell names the first failed check: lifecycle, optimization, generation, waypoint order, fence, distance, a missing or malformed metric, a shifted summary row, or an identity field that does not match the matrix. Later cells still run unless the owned server is still alive. In that case the lock stays held and the matrix stops.

The matrix log is operational text. Acceptance is the result files and the session evidence, not the log.

## Limitations

- A cross-artifact matrix compares prebuilt JARs named in the specification. It does not build them, switch Git branches, or execute a shell command.
- One matrix is one JFR state and one warmup/measurement window.
- Thresholds are whatever the specification states. The runner has no built-in six-lap or 120-second distance rule.
- A single pair, and a median of several pairs, are observations. They are not a significance test and they are not a decision to enable an optimization.
- The published M2.0, M2.1, and M2.2 tables are unchanged. This runner does not rewrite those sessions.
