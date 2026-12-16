# Section block read findings

This is the evaluation of removing the `ChunkSectionTilePos` allocation from `Chunk.getBlockId(Lnet/minecraft/core/world/pos/ChunkTilePosc;)I`. The control keeps loaded-chunk lookup on and section block read off. The candidate keeps lookup on and turns section block read on. Both sides use one Gabbro JAR. These windows are not part of the M2.1 or M2.2 tables.

Bytecode elimination of that allocation is demonstrated. A runtime reduction in sampled `ChunkSectionTilePos` allocations was not established, because the control profile did not reproduce the historical hotspot on the block-read path. The unprofiled idle pairs are a preliminary advantage. Movement is inconclusive. Production integration is deferred.

The experiment is preserved on `feature/section-block-read`. That branch is not merged here. The flag on that branch stays off by default. Issue #17 stays open.

| Commit | Role |
| --- | --- |
| `a56a67a49cbc0dccde03d95acbc8d31769a0c661` | Opt-in overwrite, bytecode locks, unit tests, and the differential case. |
| `ca7600145f9d53af74f558eec88b326385412ec4` | Requested section-block-read state must match the startup line before a benchmark cell is accepted. |

## Hypothesis

M2.2, after loaded-chunk lookup, recorded `ChunkSection.getBlockId` as the new CPU leaf: 391 of 1367 idle samples (28.6%) and 556 of 1336 movement samples (41.6%). `ChunkSectionTilePos` was absent from the lookup-off top allocation classes and was a leading lookup-on class: 2554 idle samples and 3528 movement samples. The movement file included one 5.88 GB sample from `Chunk.getBlockId` inside `updateBlocksAndPlayCaveSounds`. M2.2's interpretation was that this sits on the block-read path that became the leaf, and that the idle windows already differed in block-tick and movement-packet samples. The pinned method allocates `ChunkSectionTilePos` on every in-bounds `getBlockId(ChunkTilePosc)` call, so the object exists per call whether or not the sampler ranks it.

The experiment asked whether skipping that object, with lookup held on, changes block ids and then whether the sampled allocation and the unprofiled idle mean move. An MSPT change was a hypothesis.

## Strategy and upstream lock

The stable id is `section-block-read`. The property is `gabbro.optimization.section-block-read`. Absent means false. The only accepted explicit values are `true` and `false`. The mixin plugin selects it independently of `gabbro.optimization.loaded-chunk-lookup`.

`@Inject` would allocate `CallbackInfoReturnable`. A redirect of `ChunkSection.getBlockId` would leave the `NEW`. A redirect of that `NEW` must return a `ChunkSectionTilePos`, and the failure path inserts another allocation. The preApply rewrite from the callback-elimination experiment is not used.

Flag on overwrites `Chunk.getBlockId(ChunkTilePosc)` only when the pinned 14-instruction body still matches. A mismatch aborts startup. Flag off does not apply the mixin. `Chunk.getBlockID(int, int, int)`, `setBlock*`, and `World.updateBlocksAndPlayCaveSounds` stay upstream. `getBlockID(int, int, int)` still allocates a `ChunkTilePos`.

`Integer.remainderUnsigned(n, 16)` equals `n & 15` for every `int`, including negatives and both integer boundaries. The replacement uses `& 15`. The section position's second `inBounds` is true for every position produced that way.

## Bytecode

Original pinned method, from `bta.v8.0.1.server.jar` (`8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106`):

```
ALOAD 1
INVOKEINTERFACE ChunkTilePosc.inBounds()Z
IFNE 5
ICONST_0
IRETURN
ALOAD 0
ALOAD 1
INVOKEVIRTUAL Chunk.getSection(ChunkTilePosc)ChunkSection
NEW ChunkSectionTilePos
DUP
ALOAD 1
INVOKESPECIAL ChunkSectionTilePos.<init>(ChunkTilePosc)V
INVOKEVIRTUAL ChunkSection.getBlockId(ChunkSectionTilePosc)I
IRETURN
```

The applied method, logged by a flag-on server and locked by `SectionBlockReadShape.requireTransformed`, is:

```
ALOAD 0
ALOAD 1
INVOKESTATIC SectionBlockRead.blockId(Chunk, ChunkTilePosc)I
IRETURN
```

That body has no `NEW`, `valueOf`, or `CallbackInfo`. The compiled mixin class contains one `checkcast` to `Chunk` before the call. Mixin does not copy that cast into `Chunk`.

