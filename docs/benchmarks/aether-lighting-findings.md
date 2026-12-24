# Aether lighting findings

This note preserves diagnostic evidence from two manual Aether playtest sessions on 21 Dec 2026. It is not an optimization result. The sessions were not equivalent workloads. They do not establish an MSPT improvement or regression.

Sentences below are observed facts unless they are marked as an interpretation or a hypothesis.

Raw JFR recordings, world data, and the original server logs stay local. They are not repository artifacts.

## Tracking

- #36 is the lighting investigation. The candidates in this note are not approved optimizations.
- #37 is the separate comparison of the current enabled lookup against the preserved callback-free enabled lookup. The allocation counts below show that the callback remains present on this workload. They are not an MSPT result.
- #39, #40, #41, and #42 track the separate static-audit questions. They are not measurements from these sessions. The static audit is `docs/research/bta-8.0.1-performance-audit.md`.
- Comments on #18, #20, #21, #27, and #33 record how these sessions relate to those issues. Those issues keep their existing conclusions and status.

## Recording identities

The local artifacts map as follows. The mapping was checked against the server logs and the JFR identity events. SHA-256 values identify the original bytes.

| Artifact | Identity |
| --- | --- |
| Lookup-off server log | Lookup off. Start 19:50:01 UTC. `GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=false`. SHA-256 `31960083D30EBE1AD92775E133C82E7FDED51E30CA4585BB3528E6491F2F64E0` |
| Lookup-on server log | Lookup on. Start 20:17:09 UTC. `enabled=true`, then `applied=true`. SHA-256 `4B635D283518C93535183D85E20E7341EEEBA9E8C4A1ADC4D5AC21376387B977` |
| `aether-lighting.jfr` | Recording name `aether-lighting`, destination `/home/artem/aether-lighting.jfr`, pid 962042, JVM start 19:50:00.392 UTC, `loaded-chunk-lookup=false`. SHA-256 `CFDFE493E338CA4C8DF00F9A41E82AAEDE8CF25C83E8A022650530E54D27F88B` |
| `aether-lighting-optimized.jfr` | Recording name `aether-lighting-optimized`, destination `/home/artem/aether-lighting-optimized.jfr`, pid 962865, JVM start 20:17:08.017 UTC, `loaded-chunk-lookup=true`. SHA-256 `D07F685CA780F289F4287A62E0CB1F8B7D7793B53D679726DCC7FC5FB9B9C5AA` |

## Environment

Gabbro revision `79f296a9a6536d7335707d438fb09f003e6f3aa5`. The server logs do not print that revision; it is the revision stated for these playtests and matches `dev` at the time of this note.

| Item | Lookup off | Lookup on |
| --- | --- | --- |
| Server log | lookup-off server log | lookup-on server log |
| JFR file | local `aether-lighting.jfr` | local `aether-lighting-optimized.jfr` |
| JVM start | 2026-12-21 19:50:00.392 UTC, pid 962042 | 2026-12-21 20:17:08.017 UTC, pid 962865 |
| Server start | 19:50:01 UTC | 20:17:09 UTC |
| `Done (` | 19:50:12 | 20:17:21 |
| JFR window | 20:02:26 UTC, 5 m 0 s | 20:19:34 UTC, 5 m 0 s |
| Stop | 20:09:35 | 20:25:29 |
| Lookup flag | `enabled=false` | `enabled=true`, then `applied=true` |

Common environment, from the JFR JVM, OS, CPU, and memory events:

- Ubuntu 26.04.1 LTS, Linux 7.0.0-44-generic x86_64
- OpenJDK 64-Bit Server VM 25.0.5.1
- `-Xms512M -Xmx2G`
- `-Dgabbro.observability.loop=true -Dgabbro.observability.phases=true -Dgabbro.observability.periodic=true -Dgabbro.observability.reportSeconds=15`
- 6 cores, 6 hardware threads, Haswell
- 11.4 GB RAM
- Server: dedicated directory on the Polystirol alpha server
- Bind address in the playtest notes: `127.0.0.1:35574`
- Fabric Loader 0.18.4-bta.11, Minecraft 8.0.1, Gabbro 0.0.1-SNAPSHOT
- Mods included `aether 1.1.2`, `better_with_hands 1.0.3+8.0.1`, `betterbattletowers 5.0.6+8.0.1`, `betterwithbackpacks 1.2.0-8.0`, `catalyst-all 3.2.4`, `halplibe 6.2.0+8.0.1`, `ironfurnaces 2.0.1+8.0`, `redstonetweaks 2.0.0+8.0.1`, `uselessnumerical 1.1.1`
- Dimensions prepared: Overworld, Aether ID 9, Nether, Drift

