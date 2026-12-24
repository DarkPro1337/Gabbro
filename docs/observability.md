# Server-loop and tick-phase observability

This is diagnostic instrumentation. It is not a server optimization, and it does not change MSPT, benchmark windows, or `GABBRO_BENCH` / `GABBRO_TICK_STATS` / `metrics.properties`.

MSPT remains the active duration of `MinecraftServer.doTick()`. A slow tick remains a completed active tick strictly longer than 50 ms. Existing `over50ms` counts only those active durations.

New collection is opt-in. Measured overhead is in [the observability findings](benchmarks/server-loop-observability-findings.md). Do not treat a default Gabbro launch as an observability session.

## Configuration

| Property | Default | Meaning |
| --- | --- | --- |
| `gabbro.observability.loop` | `false` | Measure sleep, outer-loop network, `tickSendChunks`, long tick-entry intervals, and slow-tick timestamps |
| `gabbro.observability.phases` | `false` | Time the verified chunk, save, compression, lighting, entity, world-tick, and in-tick network methods |
| `gabbro.observability.periodic` | `false` | Write `GABBRO_OBS_SUMMARY` on the report interval |
| `gabbro.observability.reportSeconds` | `60` | Interval used when periodic reporting is on. Integer seconds, 1 through 86400 |

An absent flag is false. An explicit value must be `true` or `false`. A malformed flag or report interval aborts startup. The mixin plugin reads the flags once, before it applies the optional mixins. Changing a property later does not retarget loaded classes.

The three feature flags are independent. Periodic reporting can run from the existing `doTick()` hooks without phase mixins. Phase mixins can run without periodic summaries. Loop mixins can run without phases.

The server logs the effective choice once:

```text
GABBRO_OBS_CONFIG loop=false phases=false periodic=false reportSeconds=60
```

Benchmark session manifests record the same four fields. Profile `workload.properties` records them as well. A client benchmark records requested `-D` flags in `serverProperties`.

`gabbro.diagnostic.loaded-chunk-consistency` stays a separate startup diagnostic. Do not enable it for observability or benchmarks.

## Persistent dedicated server

Normal hosting does not need a client benchmark, an armed `gabbro-bench` window, or a JFR recording.

On a dedicated Gabbro launch, add only the flags you intend to measure:

```text
-Dgabbro.observability.loop=true
-Dgabbro.observability.periodic=true
-Dgabbro.observability.reportSeconds=60
```

Add `-Dgabbro.observability.phases=true` when a slow tick or a long interval needs a phase split. Leave every observability flag off for ordinary hosting unless a diagnosis needs it. The unprofiled phases-on medians were about +0.3 to +0.5 ms mean MSPT on the tested workloads, with mixed pair signs. Those figures are not a hosting budget, and they are not zero overhead. Combined loop, phases, and periodic cost was not isolated.

The process still writes lifetime `GABBRO_TICK_STATS` at shutdown. Periodic summaries are additional.

## Existing measurement contracts

These stay unchanged:

- MSPT is monotonic time from entry to a normal return of `doTick()`.
- `GABBRO_TICK_STATS` remains the lifetime line.
- `GABBRO_BENCH` and profile `metrics.properties` keep the current window fields and meanings.
- `over50ms` counts completed active durations strictly above 50 ms. A tick of exactly 50 ms is inside budget.
- `GABBRO_CHUNK_GENERATION` still counts `ChunkGenerator.generate(II)` calls.

Do not subtract unrelated aggregate averages to invent a phase breakdown. `intervalMinusMeanMs` on `GABBRO_BENCH` remains the existing estimate, with the same last-tick limitation.

## Server loop

Pinned `MinecraftServer.run()` bytecode, after `startServer()` succeeds:

1. `NetworkListenThread.handleNetworkListenThread()`
2. Wall-clock catch-up from `System.currentTimeMillis()`, clamped to 0..2000 ms
3. If overworld players are fully asleep, one `doTick()` and the accumulator is cleared
4. Otherwise, while more than 10 ms has accumulated, subtract 10 ms, call `PlayerServer.tickSendChunks()` for every player, and call `doTick()` on every fifth step
5. `Thread.sleep(1)`

`doTick()` itself also calls `handleNetworkListenThread()`. Catch-up can run several `doTick()` calls in one loop iteration, with chunk sending between them and no sleep.

Loop metrics, when `gabbro.observability.loop=true`:

| Metric | Boundary |
| --- | --- |
| Active tick | Existing MSPT. Observability does not redefine it |
| Tick-entry interval | Monotonic gap from one `doTick()` entry to the next. The first tick has no interval. The last completed tick has no following interval |
| Sleep | Elapsed monotonic time of each `Thread.sleep` in `run()`. There are three call sites: main-loop `sleep(1)`, and two `sleep(10)` recovery loops. Requested sleep is not the measurement |
| Outer network | `handleNetworkListenThread()` while `doTick()` is not open |
| Chunk send | `PlayerServer.tickSendChunks()`, which `run()` calls outside `doTick()` |