`SectionBlockRead.blockId(Chunk, ChunkTilePosc)` keeps the original order: `inBounds`, then `getSection(ChunkTilePosc)`, then `x()`, `y()`, and `z()`. The section overload reads public `blocks`, returns 0 for a null array, normalizes with `& 15`, indexes with `y * 256 + z * 16 + x`, and returns `saload` masked by `16383`. `local` is `iload`, `bipush 15`, `iand`. None of those methods contains `NEW`.

This is bytecode allocation elimination. It is not, by itself, a measured runtime allocation rate.

## Correctness

Unit tests compare `SectionBlockRead` with the untransformed `Chunk.getBlockId` on in-range positions, section boundaries, multiples of 16, negatives, `Integer.MIN_VALUE`, upper bounds, null `blocks`, air and non-air ids, and the `16383` mask. A null section throws `NullPointerException`. A section index of 20 throws the same exception class as the original method (`AssertionError` when assertions are on, `ArrayIndexOutOfBoundsException` when they are off). The remainder sweep locks `remainderUnsigned(n, 16)` against `n & 15`. Bytecode tests lock the pinned original shape, the transformed forwarder, and the reader.

`differentialCheck` report `run/differential/section-block-read-stage1` passed `loaded-chunk-coordinates`, `loaded-chunk-bounds`, `loaded-chunk-consistency`, `loaded-chunk-block-state`, and `section-block-read`. The section case ran the flag off and on, twice each, on fixture `20261212T145620273Z-3e99910e-prep`. Both configurations produced semantic SHA-256 `60abdd2af2aecb4207e5f1e3acc5f620024645180c698a6244ce9b450af38b4a`. The spawn chunk was `-1,3`. Examples that agreed: `(0,0,0)=260`, `(0,64,0)=1`, `(15,0,15)=260`, and y `256` returned 0. `getBlockID(0,64,0)` agreed with `getBlockId` at that position. The live fixture did not supply a null `blocks` array or a short above 16383. Those cases are in the unit tests. The case does not request loaded-chunk lookup.

The block-state case still passed with the same JAR. Its semantic hash was `8d11c5267f83d2109afc26c0606d4c260197bc625ff0849f88490bfed30c4035` for original BTA, Gabbro with lookup off, Gabbro with lookup on, and the lookup-on restart.

## Random ticks

`updateBlocksAndPlayCaveSounds` is unchanged. Its bytecode still contains the constant `1013904223` three times, one `getBlockId(ChunkTilePosc)`, and one `getBlockID(int, int, int)`. The unit test replays that LCG and the block-tick coordinate formula against the untransformed method and `SectionBlockRead` for one painted chunk. Starts include 0, 1, -1, `0x12345678`, `Integer.MIN_VALUE`, and `Integer.MAX_VALUE`, at `RANDOM_TICK_SPEED` 3, across 16 sections.

Full random-tick world execution was not tested. No test calls `updateBlocksAndPlayCaveSounds`. That method also clears `positionsToUpdate`, walks players, steps `caveSoundCounter`, reads `RANDOM_TICK_SPEED`, and, on the cave-sound branch, calls light lookups and `getClosestPlayer`. The LCG replay does not cover those paths.

## Dispatch and mixin compatibility

`ChunkSection` is public and not final. `getBlockId(ChunkSectionTilePosc)` is public and not final. The pinned server JAR has no subclass of `ChunkSection`. `ChunkSection$1` is an empty inner class. `EmptyChunk.getBlockId` returns 0. `DisplayChunk.getBlockId` returns a static id at one static position and 0 otherwise. The overwrite replaces `Chunk.getBlockId` only. Those overrides still run.

The original method uses `invokevirtual` for `ChunkSection.getBlockId`. The replacement reads `blocks` with `getfield` and repeats the null check, index, `saload`, and mask. A mixin that injects into `ChunkSection.getBlockId`, or that redirects the `invokevirtual` inside `Chunk.getBlockId`, does not see this path while the flag is on. A mixin that injects into `Chunk.getBlockId` can conflict with the overwrite. Every BTA port has to re-check the pinned shape. That maintenance and compatibility cost is one reason the overwrite stays off `dev`.

## Artifacts

All three matrices used revision `ca7600145f9d53af74f558eec88b326385412ec4` and Gabbro JAR SHA-256 `0fe3950b083b1dd0b2c41a6ea471115bc2a532090b494b48c269a1ae31483f79`. The `jar` task was up to date for the profiled matrix. The same hash is in the differential section-on context.