This JVM is not the Temurin 21 benchmark runtime. The heap is not the 1G fixed benchmark heap. JFR was on. Observability was on. One player, `DarkProTheKun`, connected from loopback.

Inclusive JFR counts below use every recorded stack frame. `jfr print` defaults to five frames. That display limit is not recording truncation.

## Workload limitations

The two sessions differ in duration, login position, dungeon activity, generation count, reconnect behavior, and lookup flag.

| | Lookup off | Lookup on |
| --- | --- | --- |
| Login | 19:53:20 at `(290.34, 151.63, 106.97)` | 20:19:42 at `(448.36, 87.0, 220.05)` |
| Later login | 20:03:58, entity 8606, at `(69.81, 133.0, 413.52)`. The log has no disconnect line for the first connection | none |
| Dungeon placement | silver dungeon at 20:03:04, `369, 207, 428` | silver dungeon at 20:21:18, `433, 215, 700`; gold dungeon at 20:24:07, `1000, 134, 872` |
| Generation at shutdown | 1898 | 2761 |
| JFR-window `loopGenerateCount` sum | 1551 | 2738 |
| Lifetime ticks | 22291 | 8572 |

The lookup-on JFR starts about 8 seconds before login. The lookup-off JFR starts after login and covers the silver-dungeon placement.

These sessions mix ordinary terrain generation, Aether dungeon placement, Aether cloud generation, and queued light propagation. The logs record dungeon placement. They do not separately count cloud-feature invocations. JFR records `WorldFeatureAetherClouds.place` on 2 lookup-off server samples and 5 lookup-on server samples.

Lifetime `GABBRO_TICK_STATS` lines are session facts only. Count, mean, max, `over50ms`, and TPS are cumulative over every completed tick. The p50, p95, and p99 fields use the last 4096 ticks (`window=4096`).

| | Lookup off | Lookup on |
| --- | ---: | ---: |
| Count | 22291 | 8572 |
| Mean MSPT | 11.961 | 17.527 |
| p95, last 4096 ticks | 15.570 | 62.107 |
| p99, last 4096 ticks | 25.885 | 345.440 |
| Max | 8905.295 | 3344.375 |
| `over50ms` | 419 | 355 |
| TPS | 19.174 | 17.555 |

Do not compare those lifetime figures as an optimization result.

Idle periods before login had period `lightingExclusiveMs` near 1 ms. The long lighting ticks occur after player activity and dungeon placement.

The logs do not record the client mod list. Aether content ran on the server. This is not an unmodified-client check.

These slow ticks are not the twelve recurring TestKit movement ticks in the M2.2 spawn-neighborhood sessions. Those sessions recorded zero generation after readiness.

## Slow-tick phase breakdown

Lighting time is exclusive `World.updatingLighting()` time. `doTick()` calls that method in a loop until it returns false. Generation often runs in `tickSendChunks` outside `doTick()`. In both logs, `generateMs` does not appear on `GABBRO_SLOW_TICK` lines. Outer-loop generation appears as `loopGenerateMs` on `GABBRO_LONG_INTERVAL`.

Lookup off:

- Worst logged tick: `seq=15206` at 20:03:12, `activeMs=8905.295`, `lightingMs=8671.959/8671.959`, after the silver dungeon placement.
- The surrounding 15 s summary recorded `lightingExclusiveMs=10076.581` and `loopGenerateCount=36`.
- Logged slow ticks: 210.
- `Can't keep up` warnings: 16.
- Shutdown tick `seq=22291` was `activeMs=1702.598` with `saveWorldMs=1672.124/20.063` and `lightingMs=0.002/0.002`.

Lookup on:

- Worst published lighting tick: `seq=3873` at 20:20:40, `activeMs=1257.575`, `lightingMs=1149.533/1149.533`.
- After the gold dungeon placement, the 20:24:10 summary recorded `max=3344.375`, `over50ms=40`, and `lightingExclusiveMs=13161.396`. That 3344.375 ms maximum is not published in the detailed slow-tick log. No `GABBRO_SLOW_TICK` line contains `activeMs=3344.375`.
- The next published slow tick, `seq=7065`, had `intervalMs=3440.499` and `lightingMs=8.504/8.504`. That later tick is not a phase split of the unpublished maximum.
- Logged slow ticks: 164.
- `Can't keep up` warnings: 19.
- Shutdown tick `seq=8572` was `activeMs=2744.930` with `saveWorldMs=2722.552/25.175` and `lightingMs=0.002/0.002`.