A long interval is an entry gap strictly longer than 50 ms whose previous completed active tick was inside budget. It is logged as `GABBRO_LONG_INTERVAL`. It is not an `over50ms` event.

Unmatched samples stay unmatched. Startup sleep before the first tick is `unmatchedSleepMs`. An open tick at the next begin, or at shutdown, increments `incompleteTicks` and does not invent a duration. A missing interval is `n/a`, not zero.

## Tick phases

Phase mixins apply only when `gabbro.observability.phases=true`. Each hook is a HEAD/RETURN pair on a verified descriptor. Original control flow, exceptions, and thread ownership stay with the game. Mixin callback handlers take either no target arguments or every target argument, then `CallbackInfo` or `CallbackInfoReturnable`. A constructor `@At("HEAD")` handler is static because it runs before `super()`.

| Id | Method | Inclusive boundary |
| --- | --- | --- |
| `prepareChunk` | `ChunkProviderServer.prepareChunk(ChunkPosc, boolean)` | Load or generate, publish, and any nested populate/prepare work |
| `loadChunk` | `ChunkProviderServer.loadChunkFromFile(ChunkPosc)` | Region-file load. A miss returns null and does not generate |
| `generate` | `ChunkGenerator.generate(II)` | Same method as `GABBRO_CHUNK_GENERATION`. Region-file loads do not enter it |
| `decorate` | `ChunkGenerator.decorate(Chunk)` | Feature decoration |
| `compressPacket` | `PacketBlockRegionUpdate(int, int, int, int, int, int, World)` | Payload build and `Deflater` on the calling thread. The empty constructor used for reading is not timed |
| `saveWorld` | `World.saveWorld(boolean, ProgressListener, boolean)` | Level data when requested, then `saveChunks` |
| `saveChunks` | `ChunkProviderServer.saveChunks(boolean, ProgressListener)` | Writes chunks that `needsSaving` accepts |
| `saveChunk` | `ChunkLoaderRegion.saveChunk(World, Chunk)` | NBT write through the region stream, which deflates. Dedicated `LevelStorageServer.getChunkLoader` constructs `ChunkLoaderRegion`, not `ChunkLoaderRegionAsync` |
| `unloadSave` | `ChunkProviderServer.tick()` | Up to 100 dropped-chunk save-and-unload steps |
| `worldTick` | `WorldServer.tick()` | `World.tick()` plus the once-per-second weather packet |
| `lighting` | `World.updatingLighting()` | One lighting-engine step. `doTick()` calls this in a loop until it returns false |
| `entities` | `World.updateEntities()` | Weather effects, entities, and tile entities |
| `network` | `NetworkListenThread.handleNetworkListenThread()` | Only while `doTick()` is open, when phases are on |

`prepareChunk` can nest: decoration can call `provideChunk`, which can call `prepareChunk` again. Inclusive time is the method span. Exclusive time subtracts nested measured children. Do not add inclusive times of overlapping phases.

`tickSendChunks` often prepares, decorates, and constructs compressed chunk packets outside `doTick()`. That work can lengthen a tick-entry interval without increasing MSPT. Generation during world init is outside the tick loop.

Phase totals are kept in two buckets. Active-tick samples close while `doTick()` is open. Outer-loop samples close while it is not, including `tickSendChunks()`, world init, and shutdown saves. Tick entry accumulates the completed outer-loop bucket, then clears it. It does not discard those samples. Nested inclusive and exclusive accounting is the same in both buckets, so a child is not added twice.

Periodic summaries print active-tick fields as `generateCount` and outer-loop fields as `loopGenerateCount`, and the same pattern for the other phases. Adding the two inclusive times is not MSPT.

Autosave runs from `World.tick()` when `autosaveInterval * 20` is non-zero. Gabbro's development `server.properties` sets `autosaveInterval=0`, so idle benchmark windows do not include that periodic save. Shutdown still saves through `stopServer()`.

## Slow-tick and long-interval records

When any observability flag is on, a slow tick writes `GABBRO_SLOW_TICK` if the window log budget remains. Ordinary ticks do not log and do not allocate a record object.

```text
GABBRO_SLOW_TICK seq=42 wallMs=1730000000000 nano=123456789 activeMs=61.200 intervalMs=50.100 sleepMs=0.000 networkOuterMs=0.400 sendChunksMs=12.300 prepareChunkMs=8.000/1.500 generateMs=6.500/6.500 omitted=0
```