| Item | Value |
| --- | --- |
| TestKit JAR | `60cb4d69d5fda89e9355e4072aea525fab79f20dfbe013747ea5c7decf590c29` |
| Upstream server JAR | `8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106` |
| Babric zip | `91b2d1a06d4f35fa8ae5bfeedbcd12147dd28e4879abb15c684bd3e4be7224d1` |
| Client JAR | `389f042bfd5c02f2bb282303a679a2371e6d6d8c80c6d7afec0a9f48c749b982` |
| Fixture | `20261212T145620273Z-3e99910e-prep` |
| Fixture `level.dat` | `4c3c71b3091e6a1c79ef7296b5b9fe71c55ddf014bbe30aa0e210e06e54da2e8` |
| Server JVM | Temurin 21.0.4 (`openjdk version "21.0.4" 2024-07-16 LTS`) |
| Client JVM | Temurin 17.0.21.1 (`openjdk version "17.0.21.1" 2026-11-17`) |

Launched server arguments: `-XX:+UnlockDiagnosticVMOptions -XX:-UseBASE64Intrinsics -Xms1G -Xmx1G -XX:+UseG1GC -XX:+AlwaysPreTouch -Xlog:gc*:file=gc.log:time,uptime,level,tags`, plus the two optimization properties. Profiled launches also set `gabbro.profile.directory`. They do not contain `StartFlightRecording`. The matrix identity field lists `StartFlightRecording` when `jfr=true`, because that field is the manifest argument list. The process that ran did not receive that flag. The recording is the one the console `profile` command starts with the JDK `profile` configuration.

`gabbro.diagnostic.section-block-read` and `gabbro.diagnostic.loaded-chunk-consistency` were unset. Each cell used a fresh JVM and an independent fixture copy. Warmup was 10 seconds and measurement was 60 seconds. `gitDirty=true` on every matrix identity, with porcelain SHA-256 `2085e21f4756886741ffd1646b8a01c0b27ab83373b823fa8e295cf9f6dd4717`. That dirty state was untracked local files. It is not in the two published commits. `classification=not-evaluated` on every matrix.

Cell A is the candidate. A difference is candidate minus control. A negative difference is a lower candidate value. The sign does not flip with execution order.

## Unprofiled matrices

No cell failed. No retry was used. Accepted order matches the plan in both matrices.

### `20261216T161442450Z-5afe9bfc`

Accepted chronology: idle control, idle candidate, spawn-neighborhood candidate, spawn-neighborhood control.

| Session | Workload | Side | Mean | p50 | p95 | p99 | Max | Over 50 ms | TPS | GC pauses | GC ms |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `20261216T161442510Z-d1be3d63` | connected-idle | control | 3.660 | 3.561 | 4.876 | 5.629 | 6.708 | 0 | 20.000 | 4 | 7.833 |
| `20261216T161641691Z-89216365` | connected-idle | candidate | 3.306 | 3.178 | 4.340 | 4.863 | 9.165 | 0 | 20.000 | 4 | 7.641 |
| `20261216T161837249Z-79c7916d` | spawn-neighborhood | candidate | 3.942 | 3.485 | 4.960 | 7.811 | 69.818 | 6 | 20.000 | 5 | 13.381 |
| `20261216T162034272Z-fda13358` | spawn-neighborhood | control | 3.620 | 3.211 | 4.247 | 7.194 | 63.677 | 6 | 20.000 | 5 | 8.486 |

| Workload | Planned order | Accepted order | Mean | Relative to control | p50 | p95 | p99 |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: |
| connected-idle | B-then-A | B-then-A | -0.354 | -9.7% | -0.383 | -0.536 | -0.766 |
| spawn-neighborhood | A-then-B | A-then-B | +0.322 | +8.9% | +0.274 | +0.713 | +0.617 |

Idle max difference +2.457. Movement max difference +6.141. Ticks over 50 ms differ by 0. Effective TPS differs by 0. GC pause count differs by 0. Idle GC time differs by -0.192 ms. Movement GC time differs by +4.895 ms, and the max pause by +2.414 ms. Generation is 0. Idle laps are 0. Movement laps are 3 and 3, deviation 0. Client ticks are 1395/1391 idle and 1394/1388 movement. Distance differs by -4.458 idle and +8.283 movement.

Lookup was enabled and applied on every cell. Section block read was enabled and applied only on the candidate cells.

