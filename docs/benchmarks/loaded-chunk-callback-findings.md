# Loaded-chunk callback findings

This is the evaluation of removing the `CallbackInfoReturnable` allocation from `World.isBlockLoaded(Lnet/minecraft/core/world/pos/TilePosc;)Z`. The control is the accepted lookup from #12, with the flag on. The candidate is that lookup with the callback allocation removed, also with the flag on. It is not a flag-off against flag-on comparison, and it is not part of the M2.2 tables.

The allocation elimination is demonstrated. The MSPT pairs do not establish an improvement, and they do not establish a causal regression. Production integration of the callback-free implementation is deferred. The lookup on `dev` stays the accepted #12 inject, off by default.

The experiment is preserved on `feature/loaded-chunk-callback-elimination`. That branch is not merged here.

| Commit | Role |
| --- | --- |
| `ec49abe739869b8635735ca271c0347728767220` | Cross-artifact matrix support. Published separately. |
| `c7cae66584c25d26f18de3e4beff5a486609f6ff` | Callback-free `isBlockLoaded` implementation. Not integrated. |
| `a5d19c82c580af4da5b03ee30476c55302983845` | First findings commit on the experiment branch. Its recommendation was to retain the rewrite. This document supersedes that recommendation. The measurements in that commit are unchanged. |

## Transformation

Mixin 0.8.7 `@Inject` on a return value constructs `CallbackInfoReturnable` before the handler. A redirect of `isChunkLoaded(ChunkPosc)` would leave the preceding `new ChunkPos`. An overwrite would replace the original fallback. The experimental mixin plugin rewrites `isBlockLoaded(TilePosc)` in `IMixinConfigPlugin.preApply`, and only when the executable instructions are still the pinned shape: `inBounds`, then `new ChunkPos(TilePosc)`, then `isChunkLoaded(ChunkPosc)`. A different shape aborts startup. No MixinExtras dependency was added.

The prefix loads `chunkProvider`, tests `instanceof LoadedChunkView`, and returns from `BlockLoadedAnswer.fromView`. That method calls `TilePosc.inBounds` and then `LoadedChunkView.gabbro$isLoaded` with `ChunkKeys.blockToChunk` (`>> 4`). It does not construct a `ChunkPos`, a callback, or a boxed boolean. The original instructions stay in the method and run for any other provider, including that provider's `ChunkPos` allocation. The injections on `getChunk`, `getChunkFromBlockCoords`, `getChunkFromChunkCoords`, and `isChunkLoaded(int, int)` are unchanged.

The class-file difference between the frozen jars is those four entries: new `BlockLoadedAnswer` and `IsBlockLoadedRewrite`, and changed `GabbroMixinPlugin` and `WorldChunkLookupMixin`.

`preApply` is a second transformation mechanism beside the existing `@Inject` handlers. The shape lock has to be revisited on every upstream port of `isBlockLoaded(TilePosc)`. Another mod that injects into the same method can see the rewritten instructions, or can change them before this plugin's shape check, depending on mixin configuration order. A mismatch aborts server startup rather than falling back to the accepted inject. That maintenance and compatibility cost is part of why the rewrite stays off `dev` until a later decision.

## Bytecode

Original pinned method, from `bta.v8.0.1.server.jar`:

```
aload_1
aload_0
invokeinterface TilePosc.inBounds(WorldSource)Z
ifne
iconst_0
ireturn
aload_0
new ChunkPos
dup
aload_1
invokespecial ChunkPos.<init>(TilePosc)V
invokevirtual World.isChunkLoaded(ChunkPosc)Z
ireturn
```

The accepted lookup, exported by Mixin with the flag on, starts with `new CallbackInfoReturnable("isBlockLoaded", true)`, calls the handler, and then `isCancelled` / `getReturnValueZ`. The original body, including `new ChunkPos`, remains the path that does not cancel.

The candidate, exported by Mixin with the flag on and then executed through world startup, is:

```
aload_0
getfield chunkProvider
instanceof LoadedChunkView
ifeq original
aload_0
getfield chunkProvider
checkcast LoadedChunkView
aload_1
aload_0
invokestatic BlockLoadedAnswer.fromView(...)Z
ireturn
original:
; the original 13 instructions, unchanged
```

There is no `CallbackInfoReturnable` in that method. The only `new ChunkPos` is in the original tail. A flag-on server reached `GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=true`, then `applied=true`, then `Done (`. The JVM accepted the rewritten class.

## Correctness

`test`, `harnessTest`, `check`, and `verifyGabbroJar` passed on the candidate sources. `differentialCheck` report `loaded-chunk-callback` passed five cases, including the new `loaded-chunk-is-block-loaded` case. That case calls `BlockLoadedAnswer.fromView` through real `TilePos.inBounds` for loaded chunks `(0,0)` and `(-1,-1)`, unloaded chunks, negative coordinates, 16-block boundaries, and out-of-bounds positions. Out-of-bounds positions do not consult the index. The same case reads the rewritten instructions: no callback allocation, no `ChunkPos` before the fast return, and the original `ChunkPos` plus `isChunkLoaded(ChunkPosc)` after it. Flag off does not select the lookup mixins. Flag on selects both.

The portable bounds case does not call `isBlockLoaded`. The live consistency probe and the saved-block case still passed on the candidate jar.

## Artifacts

| | Control | Candidate |
| --- | --- | --- |
| Role | Accepted lookup, flag on | Callback-free lookup, flag on |
| Source revision | `bd227f718b806a907bb75ac5c4d77704ef00cf52` | `c7cae66584c25d26f18de3e4beff5a486609f6ff` |
| Server JAR SHA-256 | `a9a45ce0bf5745b4336251c01cea788503e389e2c9de1e1ad0e094a1d6e98793` | `d48b492d473074c8a191b09ba6ced95d9c98dcbacaf381ccc45ca305882bb37c` |

Both matrices used the same harness process. TestKit SHA-256 `a9efaed28d1dfcaeb1c71ce5a98de712429f81dd6cb1b26296f3db16a4b240fc`. Upstream server JAR `8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106`. Babric zip `91b2d1a06d4f35fa8ae5bfeedbcd12147dd28e4879abb15c684bd3e4be7224d1`. Client JAR `389f042bfd5c02f2bb282303a679a2371e6d6d8c80c6d7afec0a9f48c749b982`. Fixture `20261212T145620273Z-3e99910e-prep`, `level.dat` SHA-256 `4c3c71b3091e6a1c79ef7296b5b9fe71c55ddf014bbe30aa0e210e06e54da2e8`. Server JVM Temurin 21.0.4 (`21.0.4+7-LTS`). Client JVM Temurin 17.0.21.1 (`17.0.21.1+2`). `gitDirty=false` at `c7cae66584c25d26f18de3e4beff5a486609f6ff`.

Launched server arguments, from `launch-arguments.txt`: `-XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics -Xms1G -Xmx1G -XX:+UseG1GC -XX:+AlwaysPreTouch -Xlog:gc*:file=gc.log:time,uptime,level,tags` and `-Dgabbro.optimization.loaded-chunk-lookup=true`. The profiled launches also set `gabbro.profile.directory`. They do not contain `StartFlightRecording`. The matrix identity field `serverJvmArguments` lists `StartFlightRecording` when `jfr=true`, because that field is `JvmFlags.manifestArguments`. The process that ran did not receive that flag. The recording is the one the console `profile` command starts with the JDK `profile` configuration.

Session manifests record the launched JAR. A candidate cell records `d48b492d…` and revision `c7cae66…`. A control cell records `a9a45ce0…` and revision `bd227f7…`. The frozen files were not rebuilt during either matrix. `gabbro.diagnostic.loaded-chunk-consistency` was unset.

## JFR

Matrix `20261216T130850712Z-4a787e51`. One pair per workload, 10 s warmup, 60 s measurement, lookup on both sides. These MSPT numbers include profile overhead and are not the unprofiled comparison. Cell A is the candidate.