JFR-window period sums from the logs:

| | Lookup off, 20:02:26–20:07:26 | Lookup on, 20:19:34–20:24:34 |
| --- | ---: | ---: |
| Logged slow ticks | 118 | 158 |
| Logged slow ticks with lighting exclusive ≥ 50 ms | 33 | 81 |
| Period `loopGenerateCount` sum | 1551 | 2738 |
| Period `lightingExclusiveMs` sum | 32228.440 | 56984.517 |
| `Can't keep up` warnings | 13 | 19 |

Interpretation: the published slow ticks after dungeon placement are lighting inside `doTick()`. Generation cost is visible on the outer loop and can lengthen tick-entry intervals without appearing as `generateMs` on the slow tick itself.

A static reading of pinned BTA 8.0.1 finds that `LightingEngineLegacy.updatingLighting()` returns after about 3 ms of drain work, and `MinecraftServer.doTick()` immediately continues draining while that method returns true. The 3 ms slice is not a per-tick lighting budget. These sessions did not count drain slices.

## JFR findings

Both recordings report `DataLoss` count 0. Sample counts are not object counts. Inclusive counts below use every recorded stack frame from the JDK Flight Recorder consumer.

The recordings themselves contain few truncated stacks: 5 lookup-off execution samples and 1 lookup-on execution sample. Maximum recorded depth is 64. Lighting samples have a minimum recorded depth of 6, so a five-frame `jfr print` display undercounts lighting callers. That display limit is not recording truncation.

| Inclusive server-thread samples | Lookup off | Lookup on |
| --- | ---: | ---: |
| Execution samples, all threads | 10197 | 13056 |
| Server-thread samples | 10125 | 12916 |
| `LightingEngineLegacy.updatingLighting` | 2951 | 5147 |
| `World.updatingLighting` | 2951 | 5150 |
| `LightingEngineLegacy`, any method | 3092 | 5361 |
| `LightingEngineLegacy$LightUpdate.performLightUpdate` | 2922 | 5089 |
| `scheduleLightingUpdate` | 467 | 808 |
| `getSavedLightValue` | 1577 | 3468 |
| `World.isBlockLoaded` | 1434 | 2245 |
| Lighting and `isBlockLoaded` on the same stack | 1329 | 2195 |
| `ChunkGenerator.generate` | 1461 | 2216 |
| `prepareChunk` | 2967 | 3788 |
| `tickSendChunks` | 2934 | 3782 |
| `MinecraftServer.doTick` | 7071 | 9051 |
| `WorldFeatureAetherClouds.place` | 2 | 5 |
| `World.getEntitiesWithinRadius` | 7 | 2 |
| `HashMap`, any method | 3829 | 312 |
| `Long2ObjectOpenHashMap` | 0 | 2911 |

Lookup-off leading leaves include `HashMap.getNode` at 2702, 786, and 234 samples on the three most common sites, `Block.updateTick` 832, and `getSavedLightValue` 331. `LightingEngineLegacy.scheduleLightingUpdate` is 270 as a leaf.

Lookup-on leading leaves are `Long2ObjectOpenHashMap.containsKey` 2305, `Block.updateTick` 827, `scheduleLightingUpdate` 703, `ChunkSection.getLightLevel` 642, and `Long2ObjectOpenHashMap.get` 575.

`provideChunk` is on 2161 lookup-off server samples and 21 lookup-on server samples. That matches the lookup mixin replacing the original provider path. It is not an MSPT comparison.

`World.updatingLighting` is on 3 more lookup-on samples than `LightingEngineLegacy.updatingLighting`. Those three samples are recorded as a count difference only.

## Allocation estimates

Opening JFR samples are set aside, as in the earlier findings notes.

Lookup off:

- `CallbackInfoReturnable` samples: 0
- `ChunkPos` samples: 29162, weight 43026044904
- `ChunkPos` samples on `isBlockLoaded`: 8144, weight 16110596376
- `LightingEngineLegacy$LightUpdate` samples: 117, weight 164619360