| Field | Meaning |
| --- | --- |
| `seq` | For `GABBRO_SLOW_TICK`, the slow tick itself. For `GABBRO_LONG_INTERVAL`, the completed tick whose following entry interval was long. Sequence starts at 1 on the first observed `doTick()` entry |
| `wallMs` | `System.currentTimeMillis()` at the observation. Use this to find the nearby server-log timestamp |
| `nano` | `System.nanoTime()` at the same observation. Use this for durations. It is not Unix time |
| `activeMs` | Active `doTick()` duration of that tick |
| `intervalMs` | Entry interval from the previous tick. `n/a` when no previous entry exists |
| `sleepMs`, `networkOuterMs`, `sendChunksMs` | Outer-loop work in the interval that ended at this tick's entry, when loop instrumentation is on |
| phase `inclusive/exclusive` | Present when phases are on. Slow ticks carry active-tick phases. Long intervals carry outer-loop phases as `loopGenerateMs` and the same `loop` prefix on the other ids. Times are milliseconds |

The store keeps 32 records and 16 log lines per diagnostic window. During the window, long intervals may emit at most 8 of those lines, so reserved publication remains for slow ticks. The window length is `reportSeconds`, including when periodic summaries are off. At window end or shutdown, unpublished stored records are flushed, slow ticks first, and remaining budget may emit stored long intervals without exceeding the 16-line budget. Then the store drains, the log budget resets, and later events can be stored and logged again. Lifetime `seen`, `omitted`, and `sampled` counts stay.

A full store omits a new long interval and increments `omitted`. A later slow tick may replace the oldest stored long-interval record; that replacement increments `sampled`. Near-budget interval jitter therefore cannot consume the whole publication budget or permanently hide slow-tick evidence. Ordinary ticks still do not allocate a record object.

When periodic summaries are off, a window that saw events writes `GABBRO_OBS_EVENTS` with period and lifetime counters, including `periodSlowLogged` and `periodLongLogged`, then drains.

## Periodic summaries

When `gabbro.observability.periodic=true`, the server writes `GABBRO_OBS_SUMMARY` after a tick whose monotonic time is at least `reportSeconds` after the period start. The first period starts at the first observed tick. Shutdown writes a final summary for the open period.

The summary uses a separate `TickStats` recorder. Count, mean, max, and `over50ms` cover every completed tick in the period. Percentiles use the last 4096 completed ticks of that period, nearest-rank `ceil(fraction * n) - 1`. TPS uses entry intervals recorded in the period. The last tick of a period can be in the duration sample and in no interval, the same limitation as lifetime TPS.

Phase fields on the summary are period sums of inclusive and exclusive times. Active-tick and outer-loop buckets stay separate. They are not a partition of MSPT. Outer-loop `sendChunks` and packet compression often sit outside `doTick()`.

Summary event counters are split the same way. `periodSlowSeen`, `periodLongOmitted`, `periodLongSampled`, `periodSlowLogged`, and `periodLongLogged` cover the open period. `lifetimeSlowSeen`, `lifetimeLongIntervals`, and `lifetimeSampled` cover the process. `incompleteTicks` remains a lifetime count. Loop totals on the summary (`sleepMs`, `sendChunksMs`) also remain lifetime.

## Timestamps, GC logs, and JFR

Durations use `System.nanoTime()`. `wallMs` is Unix epoch milliseconds at the same observation. Server log lines use the logger's local clock. JDK GC logs used by Gabbro benchmarks record JVM uptime as `[<seconds>s]`. JFR events use the recording clock.

To correlate:

1. Take `wallMs` from `GABBRO_SLOW_TICK` or `GABBRO_LONG_INTERVAL` and find the nearest server-log timestamp.
2. Convert that wall time to JVM uptime if you need the GC log: uptime is approximately wall time minus JVM start. `RuntimeMXBean` uptime is the GC clock. This conversion is approximate.
3. If a JFR recording exists, use the recording start discrepancy already logged by `profile`, then look at server-thread samples around the tick's `nano` offset from process start. Observability does not start a recording.

A JFR run is a separate measurement. Do not mix profiled and unprofiled overhead numbers.

## Measured overhead

The completed matrices are in [the observability findings](benchmarks/server-loop-observability-findings.md). They used the headless backend, 10 seconds of warmup, and 120 seconds of measurement. Effective TPS was 20.000 in every accepted session.

Unprofiled phases on minus phases off, same candidate JAR, loop and periodic off:

- Connected-idle median mean MSPT difference: +0.4775 ms
- Spawn-neighborhood median mean MSPT difference: +0.323 ms

Disabled candidate versus the pre-change baseline, flags absent:

- Connected-idle median mean MSPT difference: +0.102 ms
- Spawn-neighborhood median mean MSPT difference: +0.117 ms

Profiled phases on minus phases off, JFR on, kept separate from the unprofiled tables:

- Connected-idle median mean MSPT difference: +2.038 ms
- Spawn-neighborhood median mean MSPT difference: +2.5495 ms

Two pairs per workload are preliminary. They are not a significance test. Pair signs are mixed on the unprofiled matrices. Do not claim zero overhead, and do not mix profiled and unprofiled numbers. Combined overhead of loop, phases, and periodic reporting together was not isolated.

Disabled-path cost is still not assumed to be zero: the mixin plugin reads the new properties, the server logs `GABBRO_OBS_CONFIG`, and `doTick()` calls an inactive observability object.

## Coverage limitations

- `NetworkManager` read and write threads are not instrumented. Packet compression here is the server-thread constructor, not the write-thread `writePacket` path.
- `ChunkLoaderRegionAsync` exists in the JAR. The dedicated server storage path inspected here constructs `ChunkLoaderRegion`.
- `handleNetworkListenThread` RETURN does not run if the method throws. The next begin replaces the open sample.
- Lighting time is the sum of `updatingLighting()` steps inside `doTick()`, not a separate lighting rewrite.
- World init, the failed-start command loop, and `stopServer()` saves can run phase methods outside a tick. Those samples go to the outer-loop bucket. An open phase is recovered at the next tick begin or at shutdown.
- Combined overhead of loop, phases, and periodic reporting together was not isolated by the completed matrices.
- The playtest used an intentionally short autosave interval. That save frequency is not a normal hosting setting.
- Issue #24 still needs a runtime correlation. These records make that investigation possible. They do not explain the twelve movement ticks.

## VPS verification

The candidate `f6707b8ce7714e5785d8c88118b518cb9d25c6a6` passed `check`, `smokeTest`, `differentialCheck` (4/4), a real BTA 8.0.1 client playtest, and graceful shutdown. The playtest and matrix record is [the observability findings](benchmarks/server-loop-observability-findings.md).

To repeat the runtime checks, run these on Linux with the pinned upstream JAR, Babric zip, and published fixture. Do not treat a local Windows `harnessTest` as runtime verification.

```sh
./gradlew check
./gradlew smokeTest
./gradlew differentialCheck
```

`check` includes `ObservabilityMixinBytecodeTest`, which compares every new observability mixin to the pinned JAR: target descriptors, callback signatures, constructor `HEAD` staticness, and `require`/`expect`/`allow` counts.

`smokeTest` still starts Gabbro with observability flags absent. It also runs `runGabbroObservabilityServer`: loop, phases, and periodic on, `reportSeconds=1`, then a loopback TCP probe that writes one packet-id byte so `Packet` initializes `PacketBlockRegionUpdate` on the connection read thread. That run requires `GABBRO_OBS_CONFIG loop=true phases=true periodic=true reportSeconds=1`, `GABBRO_OBS_SUMMARY`, and a clean Mixin apply.

`differentialCheck` uses the published fixture as described in [differential testing](differential.md).

Disabled runtime check: start Gabbro with no observability properties. Confirm `GABBRO_OBS_CONFIG loop=false phases=false periodic=false reportSeconds=60`, a normal `Done (` / `stop` cycle, and unchanged `GABBRO_TICK_STATS` form.

Enabled runtime check: start with loop, phases, and periodic on, `reportSeconds=5`, bind to loopback, wait past one report interval, then `stop`. Confirm `GABBRO_OBS_SUMMARY` and that `GABBRO_TICK_STATS` still appears after `GABBRO_SHUTDOWN_COMPLETE`. Connect a BTA client, or at least complete the packet-class probe above, so `PacketBlockRegionUpdate` loads while phases are on.

Generation and saving: use a disposable world with `autosaveInterval` left at the dedicated-server default, or set a short interval. Walk or otherwise request ungenerated chunks if a client is available. Confirm `generate` counts move with `GABBRO_CHUNK_GENERATION`, and that a later save or shutdown produces `saveWorld` / `saveChunk` phase fields when phases are on.

Headless paired overhead, same candidate JAR, JFR off:

```text
backend=headless
jfr=false
warmupSeconds=10
measureSeconds=120

configuration phases-off
serverProperties=gabbro.observability.phases=false
artifact=current

configuration phases-on
serverProperties=gabbro.observability.phases=true
artifact=current
```

Use `connected-idle` and `spawn-neighborhood`, fresh JVMs, fixture copies, and alternating order. Repeat with a second matrix that keeps JFR on. A third comparison should use `artifact=explicit` for the pre-change `dev` JAR against the candidate with observability flags absent.

`clientBenchmarkMatrix` is documented in [the matrix runner](benchmarks/matrix.md). Headless runs require Linux x86_64. The completed matrices left loop and periodic off. They do not measure the combined cost of all three flags.