| Workload | Side | Session | `CallbackInfoReturnable` samples on `isBlockLoaded` | Weight of those samples | `ChunkPos` samples on `isBlockLoaded` | Other allocation samples on `isBlockLoaded` | Execution samples on `isBlockLoaded` |
| --- | --- | --- | --- | --- | --- | --- | --- |
| connected-idle | candidate | `20261216T130850769Z-e69df849` | 0 | 0 | 0 | 0 | 6 of 422 |
| connected-idle | control | `20261216T131841926Z-10825d4e` | 107 | 38337248 | 0 | 0 | 9 of 359 |
| spawn-neighborhood | candidate | `20261216T131218554Z-dc99de04` | 0 | 0 | 0 | 0 | 1 of 427 |
| spawn-neighborhood | control | `20261216T131623253Z-2011f8e8` | 110 | 42132552 | 0 | 0 | 10 of 372 |

Every control `CallbackInfoReturnable` sample in these four files is on `World.isBlockLoaded`. The control hotspot from M2.2 is present in this shorter window. The candidate has none of those samples. Zero samples do not by themselves prove that no object was allocated. The exported method has no `new CallbackInfoReturnable` and no `new ChunkPos` on the fast path, and `fromView` has no `new` and no `Boolean.valueOf`.

The candidate walk still has 6 `CallbackInfoReturnable` samples, weight 3661832, all on `World.getChunk` from `getHeightValue` during weather update. Those injections were left in place. No new allocation type showed up on `isBlockLoaded`.

Control idle attempt 1, session `20261216T131049298Z-1362937b`, failed `stuck` while the client was still walking to the idle point (`ticks=0` on the failure line). Attempt 2 is the accepted control idle session above. The planned order was A-then-B. The accepted idle order is A-then-B. The accepted walk order for this profiled pair is A-then-B. That profiled walk is one pair and is not the unprofiled movement result below.

## Unprofiled pairs

Matrix `20261216T132204660Z-a17ebaf8`. Three pairs per workload, both A-then-B and B-then-A, fresh server JVMs, independent fixture copies, 10 s warmup, 60 s measurement, JFR off, consistency diagnostic unset, lookup on both sides. A is the candidate and B is the control, so a negative difference is a lower candidate value. These 60-second windows are not combined with the 120-second M2.2 sessions.

Three walk attempts failed `stuck` during client preparation, before a measurement line: `20261216T133600676Z-9a377307` (candidate, spawn2), `20261216T134240327Z-86ce151a` (control, spawn3), and `20261216T134341998Z-91a1ae8e` (candidate, spawn3). One continuation retried only those cells. The retries were accepted. The failed sessions were kept.

| Pair | Workload | Planned order | Accepted order | Candidate session | Control session | Candidate mean | Control mean | Difference |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| idle1 | connected-idle | A-then-B | A-then-B | `20261216T132204720Z-27c7d982` | `20261216T132357409Z-5f0c6bbf` | 3.270 | 3.413 | -0.143 |
| idle2 | connected-idle | B-then-A | B-then-A | `20261216T133408138Z-7881cc3d` | `20261216T133216866Z-dcfd53e5` | 3.207 | 3.232 | -0.025 |
| idle3 | connected-idle | A-then-B | A-then-B | `20261216T133855514Z-2bfb57da` | `20261216T134046359Z-2e3c3b3b` | 3.235 | 3.255 | -0.020 |
| spawn1 | spawn-neighborhood | B-then-A | B-then-A | `20261216T133027020Z-a22f64c6` | `20261216T132553404Z-43f48e62` | 3.640 | 3.468 | +0.172 |
| spawn2 | spawn-neighborhood | A-then-B | B-then-A | `20261216T134507260Z-531475d3` | `20261216T133701787Z-3da802f1` | 3.707 | 3.467 | +0.240 |
| spawn3 | spawn-neighborhood | B-then-A | B-then-A | `20261216T134850053Z-9cd20417` | `20261216T134658581Z-8d42834c` | 3.849 | 3.683 | +0.166 |

Spawn2's accepted order differs from the plan because the candidate's first attempt failed and the control session was already accepted.

