# ADR 0002: Loaded-chunk lookup

Status: implemented, disabled by default. The 14 Dec 2026 unprofiled TestKit matrix in `docs/benchmarks/m2.2-findings.md` is accepted as a measured MSPT improvement for those workloads. It is not a universal BTA performance claim. The earlier profiled pair does not establish an MSPT change and stays a separate method. The flag stays off by default. The patch was not changed for that matrix. A marked block placed while the flag was on, id 51 and data 0 at (-9, 140, 48), was still present after a restart with the flag on and after a later load with the flag off.

## Context

The accepted profile `20261212T173303754Z-2ceb1429` at revision `baa9518fc435c551a80d1b5d702c2a76d25faa07` shows two costs on the server thread:

- `HashMap` tree walks inside `ChunkProviderServer.provideChunk(ChunkPosc, boolean)` and `isChunkLoaded(ChunkPosc)`.
- Repeated `ChunkPos` allocations from `World.getChunk(TilePosc)`.

That session does not show that the lookup causes every slow tick. This change does not claim a speedup.

The pinned BTA 8.0.1 server JAR (`8a148b80…`) is the authority. `ChunkProviderServer.chunkMap` is a private `Map`, constructed with `new HashMap()`. No other `net.minecraft` class file contains the field name. The class never calls `keySet`, `entrySet`, or `values`. Saves walk `chunkList`. Unload selection walks `droppedChunksSet`, which stays a `HashSet<ChunkPos>`.

`WorldServer.createChunkProvider` returns a new `ChunkProviderServer` for that world. The index is an instance field on the provider, so dimensions do not share it. `provideChunk`'s boolean is unread; a hit returns the stored chunk, and a miss calls `prepareChunk(pos, true)` or returns the empty chunk. Decoration still goes through `populate` and `ensureDecorated`.

`ChunkPos` is mutable and `final`. `hashCode` is `MathHelper.cantor(x, z)`, which is `((x + z) * (x + z + 1)) / 2 + z` in 32-bit arithmetic. `equals` matches only another `ChunkPos`. Stored keys are defensive copies. `ChunkPos(TilePosc)` converts block coordinates with an arithmetic shift of 4. `getChunkFromChunkCoords(int, int)` does not shift.

A local simulation of that hash against `HashMap`'s supplemental mix, for the 441 chunks in a view-distance-10 square, is not a server measurement:

| Set | Exact hash collisions | Tree bins | Items in those bins |
| --- | ---: | ---: | ---: |
| Spawn square, chunk x and z from -10 to 10 | 310 | 13 | 182 |
| Player square around chunk (-1, 2), radius 10 | 299 | 14 | 175 |
| Negative quadrant, x and z from -30 to -10 | 0 | 0 | 0 |
| Far positive square around chunk (2000000, 2000000) | 0 | 0 | 0 |

Exact collisions are identical `cantor` results for different coordinates. They are why the spawn-adjacent profile walks `TreeNode`. They are not the whole cost: the same square still has a few extra bucket aliases, a negative quadrant does not treeify, and `World.getChunk(TilePosc)` allocates a `ChunkPos` on a hit regardless of the hash.

The server JAR shades `it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap` with no Maven version file. `World` already uses other FastUtil types from that shade. The methods used here are `get(long)`, `put(long, V)`, `remove(long)`, `containsKey(long)`, `clear`, `size`, and `values`. Gabbro does not package FastUtil.

The mixin plugin compiles against `org.ow2.asm:asm-tree:9.8`, which is the version in the pinned Mixin POM. That dependency is `compileOnly`. It is not copied into the Gabbro JAR. The loader already supplies ASM at runtime.

## Decision

Keep `chunkMap` as the stored collection. Add one `LoadedChunkTable` per `ChunkProviderServer`, backed by the shaded `Long2ObjectOpenHashMap`. Redirect every `Map.get`, `containsKey`, `put`, `remove`, and `clear` on `chunkMap` so the table sees the same coordinates and the same chunk instance. A key that is not a `ChunkPos` still uses the original map, matching `ChunkPos.equals`. The provider implements `LoadedChunkView`, which lives outside the mixin package so the loader can reference it as an ordinary class.