### `20261216T162635702Z-8acfed32`

Accepted chronology: idle candidate, idle control, spawn-neighborhood control, spawn-neighborhood candidate. This is the reversed order.

| Session | Workload | Side | Mean | p50 | p95 | p99 | Max | Over 50 ms | TPS | GC pauses | GC ms |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `20261216T162635760Z-11bc91f0` | connected-idle | candidate | 3.128 | 3.028 | 4.025 | 4.432 | 5.927 | 0 | 20.000 | 1 | 2.137 |
| `20261216T162825669Z-794dab0a` | connected-idle | control | 3.543 | 3.458 | 4.404 | 4.982 | 7.244 | 0 | 20.000 | 1 | 1.276 |
| `20261216T163018849Z-fa2963a8` | spawn-neighborhood | control | 3.526 | 3.117 | 4.159 | 6.136 | 70.574 | 6 | 20.000 | 5 | 8.817 |
| `20261216T163210404Z-109cb976` | spawn-neighborhood | candidate | 3.403 | 3.024 | 4.139 | 6.026 | 57.806 | 6 | 20.000 | 4 | 7.024 |

| Workload | Planned order | Accepted order | Mean | Relative to control | p50 | p95 | p99 |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: |
| connected-idle | A-then-B | A-then-B | -0.415 | -11.7% | -0.430 | -0.379 | -0.550 |
| spawn-neighborhood | B-then-A | B-then-A | -0.123 | -3.5% | -0.093 | -0.020 | -0.110 |

Idle max difference -1.317. Movement max difference -12.768. Ticks over 50 ms differ by 0. Effective TPS differs by 0. Idle GC pause count differs by 0, and GC time by +0.861 ms. Movement GC pause count differs by -1, GC time by -1.793 ms, and the max pause by -0.289 ms. Generation is 0. Idle laps are 0. Movement laps are 3 and 3, deviation 0. Client ticks are 1387/1385 idle and 1390/1384 movement. Distance differs by +2.128 idle and -6.168 movement.

The same flag states were verified: lookup on and applied on every cell, section block read applied only when enabled.

### What the two pairs show

Both idle pairs have a lower candidate mean, and the idle p50, p95, and p99 differences also favor the candidate. The first idle pair ran the control first. The second ran the candidate first, and the candidate mean was still lower, so that idle gap is not explained by "the second session was faster."

The first movement pair favors the control (+0.322 ms) and ran the candidate first. The second favors the candidate (-0.123 ms) and ran the control first. In both movement pairs the later session has the lower mean. The movement result changes sign with order.

Two pairs per workload are preliminary. They are not a significance test and they are not a proven speedup. Relative percents are the paired difference divided by that pair's control mean.

## Profiled idle pair

Matrix `20261216T164338933Z-6e36749e`. Connected-idle only. Control, then candidate. JFR on. Both cells accepted on attempt 1. No movement profile was run.

| Session | Side | Mean | p50 | p95 | p99 | Max | Over 50 ms | TPS | GC pauses | GC ms |
| --- | --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `20261216T164338992Z-2ab8ecf1` | control | 3.379 | 3.259 | 4.212 | 4.767 | 33.836 | 0 | 20.001 | 1 | 6.903 |
| `20261216T164530438Z-c4b0ba81` | candidate | 3.477 | 3.379 | 4.364 | 5.051 | 12.597 | 0 | 20.000 | 1 | 2.315 |

These means include sampling overhead. They are not combined with the unprofiled means, and they are not a revision of the unprofiled idle pairs. The paired profiled mean difference is +0.098 ms.

Recordings are JFR 2.1, one chunk, `jdk.DataLoss` 0, 16 hardware threads. Execution samples are every 10 ms, native samples every 20 ms, and allocation samples are throttled at 300/s. The throttle was not saturated. Control recording 60059 ms, start gap 89 ms, stop gap 100 ms. Candidate recording 59995 ms, start gap 85 ms, stop gap 80 ms. Server-thread execution samples: 359 (5.98/s, 292 inside `doTick`) and 361 (6.02/s, 296 inside `doTick`).

The opening allocation sample is set aside. On the control it is JFR retransform on `gabbro-profile`, not a server-thread `ChunkSectionTilePos`. On the candidate it is one `TilePos` from `Entity.isInWall`, weight 1352225232. A later control `Object[]` sample stays in that recording's weight because it is not the opening emission. Weights are sampler estimates. Sample counts are not object counts. `jdk.ObjectAllocationInNewTLAB` was not enabled.