All three accepted movement pairs ran the control before the candidate:

| Pair | Accepted chronology |
| --- | --- |
| spawn1 | Control `20261216T132553404Z-43f48e62`, then candidate `20261216T133027020Z-a22f64c6` |
| spawn2 | Control `20261216T133701787Z-3da802f1`, then candidate `20261216T134507260Z-531475d3` |
| spawn3 | Control `20261216T134658581Z-8d42834c`, then candidate `20261216T134850053Z-9cd20417` |

The specification asked for both A-then-B and B-then-A. After the failed attempts, the accepted movement chronology is control-then-candidate in every pair. The sign of the difference does not flip with order, so the table still shows candidate minus control. The order imbalance means the higher candidate means cannot be separated from whatever else changed between an earlier control JVM and a later candidate JVM. That is why +0.172 ms is not a causal regression.

Median paired mean difference: connected-idle -0.025 ms (minimum -0.143, maximum -0.020, span 0.123). Spawn-neighborhood +0.172 ms (minimum +0.166, maximum +0.240, span 0.074). Every idle pair is a slightly lower candidate mean. Every walk pair is a higher candidate mean.

Other paired medians, candidate minus control:

| Metric | connected-idle | spawn-neighborhood |
| --- | --- | --- |
| p50 | -0.012 | +0.184 |
| p95 | -0.110 | +0.284 |
| p99 | -0.165 | +0.638 |
| max | +0.071 | -1.026 |
| ticks over 50 ms | 0 | 0 |
| effective TPS | -0.001 | 0.000 |
| GC pauses | 0 | 0 |
| GC pause ms | -0.267 | +0.129 |

Effective TPS is 20.000 on every walk cell and on every candidate idle cell. Two control idle cells recorded 20.001. Idle slow ticks are 0 and 0 in every pair. Walk slow ticks are 6 and 6 in every pair. Generation calls are 0 on every accepted cell. Walk laps are 3 and 3, and deviation is 0. Recorded client distance still differs inside a pair: idle differences -0.942, -0.062, and -6.649; walk differences -5.393, -10.026, and +0.062. GC pause time moves by several milliseconds between idle cells and does not follow the mean MSPT sign.

## Recommendation

Defer production integration. The callback-free implementation stays on `feature/loaded-chunk-callback-elimination` at `c7cae66584c25d26f18de3e4beff5a486609f6ff` for a later investigation. It is not merged to `dev`.

The allocation removal itself is demonstrated by the exported method and by the JFR samples: the control recordings have 107 and 110 `CallbackInfoReturnable` samples on `World.isBlockLoaded`, and the candidate recordings have none. Connected-idle median paired MSPT difference is -0.025 ms. Spawn-neighborhood median paired MSPT difference is +0.172 ms, and every movement pair favors the control. Those figures do not establish an MSPT improvement. They also do not establish a causal MSPT regression, because every accepted movement pair executed the control before the candidate, on 60-second windows that are not the M2.2 windows.

The rewrite also adds an `IMixinConfigPlugin.preApply` bytecode transform with a locked upstream instruction shape. That is extra maintenance on the next BTA port and an extra compatibility surface for any other mixin on `World.isBlockLoaded`. The measured MSPT result does not justify taking that surface into `dev` now.

The flag on `dev` stays off by default. Issue #20 stays open for the maintainer.

## Limitations

- Samples are not object counts. The weights are the JFR sample weights, not a measured byte total.
- The profiled and unprofiled matrices are separate. The profiled means are not in the unprofiled table.
- One control idle profile and three walk attempts needed a single continuation after the client stopped making progress before the window. Those failures are preparation stalls, not measured ticks.
- Every accepted unprofiled movement pair is control-then-candidate. The planned spawn2 order was A-then-B. The accepted order is B-then-A.
- The matrix identity string for a profiled run names `StartFlightRecording`. The launched command did not.
- This result does not change the M2.2 classification of the lookup itself.
- Commit `a5d19c82c580af4da5b03ee30476c55302983845` on the experiment branch recommended retaining the rewrite. This document is the later conclusion: defer integration.