Lookup on:

- `CallbackInfoReturnable` samples: 17683, weight 44341216744
- Of those, 17680 contain `World.isBlockLoaded`
- Leading stack, 12275 samples: `World.isBlockLoaded` <- `World.getSavedLightValue` <- `WorldSource.getSavedLightValue` <- `LightingEngineLegacy$LightUpdate.performLightUpdate`
- Other lighting stacks include `canLoadedBlockSeeSky` and `neighborLightPropagationChanged`
- `ChunkPos` samples: 51, none on `isBlockLoaded`
- `LightingEngineLegacy$LightUpdate` samples: 261, weight 422383432

The weights are JFR sampler estimates, not measured allocated bytes. The lookup-on callback sample count, `isBlockLoaded` containment, and total sampled weight were independently confirmed.

The M2.2 flag-on TestKit windows recorded 229 and 252 `CallbackInfoReturnable` samples. The later callback matrix recorded 107 and 110 control samples. The Aether playtest lookup-on recording is a different workload and a much higher sample count. That is evidence that the callback allocation remains present under lighting and generation. It is not evidence that removing it improves MSPT.

## GC observations

| | Lookup off | Lookup on |
| --- | ---: | ---: |
| Collections | 147 | 264 |
| Young / old | 110 / 37 | 198 / 66 |
| Evacuation / humongous causes | 87 / 60 | 144 / 120 |
| Sum of pauses | 1706.736 ms | 2231.729 ms |
| Longest pause | 48.215 ms | 67.266 ms |
| `EvacuationFailed` events | 0 | 2, both at 20:21:08, gcId 152 |

The lookup-on evacuation failures report 2 objects totaling 96 bytes and 37 objects totaling 81.0 kB. GC pause totals are far smaller than the multi-second lighting ticks. These GC figures do not account for the lighting-dominated maxima.

The two recordings have different collection counts. That difference is a confounder. This note does not attribute it to workload, lookup flag, or allocation rate.

## Investigation candidates

These are diagnosis candidates from a static audit of pinned BTA 8.0.1 (`docs/research/bta-8.0.1-performance-audit.md`). They are not approved optimizations, and these sessions did not measure them. #36 tracks them.

- A visited light cell can still read all six neighbors after a saturated direct source has already determined the result.
- Merged `LightUpdate` regions can cover more cells than were requested. Requested, visited, and changed cells need separate counts.
- The 3 ms lighting drain slice is not a per-tick budget, because `doTick()` continues draining.
- Ordinary terrain generation, Aether dungeon placement, cloud generation, and queued light propagation need separate accounting.

Any later candidate must preserve both light channels, update ordering, mod hooks, gameplay semantics, and persistence.

The capped-mob radius scan (#39), NBT write buffering (#40), overlapping spawn-eligibility probes (#41), and global tile-entity scans (#42) are separate research questions. They are not part of this note.

## Proposed experiments

1. Repeat a generation and lighting workload with equivalent fixture, route, dungeon or block-update script, lookup flag, observability flags, JVM, and heap.
2. Separate ordinary terrain generation, Aether dungeon placement, cloud generation, and queued light propagation.
3. Count requested, covered, visited, and changed light cells, saturated-source neighbor reads, and drain slices per tick, in diagnostic runs only.
4. Compare current enabled lookup against the preserved callback-free enabled lookup on an equivalent workload (#37). Keep that comparison separate from this lighting investigation and from flag-off against flag-on.
5. Keep JFR diagnosis separate from unprofiled MSPT sessions. Count inclusive samples with every recorded stack frame.
6. Do not treat these two manual Aether playtest sessions as an MSPT comparison, and do not change optimization defaults from this note.

## Limitations

- One host, one player, two manual sessions, JFR on, observability on.
- The sessions are not equivalent workloads and are not independent formal repetitions.
- Java 25 and a 512M–2G heap differ from the Temurin 21 / 1G benchmark contract.
- The lookup-on maximum of 3344.375 ms is not published in the detailed slow-tick log.
- Lifetime percentiles use the last 4096 ticks. They are not percentiles of the whole session.
- Inclusive JFR counts require every recorded stack frame. A five-frame print undercounts callers.
- Allocation weights are sampler estimates.
- Unequal GC counts are a confounder.
- The client mod list is not in the server logs.
- This note does not update the M2.0, M2.1, M2.2, callback, or observability findings tables.