The control has one `ChunkSectionTilePos` sample, weight 1045360. Its stack is `Chunk.setLightLevel` from legacy lighting. `Chunk.getBlockId(ChunkTilePosc)` is not on that stack, and `updateBlocksAndPlayCaveSounds` is not on it either. Server-thread samples whose stack contains the random-tick method are `TilePos` (36 samples, weight 14382920) and `ChunkTilePos` (1 sample, weight 521664). Samples whose stack contains `getBlockId(ChunkTilePosc)`: none.

The candidate has zero `ChunkSectionTilePos` samples. Its random-tick allocation samples are `TilePos` (35, weight 15286408) and `ChunkTilePos` (3, weight 1048296). `getBlockId(ChunkTilePosc)` again has no allocation samples. Classes present only on the candidate are single samples and are not on that stack.

M2.2's lookup-on idle window had 2554 `ChunkSectionTilePos` samples in 120 seconds, including samples from `getBlockId` inside the random tick. This 60-second control does not show that pattern. Zero candidate samples do not demonstrate that a reproduced hotspot disappeared. The flag-off bytecode still contains the `NEW`. Escape analysis, scalar replacement, and a different JIT compilation are possible explanations for the missing samples. They are not established causes. The one lighting sample shows that the sampler can record the class when that allocation is present.

Control execution samples that contain `updateBlocksAndPlayCaveSounds` go from `Block.updateTick` directly to that method. The stack continues to `Thread.run`, so it is not truncated. `getBlockId` has no frame on those samples. Leaf `Block.updateTick` is 120 of 359 (2.00/s). Inclusive and leaf counts for `getBlockId`, `ChunkSection.getBlockId`, and `Chunk.getSection` are 0.

On the candidate, `SectionBlockRead.blockId(Chunk, ChunkTilePosc)` is inclusive on 123 samples. The leaf under it is `Chunk.getSection(int)` on 123 samples (2.05/s). `getBlockId(ChunkTilePosc)` is inclusive on 128 and is the leaf on 5. `blockId(ChunkSection, int, int, int)` and `ChunkSection.getBlockId` have 0 samples. The random-tick method is inclusive on 149, against 137 on the control.

The sampled leaf moved from `Block.updateTick` to `Chunk.getSection(int)`, at nearly the same server-thread sample rate. That shows where the 10 ms sampler landed. It does not prove a change in call overhead or in total CPU consumption.

Startup logged lookup enabled and applied on both sessions. Section block read was `enabled=false` and was not applied on the control. It was enabled and applied on the candidate. The candidate's applied method passed the shape check that rejects `NEW`, `CallbackInfo`, `valueOf`, and `ChunkSectionTilePos`.

## Decision

Defer production integration. Leave the experiment on `feature/section-block-read` at `ca7600145f9d53af74f558eec88b326385412ec4`. Do not merge it. The benchmark check that compares the requested section-block-read flag with the startup line stays on that branch. It does not need a separate integration while the optimization remains deferred.

The overwrite removes the section-position allocation from the method body. This profile did not establish a runtime allocation reduction on the targeted path. The unprofiled idle advantage is two pairs. Movement changes sign with order. The overwrite replaces `Chunk.getBlockId(ChunkTilePosc)`, skips the virtual call to `ChunkSection.getBlockId`, and can conflict with another mixin on that method. That cost is not repaid by this screen.

The flag stays off by default on the experiment branch. `dev` does not contain the optimization. Issue #17 stays open.

## Limitations

- Two unprofiled pairs per workload are preliminary screening. They are not a significance test.
- Profiled MSPT is a separate observation. It is not mixed into the unprofiled differences.
- Samples are not object counts. A weight is not an object size. Zero samples do not prove that no object was allocated.
- The control profile did not reproduce the M2.2 `ChunkSectionTilePos` hotspot on `getBlockId`.
- Escape analysis, scalar replacement, and JIT differences were not measured.
- A change in the sampled leaf does not measure call overhead or total CPU time.
- Full `updateBlocksAndPlayCaveSounds` execution was not tested.
- The live differential did not observe a null `blocks` array or a stored id above 16383.
- Idle and movement distance still differ inside a pair. Generation was 0 on every accepted cell.
- These 60-second TestKit windows are not the 120-second M2.2 sessions.
- Local recordings, logs, and benchmark directories stay on disk. They are not in the published commits.
