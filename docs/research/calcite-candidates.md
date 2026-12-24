# Calcite as a reference for Gabbro performance work

Research note, 14 Dec 2026. No patch is proposed for implementation in this document, and none was applied. The loaded-chunk lookup (`loaded-chunk-lookup`, ADR 0002) is unchanged. No benchmark process was started.

Calcite ([ellipog/calcite](https://github.com/ellipog/calcite/), tree `24f9150b566439e64bc5509721073992f95ccfc0` on `main` at the time of this reading) is a from-scratch Minecraft Java Edition 26.4 server written in Calx. It is an architectural reference in the same sense as Paper or Lithium: useful for ideas, not a source of code, measurements, or protocol behavior for Better than Adventure! 8.0.1.

## License and what was not copied

| Item | Terms |
| --- | --- |
| Calcite sources and docs | MIT. Copyright (c) 2026 Aaen Studios. `LICENSE` and `NOTICE` at the repository root. |
| Plugin tree | MIT, `plugins/LICENSE`, called out in `NOTICE`. |
| libdeflate, Żmij | MIT, listed in `THIRD_PARTY.txt`. Calcite uses libdeflate for deflate (decision D32). |
| fdlibm | Sun Microsystems notice, via Calx `std.math` (D58, D60). |
| Wasmtime | Apache-2.0 with LLVM exceptions, shipped beside release binaries. Not relevant to Gabbro. |
| Unicode data | Unicode License v3, in named Calx files only. |

Calcite decision D4 says the server is written from scratch, with no code from other servers. D8 says not to read GPL servers. D59 allows copying only under a license compatible with MIT, with the notice kept. This note records behavior and file names. It does not copy Calx implementation into Gabbro. A later patch that adopts a non-trivial excerpt must carry Calcite's copyright and MIT notice, and must still be original integration against BTA bytecode rather than a translation of Calx.

Calcite's published timings are its own, on an i9-13900K, against Minecraft 26.3 or 26.4, Paper, and C2ME. They are not evidence about BTA. Examples that must not be reused as Gabbro targets: bot MSPT near 0.4 ms, pregeneration rates of hundreds to thousands of chunks per second, and light "1.4 to 1.6 times" vanilla. Those workloads use a different game, a different language runtime, and different thread pools. Sources: `README.md`, `bench/README.md`.

## What this reading used

Gabbro evidence is `docs/benchmarks/m2.1-findings.md`, `docs/benchmarks/m2.2-findings.md`, `docs/adr/0002-loaded-chunk-lookup.md`, and `docs/architecture/gabbro-project-plan.md` section 5. Sentences below are bytecode or profile facts unless they are marked as a hypothesis.

The pinned path `upstream/jars/bta.v8.0.1.server.jar` is not in this checkout. Bytecode was read with `javap` from `run/babric-server/server.jar`. That file is 32,396,643 bytes and SHA-256 `8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106`, which matches `upstream.lock`. It was not modified and was not copied back to `upstream/`.

## Where Calcite and BTA diverge

Calcite keeps one server thread for the world and moves generation, lighting, chunk I/O, packet encoding, compression, and saving onto other threads (`README.md`, decisions D19, D21, D33, D49). Results are recorded and replayed so one thread and many threads match (the oracle rig, `rig/README.md`). The live server still ticks the world as one region. Parallel region simulation is described as in development.

BTA 8.0.1 is a different game. The dedicated server constructs `ChunkProviderServer` and `LightingEngineLegacy` on the world, and `LevelStorageServer.getChunkLoader(Dimension)` returns a synchronous `ChunkLoaderRegion`, not `ChunkLoaderRegionAsync`. There is no chunk-status pyramid, no ticket level, and no distance manager. `World` has no last-chunk cache field. Random block ticks already use the linear congruential step `updateLCG * 3 + 1013904223` inside `World.updateBlocksAndPlayCaveSounds()V`. That step must stay as it is. Calcite's `world/random_ticks.calx` implements modern `randomTick` for dozens of 26.3 block classes. Porting it would change which blocks tick.

Gabbro's server thread still owns mutable game state. Anything below that moves work off that thread has to publish immutable results back onto it, which the project plan already requires for saving and loading.

## Candidate 1 — a small cache in front of the loaded-chunk index

### BTA methods

| Method | Descriptor |
| --- | --- |
| `World.getChunk` | `(Lnet/minecraft/core/world/pos/TilePosc;)Lnet/minecraft/core/world/chunk/Chunk;` |
| `World.getChunkFromBlockCoords` | `(II)Lnet/minecraft/core/world/chunk/Chunk;` |
| `World.getChunkFromChunkCoords` | `(II)Lnet/minecraft/core/world/chunk/Chunk;` |
| `World.isChunkLoaded` | `(II)Z` |
| `World.isBlockLoaded` | `(Lnet/minecraft/core/world/pos/TilePosc;)Z` |
| `ChunkProviderServer.provideChunk` | `(Lnet/minecraft/core/world/pos/ChunkPosc;Z)Lnet/minecraft/core/world/chunk/Chunk;` |
| `ChunkProviderServer.isChunkLoaded` | `(Lnet/minecraft/core/world/pos/ChunkPosc;)Z` |

`World.getChunk(TilePosc)` allocates a `ChunkPos` and calls `getChunk(ChunkPosc)`, which calls `ChunkProvider.provideChunk(pos, true)`. `isBlockLoaded(TilePosc)` returns false outside `inBounds`, otherwise allocates a `ChunkPos` and calls `isChunkLoaded(ChunkPosc)`. `World` fields include `chunkProvider` and no recent-chunk slot. The current Gabbro index is `LoadedChunkTable`, a `Long2ObjectOpenHashMap` beside `chunkMap`, keyed by `ChunkKeys.pack` (high 32 bits x, low 32 bits z).

### Calcite's approach

`src/world/chunk_reads.calx`, decision D1361 (CAL-525). The server thread remembers the last four chunk lookups, each with a status (`FULL`, `BIOMES`, `STRUCTURE_REFERENCES`, `STRUCTURE_STARTS`). A hit returns the remembered chunk. A miss that is allowed to load records an `UNKNOWN` ticket and waits for the distance manager. Collisions and fluid checks remember a chunk without a ticket. A path search sets the cache aside because it reads its own copies. `clearCache` drops the four slots. The cache is a fixed buffer and does not allocate after construction.

### What BTA already does

Nothing equivalent. The four-status cache and the `UNKNOWN` ticket are modern chunk-system behavior. Copying the ticket would load or retain chunks that BTA would not load, which changes gameplay and saves. The part that can be separated is a thread-confined slot that only remembers a chunk the index already returned.

### Profile evidence

Measured in M2.2, flag on, server-thread execution samples: `Long2ObjectOpenHashMap.get` or `containsKey` is the lookup leaf at 308 of 1367 idle samples (22.5%, 2.57/s) and 241 of 1336 movement samples (18.0%, 2.01/s). The HashMap tree walk it replaced was about 7.4–7.9 samples per second. MSPT means moved by 0.108 ms and 0.262 ms, inside a single manual pair that also differed in login delay, movement packets, and block-tick samples. M2.2's conclusion: high confidence that the tree walk is gone, low confidence of an MSPT effect.

Hypothesis: a one-slot cache would remove some of the remaining FastUtil probes when many reads stay in one chunk, as random ticks do after `getChunkFromChunkCoords`. Hypothesis: the MSPT change would be smaller than the tree-walk removal, which did not move the mean beyond pair noise.

### Invariants

- Same chunk object as the index, including the empty chunk on a miss that does not load.
- A miss still runs the original load and generation path.
- `put`, `remove`, and `clear` on the index invalidate or replace the slot before the next get. A slot that survives unload is a stale-chunk bug.
- One slot per provider, same thread as `chunkMap`. No static slot. Dimensions do not share it.
- `droppedChunksSet` stays a `HashSet<ChunkPos>`.
- No ticket, no status, no "keep this chunk loaded an extra tick".

### Complexity and risk

Small and medium. The cache is a few fields. The risk is missing an invalidation path. The existing redirects already see every `chunkMap` get, contains, put, remove, and clear in `ChunkProviderServer`. A slot updated only inside `LoadedChunkTable` stays next to those operations.

### Narrow switch

New id, for example `loaded-chunk-cache`, property absent meaning false. It does nothing unless `loaded-chunk-lookup` is also on. Flag off leaves `LoadedChunkTable.get` and `contains` as they are today, so the current experiment's bytecode and profile remain interpretable. Start with one slot, not four. Four slots are a later measurement if one slot is correct and the profile still shows the map on collision stacks that cross a chunk border.

### Tests and workload

- Unit: put, get, overwrite, remove of the cached key, remove of another key, clear. Identity must match the map.
- Bytecode lock stays on the current map redirects. Do not weaken it.
- On a disposable world, flag off and flag on return the same chunk object and the same block id for a fixed list of positions, including a missing chunk.
- Benchmark: the unprofiled pair already specified in M2.2 (flag on then flag off, no JFR, spawn stand, then the fenced walk). Run that pair on the unchanged lookup first. Only then add this flag as its own pair, lookup on in both JVMs, cache off then cache on. Do not treat one pair as a speedup.

## Candidate 2 — allocation-free coordinate block and section reads

### BTA methods

| Method | Descriptor | Allocation in the body |
| --- | --- | --- |
| `Chunk.getBlockId` | `(Lnet/minecraft/core/world/pos/ChunkTilePosc;)I` | `new ChunkSectionTilePos(ChunkTilePosc)`, then `ChunkSection.getBlockId` |
| `Chunk.getBlockID` | `(III)I` | `new ChunkTilePos(III)`, then `getBlockId(ChunkTilePosc)` |
| `Chunk.getSection` | `(I)Lnet/minecraft/core/world/chunk/ChunkSection;` | Array load. Asserts the index is in range. |
| `Chunk.getSection` | `(Lnet/minecraft/core/world/pos/ChunkTilePosc;)Lnet/minecraft/core/world/chunk/ChunkSection;` | Calls `ChunkTilePosc.getSectionIndex()` and `getSection(I)`. |
| `ChunkSection.getBlockId` | `(Lnet/minecraft/core/world/pos/ChunkSectionTilePosc;)I` | No allocation. `inBounds`, null `blocks` returns 0, else `blocks[makeBlockIndex] & 16383`. |
| `ChunkSection.getBlock` | `(III)I` | Allocates `ChunkSectionTilePos` and calls `getBlockId`. |
| `ChunkSection.makeBlockIndex` | `(Lnet/minecraft/core/world/pos/ChunkSectionTilePosc;)I` | `y * 16 * 16 + z * 16 + x` on the section position's components. |
| `ChunkSection.makeBlockIndex` | `(III)I` | Allocates `ChunkSectionTilePos` and calls the other overload. |
| `WorldSource.getBlockId` | `(III)I` | Default method. Allocates `TilePos` and calls `getBlockType`. |

`ChunkSection.blocks` is `short[]`. `ChunkSectionTilePos(int, int, int)` stores each component after `Integer.remainderUnsigned(component, 16)`. The `(ChunkTilePosc)` constructor forwards x, y, and z into that constructor. `Chunk.makeBlockIndex(III)I` is already the same multiply-add and does not allocate, but it is not what `getBlockId` calls.

`World.updateBlocksAndPlayCaveSounds()V` reads `GameRules.RANDOM_TICK_SPEED`, walks chunks near players, and steps `updateLCG` with `* 3 + 1013904223` before each chunk's samples. One `ChunkTilePos` and one `TilePos` are allocated before the chunk loop and reused with `set`. The cave-sound probe calls `Chunk.getBlockID(III)I`. The block tick calls `ChunkTilePos.set` and then `Chunk.getBlockId(ChunkTilePosc)I`. Both of those still allocate a section position inside `getBlockId`.

### Calcite's approach

Block reads go through the four-slot cache in `chunk_reads.calx` and then a section array. `collision.calx` can skip per-block fluid reads when a section reports no fluid (`fluid_sections`, CAL-1199). That short-circuit is modern section metadata. BTA sections have no such flag in the fields inspected (`blocks`, `data`, `lightData`, `biome`). Adding one would be a new invariant, not a port.

### What BTA already does

The array load itself does not allocate. Every public coordinate entry that random ticks and `getBlockID(III)` use allocates at least one position object first. `getSection(int)` is the allocation-free section access.

### Profile evidence

M2.1 connected-idle, inside `doTick`: leaf `Chunk.getSection` 397 of 988 samples, stacks `Chunk.getBlockId` from `updateBlocksAndPlayCaveSounds`. Inclusive, that method is on 473 of 1253 server samples (37.7%).

M2.2, after the lookup flag: the new leaf is `ChunkSection.getBlockId`, 391 of 1367 idle samples (28.6%) and 556 of 1336 movement samples (41.6%). `ChunkSectionTilePos` allocation samples: absent from the flag-off top classes; 2554 idle and 3528 movement with the flag on, including one later 5.88 GB sample from `Chunk.getBlockId` inside `updateBlocksAndPlayCaveSounds`. M2.2's interpretation is that this sits on the block-read path that became the leaf, and that the idle windows already differ in block-tick and movement-packet samples. Hypothesis, not a split: some of the new sample count is the sampler noticing this object after `ChunkPos` stopped dominating, and some is real per-read garbage. The bytecode shows the allocation is unconditional on the `getBlockId(ChunkTilePosc)` path, so the object exists per call whether or not the sampler ranks it.

### Invariants

- Same id, including 0 for out-of-bounds and for a null `blocks` array.
- Same 14-bit mask (`16383`) after the `saload`.
- Same section index as `getSectionIndex()`, by calling that method rather than re-deriving a shift.
- Same local coordinates as `Integer.remainderUnsigned(component, 16)`. A bitwise mask is a hypothesis until a test covers negative coordinates, multiples of 16, and `Integer.MIN_VALUE`.
- Do not change `updateLCG`, `RANDOM_TICK_SPEED`, which blocks receive `updateTick`, or how many samples a chunk draws.
- Do not change `setBlock` in the first patch. Those paths also allocate section positions, and they are not the profile leaf.

### Complexity and risk

Small and medium. The wrong index or a dropped mask writes the wrong id into lighting, drops, and random ticks. The method is a pure read. A mismatch is detectable without a long soak if the test covers the edges.

### Narrow switch

New id, for example `section-block-read`, independent of the chunk-index flag. Redirect or a similarly locked injection only on `Chunk.getBlockId(Lnet/minecraft/core/world/pos/ChunkTilePosc;)I`. Keep `require` / `expect` / `allow` at 1. Flag off leaves the `new ChunkSectionTilePos` in place.

### Tests and workload

- Table test, no server: for a filled `short[]` and for a null array, compare the helper with `ChunkSection.getBlockId` at in-range, out-of-range, negative, and `remainderUnsigned` boundary coordinates. This can live next to the existing bytecode test and does not need the game running.
- Disposable server: scripted reads of air, a solid block, and a block whose id uses more than a few bits, flag off and flag on.
- Random-tick regression: one chunk, fixed seed, fixed `updateLCG` start, flag off and flag on, same set of block ids after N ticks. If those differ, the read is wrong or the tick was disturbed. Do not "fix" a difference by changing the LCG.
- Benchmark: lookup flag off, this flag off then on, unprofiled, connected-idle and the fenced walk. A second pair with the lookup flag on in both JVMs asks whether the leaf samples move. JFR only after the unprofiled means exist. Opening allocation samples stay excluded under the M2.1 rule. Later large samples stay.

## Candidate 3 — Mixin callback allocations

### BTA and Gabbro methods

The callback is not a BTA allocation. Mixin inserts it when a cancellable `@Inject` runs.

| Injection | Target | Callback type |
| --- | --- | --- |
| `WorldChunkLookupMixin.gabbro$isBlockLoaded` | `World.isBlockLoaded(Lnet/minecraft/core/world/pos/TilePosc;)Z` | `CallbackInfoReturnable<Boolean>` |
| `gabbro$isChunkLoaded` | `World.isChunkLoaded(II)Z` | `CallbackInfoReturnable<Boolean>` |
| `gabbro$getChunkFromBlock`, `gabbro$getChunkFromBlockCoords`, `gabbro$getChunkFromChunkCoords` | the three `getChunk*` methods above | `CallbackInfoReturnable<Chunk>` |

`isBlockLoaded(TilePosc)` is eight instructions: `inBounds`, then `new ChunkPos(TilePosc)`, then `isChunkLoaded(ChunkPosc)`. The inject at HEAD replaces that when the provider is a `LoadedChunkView`.

### Calcite's approach

No Mixin. Not a transferable mechanism. The relevant idea is only "a hot read should not allocate a callback object".

### What BTA already does

Unmodified BTA does not allocate `CallbackInfoReturnable`. The current Gabbro patch introduces it on the flagged path.

### Profile evidence

M2.2, measured: `CallbackInfoReturnable` allocation samples are 0 with the flag off, and 229 (1.91/s) and 252 (2.10/s) with the flag on. Every stack is `World.isBlockLoaded`. Idle weight is dominated by one later 2.48 GB sample during `performSpawning`. Movement weight is 91.2 MB, 215 samples from `updateTileEntities` and 28 from spawning. `CallbackInfo`, `Boolean`, and `Long` have no allocation samples in those files. The `getChunk` injections do not appear. M2.2's hypothesis: escape analysis removed the `getChunk` callback and did not remove the `isBlockLoaded` callback. That split is not something the sampler can prove; the observation is which stacks were sampled.

CPU samples name `CallbackInfo` on 235 idle and 192 movement flag-on stacks (17.2% and 14.4%), sitting above the FastUtil leaf, not as their own leaf.

M2.2's recommendation stands: if an unprofiled movement mean still rises, this callback is the first place to look. This note does not change that order.

### Invariants

- `inBounds` is still false outside the world, before any chunk answer.
- The boolean matches `LoadedChunkTable.contains` for the same chunk coordinates.
- A provider that is not a `LoadedChunkView` keeps the original method, including its `ChunkPos`.
- Do not reintroduce a per-call `ChunkPos` in exchange for removing the callback unless a profile shows the callback is gone and the `ChunkPos` cost is acceptable. M2.2 flag-on `ChunkPos` samples are only `SpawnerMobs.performSpawning`, so the current inject is already skipping `ChunkPos` on this path.

### Complexity and risk

Small and low, if the replacement is still one method and the bytecode test locks `isBlockLoaded`. The failure mode is a boolean that disagrees with `chunkMap` after unload. The existing consistency diagnostic covers map membership, not this method's return. A direct compare belongs in the test.

An `@Overwrite` of the eight-instruction method would duplicate the bounds check. Prefer a non-allocating redirect or injector that still calls `inBounds` and the index, and lock the instruction shape so a BTA change fails at startup. Do not overwrite `getChunk` in the same change. Those callbacks were not in the allocation samples.

### Narrow switch

This is a change to the existing `loaded-chunk-lookup` mixin, not a new feature. It waits until the unprofiled reverse-order pair in M2.2 has been recorded on the unchanged patch. After that, it is its own flag-off / flag-on pair. Do not combine it with the section read or the one-slot cache.

### Tests and workload

- The current chunk-lookup bytecode test still sees one inject target on `isBlockLoaded` until the injector kind changes; update that lock in the same change and nowhere else.
- Flag on: `isBlockLoaded` for an in-bounds loaded block, an in-bounds unloaded block, and an out-of-bounds block.
- Allocation: a short JFR window, flag on, after the functional test. The question is whether `CallbackInfoReturnable` samples on `isBlockLoaded` drop, not whether MSPT drops.
- Workload: the same unprofiled connected-idle and fenced walk. MSPT is recorded and is not a pass/fail gate.

## Candidate 4 — reuse Deflater instances and temporary packet buffers

### BTA methods

| Method | Descriptor |
| --- | --- |
| `PacketBlockRegionUpdate()` | `()V` |
| `PacketBlockRegionUpdate(int,int,int,int,int,int,World)` | `(IIIIIILnet/minecraft/core/world/World;)V` |
| `World.getChunkData` | `(IIIIII)[B` |
| `PlayerServer.tickSendChunks` | `()V` |

The compressing constructor calls `World.getChunkData`, then `new Deflater(-1)`, `setInput`, `finish`, allocates `byte[]` of size `xSize * ySize * zSize * 8`, `deflate` into that array, stores the count in `chunkSize`, and `end()` in every exit including the exception path. `-1` is `Deflater.DEFAULT_COMPRESSION`. The array is stored on the packet (`chunk`). `read` allocates its own `Inflater` and output arrays. That path is the client decode side.

### Calcite's approach

`src/server/sending.calx` (D33, D143, D196). A connection queues packets in order. Small uncompressed batches are encoded on the tick thread. Anything to compress goes to a codec thread with that connection's encoder, one batch in flight per connection so order holds. A chunk packet shared by several players is compressed once. The encoder object is reused. Compression uses libdeflate (D32). Decision D306 records that Calx's level 6 is not byte-identical to Java's `Deflater`: on 2,000 vanilla chunks, Java's `Deflater` at level 6 matched vanilla's stored bytes, and Calx's level 6 was 101.3% of that size. Gabbro has to keep Java's `Deflater` if the bytes on the wire are to match BTA.

### What BTA already does

Each region packet constructs a new `Deflater` and releases it with `end()`. There is no shared encoder. The output array cannot be a process-wide scratch buffer: it is the packet's payload and lives until the write thread sends it. Reusing that array across queued packets would alias payloads. The input from `getChunkData` is local to the constructor and is the only obvious temporary buffer. Whether that array is safe to pool depends on `getChunkData` retaining it. That was not established here. The narrow reuse is the `Deflater` instance, via `reset()` instead of `end()`, still with level `-1` and the default `nowrap` of false.

### Profile evidence

M2.1 native samples on the server thread in `Deflater.deflateBytesBytes`, stacks `PacketBlockRegionUpdate.<init>` from `tickSendChunks`, and a smaller second caller `PlayerManager.tick`: idle 7, existing-chunks 51 of 73, new-chunks 65 of 90, short window 30 of 36. Those movement windows included chunk generation. `byte[]` weight lines up with this packet, NBT, and region I/O, and with G1 humongous pauses. Hypothesis from M2.1: the humongous pauses come from those arrays. Object sizes were not recorded, so the split is not measured.

M2.2 spawn-neighborhood, chunks mostly resident: 5 and 2 native `deflateBytesBytes` samples. `tickSendChunks` is on 4 and 3 Java samples. Chunk streaming is a small part of that pair. Deflater reuse would not explain M2.2 MSPT.

### Invariants

- Same compressed bytes and same `chunkSize` as a fresh `Deflater(-1)` for the same input, including an empty region and a region that does not fully consume the output array.
- `reset()` before each input. A missed `reset()` appends or emits a stale trailer.
- `end()` still runs on shutdown so the native zlib state is released. `end()` per packet prevents reuse.
- One instance per thread. The profiled constructors run on the server thread. A full caller list was not taken. If any other thread constructs this packet, it needs its own instance.
- Packet order, compression threshold, and the uncompressed `getChunkData` bytes stay as they are.
- Do not share one compressed body across players in this experiment. That is Calcite's D196 and it changes when compression runs.

### Complexity and risk

Small and medium. Byte identity is testable. A shared instance without `reset()`, or `end()` followed by reuse, is a native-state bug. The output array stays per packet, so humongous `byte[]` traffic is mostly unchanged. Hypothesis: reuse removes Deflater allocation and some native setup, and leaves the large output array as the humongous source.

### Narrow switch

New id, for example `region-packet-deflater`, default off. Only the compressing constructor. `read` stays on `Inflater` per packet until a client-side profile says otherwise. Gabbro is server-only.

### Tests and workload

- Byte compare: several input sizes, including the `* 8` buffer being larger than the compressed result, fresh `Deflater(-1)` versus reset reuse. Compare the prefix of length `chunkSize` and the count.
- Disposable server: a client crossing into an unloaded chunk still receives the chunk, and the packet bytes match a flag-off capture of the same chunk data.
- Benchmark: a movement window that actually sends chunks, not the M2.2 resident fenced walk. Name it separately. MSPT should be reported and is expected to barely move, because `tickSendChunks` is outside `doTick`. The outer-loop metric is server-thread time in `run` outside `doTick`, from an unprofiled log if one can be defined, or from JFR only as a diagnosis. Do not claim an MSPT win from this patch.

## Candidate 5 — differential testing against the original server

### What exists

The harness already runs configuration A (original BTA), B (plain Babric), and C (Gabbro) for idle startup, shutdown, and a GC cut (`docs/benchmarks/methodology.md`). MSPT exists only in C. `LoadedChunkConsistency` compares the index with `chunkMap` when its diagnostic property is set, and benchmarks reject that property. The placed-block restart in M2.1 checked one block id, operator status, and a hotbar slot. There is no probe suite that hashes block ids, light, or packet bodies against the original server.

### Calcite's approach

`rig/README.md`. The same cases run on vanilla and on Calcite. Vanilla is recorded twice: `strict-math` (`-XX:-UseLibmIntrinsic`) and default HotSpot intrinsics, because those `Math` results differ and HotSpot's intrinsics are GPL (D59, D60). Goldens are hashed. Cases that do not repeat are quarantined. Deliberate differences are listed. A session can be replayed on one thread and on many. That rig is a multi-year rewrite oracle for Minecraft 26.3. It is not a template Gabbro can implement as one patch, and its cases are the wrong game.

The transferable rules are: compare against the original server, hash outputs, run a case twice so leftover state is visible, and do not score a case that does not repeat. Gabbro's smoke JVM already uses `-XX:-UseBASE64Intrinsics`. Math-intrinsic drift matters if a later test hashes noise or lighting that calls `Math`. It does not matter for integer block ids.

### What BTA already does

The original server is configuration A. It has no hooks, so an in-process "call original then call patched" compare only works inside Gabbro, flag off versus flag on, or by running two processes on two copies of one fixture. Two processes diverge as soon as a player moves differently. The sound differential for these patches is integer block ids, chunk identity, and packet bytes, not a worldgen golden.

### Profile evidence

M2.1 and M2.2 are one manual pair each. M2.2 states that the pair cannot separate a few tenths of a millisecond from ordinary variation. That is the measured reason a differential behavior check has to travel with each flag. It is not itself a performance result.

### Narrow switch

No optimization flag. A small test-only probe, off in `benchmark` and `profileSession`:

- Flag off versus flag on in one Gabbro process, for the methods a patch replaces: chunk identity, `isBlockLoaded`, block id, and, for the Deflater flag, compressed bytes of one known `getChunkData` result.
- Against configuration A, only what does not require Gabbro hooks: a disposable world saved by A and by C with the flag off should still load, which smoke and the placed-block check already approach. Do not hash entire region files until the comparison ignores timestamps and other fields that differ across runs. That filter was not designed here.
- Do not vendor Calcite cases, goldens, or the vanilla adapter.

### Complexity and risk

Medium and low for the in-process integer compares. High if it grows into a worldgen oracle. Region-file hashes that include entity NBT or save times will fail for reasons that are not the patch.

### Tests and workload

The probe is the test. It runs in `check` only for the pure helpers (index math, Deflater bytes, cache slot). Server compares stay on the disposable harness, not on a developer world. Each optimization pair in this note records the probe result next to MSPT and does not substitute one for the other. The shared rules and the first loaded-chunk cases are now in `docs/differential.md`.

## Candidate 6 — chunk packet compression and serialization off the server thread

### BTA methods

`PlayerServer.tickSendChunks()V` runs from `MinecraftServer.run`, outside `doTick`, and constructs `PacketBlockRegionUpdate`, which compresses on the calling thread before the packet is queued. `NetworkManager` has synchronized `incoming`, `outgoing`, and `outgoingSlow` lists. M2.1 did not find `NetworkManager.remove(0)` in the samples. The write thread is separate and already performs the socket write.

### Calcite's approach

`sending.calx`: codec threads encode and compress, one batch per connection at a time, results handed back in order. Chunk I/O and generation are separate (`chunk_jobs.calx`). The tick thread does not wait for compression except where a flush is explicitly synchronous.

### What BTA already does

Compression is inline in the constructor. Moving it off the server thread means the constructor must stop compressing, the packet must carry immutable uncompressed bytes or a snapshot, a worker must produce the compressed body, and the server thread must enqueue the packet only when that body is ready, without reordering against chat and entity packets for that player. `getChunkData` reads the live world. That read has to happen on the server thread. Only the subsequent `Deflater` work is a candidate to move.

### Profile evidence

The Deflater samples in candidate 4 are this cost. They sit outside `doTick`. M2.2's resident walk barely hits them. M2.1's generation windows hit them hard, and those windows also spend server-thread samples in `ImprovedPerlinNoise`, cave generation, and `recalcHeightmapAndLightmap` under `tickSendChunks`. Hypothesis: on a generating walk, noise and decoration dominate compression. An off-thread deflate would not remove that.

### Invariants

- Packet order per connection, including packets queued while a batch is away.
- The compressed body matches inline `Deflater(-1)` for the snapshot that was taken.
- The snapshot is immutable. The worker must not read `Chunk` or `World`.
- Backpressure when the queue is bounded. A dropped chunk packet is a client hole.
- No change to view distance, send rate, or which chunks are chosen.

### Complexity and risk

Large and high. This is a protocol-ordering change. It is not one of the three experiments below. Candidate 4 is the piece that can land first and makes the byte comparison this work would need.

### Tests and workload

Not specified as a patch. If it is ever approved: two connections, chunk packets interleaved with chat, a stall of the worker, and a disconnect during an in-flight batch. Workload: the generating walk from M2.1, named as its own scenario, plus a resident walk that should show almost no difference.

## Candidate 7 — collision and fluid-query allocations

### BTA methods

| Method | Descriptor | What the body allocates |
| --- | --- | --- |
| `BlockLogic.getCollisionAABB` | `(Lnet/minecraft/core/world/WorldSource;Lnet/minecraft/core/world/pos/TilePosc;)Lorg/joml/primitives/AABBdc;` | `new AABBd`, then `translate` into it |
| `BlockLogic.getCollisionAABBs` | `(Lnet/minecraft/core/world/World;Lnet/minecraft/core/world/pos/TilePosc;Lorg/joml/primitives/AABBdc;Ljava/util/List;)V` | Calls `getCollisionAABB` and, on intersection, stores that box |
| `World.getCubes` | `(Lnet/minecraft/core/entity/Entity;Lorg/joml/primitives/AABBdc;)Ljava/util/List;` | Clears `collidingBoundingBoxes`, allocates one `TilePos` for the entity |
| `World.workingBox` | field `Lorg/joml/primitives/AABBd;` | A scratch box already exists on `World`. It is not what `getCollisionAABB` returns. |
| `BlockLogicFluid.getCollisionAABB` | same descriptor as `BlockLogic` | Present as an override. Body not expanded here. |
| `BlockLogicFluid.getRenderedDepth` | `(Lnet/minecraft/core/world/WorldSource;Lnet/minecraft/core/world/pos/TilePosc;)I` | No `new`. Calls `getBlockMaterial` and `getBlockData`. |
| `BlockLogicFluid.getFlow` | `(Lnet/minecraft/core/world/WorldSource;Lnet/minecraft/core/world/pos/TilePosc;)Lorg/joml/Vector3dc;` | `new Vector3d` and `new TilePos`. The `TilePos` is then `set` for neighbor reads. |

`getCollisionAABBs` keeps the translated box in the caller's list. A single scratch `AABBd` would alias every entry. M2.1 already states that. `World.workingBox` does not remove this constraint.

Neighbor fluid reads call `getBlockMaterial(TilePosc)`, which goes through chunk lookup. With the lookup flag on, that `ChunkPos` is skipped on a hit. The `Vector3d` from `getFlow` remains.

### Calcite's approach

`collision.calx` walks blocks with precomputed shape tables and flag bits (`FLUID`, `LARGE_COLLISION`, full-cube). Overlap tests use values, not a heap box per block. Section fluid flags skip empty sections. The shapes include shulker lids, bamboo offsets, dripstone, and powder snow. Those blocks and flags are modern. They are not a BTA collision model. Using the tables would change which voxels collide.

### What BTA already does

Per-query `AABBd` allocation, a world-level list that retains the boxes, and a per-flow `Vector3d`. No section fluid flag.

### Profile evidence

M2.1: `AABBd` from `getCollisionAABB` is the other repeated allocation beside `ChunkPos`. Remaining idle weight about 0.92 GB after the opening sample. Few CPU samples. M2.1 ranks it below the chunk map and says the chat window's multi-gigabyte figure is one sample.

M2.2: `AABBd` sample counts stay in one band across both flags: 2602, 2617, 2512, 2368. The lookup patch did not remove them. That is evidence the boxes are real and independent of `ChunkPos`. It is also evidence they are not the leaf that moved. Hypothesis: eliminating them reduces young-generation garbage and does not move MSPT by a visible amount on these windows.

Fluid: M2.1's heaviest existing-chunks stack into `getChunk` is `World.isMaterialInBB` from `Entity.isInLava` on a pig, and on new-chunks `BlockLogicFluid.getRenderedDepth` and `getFlow`. Those stacks are why the chunk index mattered. They are not a separate CPU leaf in M2.2 once the tree walk is gone.

### Invariants

- The list `getCubes` returns must hold distinct box objects for the whole query. Callers read them after the scan.
- Intersection results must match, including boxes that only touch at an edge if the current `intersectsAABB` counts them.
- `getFlow` must return the same vector components. A thread-confined scratch `Vector3d` is only safe if every caller copies the components before the next `getFlow`. `onEntityInside` adds the vector into the entity's velocity immediately in the bytecode that was inspected. Other callers were not all listed. A scratch vector is unsafe until those callers are enumerated.
- Do not skip neighbor reads. BTA has no section fluid occupancy bit. Inventing one is a behavior change unless it is proven equivalent, including flowing fluids that occupy one block of a section.

### Complexity and risk

Medium and high for collision boxes, because the list retains them. Medium and medium for `getFlow`'s `Vector3d`, and only after a caller audit. Not one of the three experiments. A later, smaller experiment is a per-query list of reused boxes whose lifetime ends when `getCubes` returns, which requires proving no caller retains the list's contents. That proof is not in the profiles.

### Tests and workload

If it is approved later: for a fixed entity box and a fixed set of blocks (full cube, stairs or slab if they override `getCollisionAABB`, air, water, lava), flag off and flag on produce the same min/max sequence. Benchmark is connected-idle, where M2.1 saw the allocation, with the lookup flag held constant. Success is an `AABBd` sample-count drop, not an MSPT drop.

## Candidate 8 — chunk I/O, lighting, and worldgen

### BTA methods

| Method | Descriptor |
| --- | --- |
| `LevelStorageServer.getChunkLoader` | `(Lnet/minecraft/core/world/Dimension;)Lnet/minecraft/core/world/chunk/ChunkLoader;` |
| `ChunkLoaderRegion.loadChunk` | `(Lnet/minecraft/core/world/World;II)Lnet/minecraft/core/world/chunk/Chunk;` |
| `ChunkLoaderRegion.saveChunk` | `(Lnet/minecraft/core/world/World;Lnet/minecraft/core/world/chunk/Chunk;)V` |
| `ChunkLoaderRegionAsync.saveChunk` | same interface |
| `LightingEngine.updatingLighting` | `()Z` |
| `LightingEngine.pendingUpdates` | `()I` |
| `LightingEngine.scheduleLightingUpdate` | `(Lnet/minecraft/core/enums/LightLayer;IIIIII)V` |
| `LightingEngineLegacy` | implements the interface. World construction executes `new LightingEngineLegacy`. |
| `ChunkGenerator.generate` | `(II)Lnet/minecraft/core/world/chunk/Chunk;` |
| `ChunkGenerator.decorate` | `(Lnet/minecraft/core/world/chunk/Chunk;)V` |
| `ChunkGenerator.doBlockGeneration` | `(Lnet/minecraft/core/world/chunk/Chunk;)Lnet/minecraft/core/world/generate/chunk/ChunkGeneratorResult;` |

`getChunkLoader` on the dedicated-server storage constructs `ChunkLoaderRegion` directly. `ChunkLoaderRegionAsync` exists and queues live `Chunk` and `World` references under a lock, with a static `chunksToSave` queue. The project plan already says not to build async saving on those live references. This reading did not re-disassemble `LightingEngineLegacy.updatingLighting`. The plan's audit says an emergency path discards the first 500,000 updates when the queue exceeds 1,000,000. That sentence stays an audit note until the method body is checked again. It is not a reason to replace the engine.

### Calcite's approach

`src/server/chunk_jobs.calx` (CAL-65, D251, D258): one I/O thread reads region files, workers inflate and decode NBT, a generator thread runs terrain and decoration as a pure function of seed and neighbors, and savers encode snapshots the I/O thread writes. `src/server/light_service.calx` (CAL-98, D264): a light thread takes ordered asks, initializes and lights chunks in steps (`LIGHT_STEP` 64), and returns light data for packets and saves. `src/server/saving.calx` (CAL-62): the tick thread hands snapshots to a saver, which writes in order. A chunk is not treated as saved before the write. Replays see the same bytes the I/O thread saw.

`src/server/profiler.calx` (CAL-1546) is a separate idea: a fixed ring of tick times and phase breakdowns with no allocation on the hot path. Gabbro already times whole `doTick` calls. Phase splits would explain the M2.1 tails, which are not pinned to a stack. They are not a speedup. They are also not required before the three experiments below, which have named methods.

### What BTA already does

Synchronous region load and save on the caller's thread. Lighting updates on the server thread through `LightingEngineLegacy`. Generation inside `ChunkGenerator.generate`, called from chunk preparation, which M2.1 sees on the server thread under `tickSendChunks`, outside `doTick`.

### Profile evidence

M2.1 existing-chunks and new-chunks: `tickSendChunks` 22.5% and the outside-`doTick` share 37.2%, with generator leaves (`ImprovedPerlinNoise`, `ChunkGeneratorResult.getBlock`, caves, ores, `recalcHeightmapAndLightmap`). Humongous GC and evacuation failures cluster on those windows. The inside-`doTick` tail grows at the same time and is not identified as generation, because generation is outside `doTick`. M2.2 windows log `ChunkGenerator.generate` count 0. They do not measure this pipeline.

### Invariants

The project plan's saving pipeline is the constraint: snapshot, bounded queue, revision check, no ack before a successful write, server thread publishes the chunk. Seed, decoration order, and lighting results stay identical. Parallel generation is deferred in the plan and stays deferred. No tick-rate change, no world-format change.

### Complexity and risk

Large and high. Calcite's pipeline depends on chunk statuses, tickets, and a replay log that BTA does not have. Implementing it as a port would rewrite loading. The justified Gabbro work, when a generating profile still shows I/O or light after the small experiments, is the plan's snapshot save, not Calcite's light service.

### Tests and workload

Not a current experiment. Acceptance if it is later approved: a fixture saved by the original server, loaded and saved by Gabbro, reloaded by the original server, with the same block ids in a declared region. Light must match on a placed-torch case. Generation must match the original server for one seed and one chunk, single-threaded, before any worker pool exists. Benchmark: the M2.1 generating walk, under its own name, three fresh JVMs, not compared with M2.2's resident walk.

## What not to take from the other Calcite files

`world/random_ticks.calx` documents modern random ticks and the same LCG constant BTA already uses. The block behaviors (amethyst, sculk, eyeblossom, powder snow, and the rest of that file) are not BTA rules. No change to `RANDOM_TICK_SPEED` or to how many positions a chunk samples.

`bench/README.md` bot scenario (100 bots, flat world, view 10, 45 seconds, median of 5) is a Calcite regression gauge. Gabbro's contract remains `docs/benchmarks/methodology.md`: patch off versus patch on, same JVM, same fixture, MSPT from `doTick` only. Calcite's 5% flag is not a Gabbro gate.

`rig/README.md` is the model for candidate 5's rules and not for its scope.

## Backlog

Ordered for Gabbro, not for Calcite's roadmap. Complexity is the size of a first flagged patch. Risk is behavior and protocol risk, not the chance of a disappointing timing.

| Order | Id to reserve | Evidence in Gabbro | MSPT expectation | Complexity | Risk |
| --- | --- | --- | --- | --- | --- |
| 0 | none, measurement only | M2.2 already asks for it | Separates pair noise from the current lookup | A session, not a patch | Low |
| 1 | change inside `loaded-chunk-lookup` | `CallbackInfoReturnable` only on `isBlockLoaded`, flag on | Unknown. The reason to do it is the allocation the patch added | Small | Low |
| 2 | `section-block-read` | `ChunkSection.getBlockId` leaf; `ChunkSectionTilePos` samples; bytecode allocates per `getBlockId` | Hypothesis: small. The leaf `saload` remains | Small | Medium |
| 3 | `loaded-chunk-cache` | FastUtil leaf at about 2 samples/s after the tree walk | Hypothesis: smaller than the tree-walk removal, which did not move the mean | Small | Medium |
| 4 | `region-packet-deflater` | M2.1 Deflater native samples when chunks are sent | Little inside `doTick`. Outer loop only | Small | Medium |
| 5 | in-process differential probe | The manual pairs cannot resolve 0.1 ms | None. It guards the rows above | Medium | Low |
| 6 | collision box lifetime, then `getFlow` vector | Stable `AABBd` counts. Boxes are stored in the list | Hypothesis: allocation only | Medium | High until callers are listed |
| 7 | off-thread region compression | Same Deflater samples, plus ordering constraints | Not the `doTick` tail | Large | High |
| 8 | snapshot chunk save, then light, then generation | M2.1 generating windows. M2.2 does not contain them | Outside `doTick` for generation | Large | High |

Row 0 is the unprofiled pair in `docs/benchmarks/m2.2-findings.md`: new session, new fixture copy, lookup on then lookup off, no `profile`, no consistency diagnostic, stand, then the same fenced loop. Do not start rows 1–3 until that pair is recorded, and do not put more than one row into one JVM pair.

## The three experiments

These are the smallest code changes with a measured Gabbro cost behind them. Each is one flag, default off, and none of them is a reason to edit the current lookup until row 0 exists.

1. **`isBlockLoaded` callback.** After row 0, replace the cancellable inject that allocates `CallbackInfoReturnable` on `World.isBlockLoaded(Lnet/minecraft/core/world/pos/TilePosc;)Z`. Keep the bounds check and the index answer. This is the only cost the M2.2 pair shows the current patch adding. Outcome to record: those allocation samples, and the unprofiled MSPT pair. A lower mean on one pair is not a speedup claim.

2. **`section-block-read`.** Redirect `Chunk.getBlockId(Lnet/minecraft/core/world/pos/ChunkTilePosc;)I` to the existing `getSection(int)` and a `short` load, using `getSectionIndex()`, `Integer.remainderUnsigned(..., 16)`, and the mask `16383`. Independent of the lookup flag. Outcome to record: block ids versus the original method, then `ChunkSectionTilePos` samples, then unprofiled MSPT. The CPU leaf moving off `getBlockId` is the profile question. An MSPT change is a hypothesis.

3. **`loaded-chunk-cache`.** One slot inside `LoadedChunkTable`, invalidated on put, remove, and clear, active only when a new flag is on and the lookup flag is already on. No tickets and no second slot until the first is measured. Outcome to record: chunk identity versus the map, then FastUtil sample rate, then unprofiled MSPT. Given row 0's predecessor did not move MSPT when it removed a larger leaf, a mean change here is a hypothesis until more than one pair agrees.

Deflater reuse is the next small patch when the workload is chunk send, not the resident fenced walk. Collision boxes, off-thread compression, and the I/O and light pipelines wait on a profile that still shows them after these three, and on the invariants above. Calcite's timings are not the acceptance numbers for any row.