`World.getChunk(TilePosc)`, `getChunkFromBlockCoords`, and `getChunkFromChunkCoords` return the indexed chunk on a hit and do not allocate a `ChunkPos`. A miss runs the original method, including load and generation. `isChunkLoaded(int, int)` and `isBlockLoaded(TilePosc)` answer from the index when the provider is the transformed server provider. `isBlockLoaded` still rejects positions outside `inBounds`.

`isBlockLoaded(TilePosc)` is not a cancellable `@Inject`. That injection constructed a `CallbackInfoReturnable` before the handler ran. The mixin plugin rewrites the method only when its instructions are still the pinned shape: `inBounds`, then `new ChunkPos(TilePosc)`, then `isChunkLoaded(ChunkPosc)`. Those original instructions stay in the method and run for a provider that is not a `LoadedChunkView`, including that provider's `ChunkPos` allocation. A provider that implements `LoadedChunkView` returns from `TilePosc.inBounds` and `LoadedChunkView.gabbro$isLoaded` after `ChunkKeys.blockToChunk`, and does not construct a callback or a `ChunkPos`. A mismatched method aborts startup. The other four lookup injections are unchanged. The measurement of that rewrite is `docs/benchmarks/loaded-chunk-callback-findings.md`. It does not replace the M2.2 result.

The stable id is `loaded-chunk-lookup`. The startup property is `gabbro.optimization.loaded-chunk-lookup`. Absent means false. The only accepted explicit values are `true` and `false`. The mixin plugin calls `select()` once and applies both optimization mixins or neither. `enabled()` returns that stored choice. A later change to the property does not retarget loaded classes, and startup logs and profile metadata read `enabled()` rather than the property.

Startup logs `GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=true|false`. The first transformed provider also logs `applied=true`. The harness rejects a Gabbro result whose requested flag, `enabled=` line, or `applied=true` line disagree, and it rejects a profile `workload.properties` whose `loadedChunkLookup` disagrees with the request. Flag-off Gabbro launches keep the previous JVM argument string. Flag-on Gabbro launches add `-Dgabbro.optimization.loaded-chunk-lookup=true`.

`gabbro.diagnostic.loaded-chunk-consistency=true` compares `chunkMap` membership and chunk identity with the index after put, remove, and clear. Lookups do not take that path. The property also runs one disposable probe: insert, drop and tick removal, reload, and `regenerateChunk` on chunk 32,32, then `unloadAllChunks` at shutdown. `benchmark`, `profileSession`, `clientBenchmark`, and `clientBenchmarkMatrix` reject the property. Leave it unset for performance sessions. Differential cases that read this probe, and the saved-block comparison, are in `docs/differential.md`.

## Rejected alternatives

Improving `ChunkPos.hashCode` would not remove the `ChunkPos` allocation, and it would change every `ChunkPos` hash, including `droppedChunksSet`. The negative-quadrant simulation also shows that Cantor pairing is not a bad hash for every loaded set.

Replacing `chunkMap`'s implementation would discard the collection the rest of the class still updates, for no save-order benefit: saves do not iterate the map. A full overwrite of `prepareChunk` or `provideChunk` would copy upstream control flow into Gabbro.

Mutable scratch keys, a thread-local `ChunkPos`, and a static cache were rejected. Scratch keys are unsafe if a caller retains them, and a static cache would cross worlds.

## Consequences

- Flag off leaves `ChunkProviderServer` and `World` untransformed.
- Flag on must stay in sync with all five map operations. ASM checks on the pinned JAR lock each method descriptor, the `chunkMap` field, and the `Map` instructions in that method.
- `droppedChunksSet` still uses `ChunkPos` hashing. This change does not alter it.
- The index is confined to the provider's thread in the same way `chunkMap` is. `ChunkProviderThreaded` is not constructed by `WorldServer`.
- No protocol, save format, or game rule changes.
- One profiled flag-off then flag-on pair is recorded in `docs/benchmarks/m2.2-findings.md`. It is not a pass/fail result. The M2.0 idle spread is not a regression gate.
- The 14 Dec 2026 TestKit matrix in that file is a separate unprofiled dataset. It is accepted for those workloads: median paired differences -0.973 ms idle and -1.044 ms movement, with every pair favoring the enabled lookup. One workstation, one player, three pairs, one fixture, and no generation after readiness bound that result. It does not attribute the gap entirely to the removed `HashMap` walk. Three pairs are not a significance test, and the flag stays off by default.
