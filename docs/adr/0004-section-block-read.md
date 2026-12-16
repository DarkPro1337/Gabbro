# ADR 0004: Section block reads

Status: implemented, disabled by default. Correctness is covered by unit tests, bytecode locks, and the `section-block-read` differential case. This change has no performance measurement. Removing the section-position allocation is not an MSPT result.

## Context

`Chunk.getBlockId(ChunkTilePosc)` is the block id read used by random block ticks. The pinned BTA 8.0.1 method, descriptor `(Lnet/minecraft/core/world/pos/ChunkTilePosc;)I`, is:

```
ALOAD 1
INVOKEINTERFACE net/minecraft/core/world/pos/ChunkTilePosc.inBounds()Z
IFNE 5
ICONST_0
IRETURN
ALOAD 0
ALOAD 1
INVOKEVIRTUAL net/minecraft/core/world/chunk/Chunk.getSection(Lnet/minecraft/core/world/pos/ChunkTilePosc;)Lnet/minecraft/core/world/chunk/ChunkSection;
NEW net/minecraft/core/world/pos/ChunkSectionTilePos
DUP
ALOAD 1
INVOKESPECIAL net/minecraft/core/world/pos/ChunkSectionTilePos.<init>(Lnet/minecraft/core/world/pos/ChunkTilePosc;)V
INVOKEVIRTUAL net/minecraft/core/world/chunk/ChunkSection.getBlockId(Lnet/minecraft/core/world/pos/ChunkSectionTilePosc;)I
IRETURN
```

`inBounds` is false for x or z outside `[0, 16)` or y outside `[0, 256)`, and the method returns 0. Otherwise it calls `getSection(ChunkTilePosc)`, which calls `getSectionIndex()` and then `getSection(int)`. That index is signed `y / 16`. With assertions enabled, an index outside `[0, 16)` throws `AssertionError`. With assertions disabled, the array load throws `ArrayIndexOutOfBoundsException`. A null section throws `NullPointerException` on the following `invokevirtual`.

`ChunkSectionTilePos(ChunkTilePosc)` reads `x()`, `y()`, and `z()`, then `ChunkSectionTilePos(int, int, int)` calls `Integer.remainderUnsigned(component, 16)` for each. `ChunkSection.getBlockId(ChunkSectionTilePosc)` checks `inBounds` again, returns 0 when `blocks` is null, and otherwise returns `blocks[y * 256 + z * 16 + x] & 16383`. The load is `saload`, so the mask is what keeps a negative short in `0..16383`.

`Integer.remainderUnsigned(n, 16)` is the low four bits of `n` for every `int`, including negatives and both integer boundaries. `n & 15` is that value and does not allocate. The second `inBounds` is redundant after that normalization: each component is in `0..15`.

`Chunk.getBlockID(int, int, int)` still allocates a `ChunkTilePos` and calls `getBlockId`. This change does not remove that allocation. `World.updateBlocksAndPlayCaveSounds` is not edited. Its LCG step `updateLCG * 3 + 1013904223` still occurs three times, and the block-tick loop still calls `getBlockId(ChunkTilePosc)`.

An `@Inject` would allocate `CallbackInfoReturnable`. A redirect of `ChunkSection.getBlockId` would leave the `NEW`. A redirect of that `NEW` must return a `ChunkSectionTilePos`, and the failure path inserts another allocation. The experimental preApply rewrite from the callback-elimination branch is not used.

## Decision

The stable id is `section-block-read`. The startup property is `gabbro.optimization.section-block-read`. Absent means false. The only accepted explicit values are `true` and `false`. The mixin plugin selects it independently of `gabbro.optimization.loaded-chunk-lookup`.

Flag off does not apply `ChunkSectionBlockReadMixin`. Flag on overwrites `Chunk.getBlockId(ChunkTilePosc)` only when the pinned instruction list above still matches. The replacement is one call to `SectionBlockRead.blockId(Chunk, ChunkTilePosc)`. That method keeps the original order: `inBounds`, then `getSection(ChunkTilePosc)`, then `x`, `y`, and `z`. It reads `ChunkSection.blocks`, returns 0 for a null array, and masks the short with `16383`. Local coordinates use `& 15`. The index is `y * 256 + z * 16 + x`.

Startup logs `GABBRO_OPTIMIZATION id=section-block-read enabled=true|false`. The first applied overwrite also logs `applied=true`. The diagnostic `gabbro.diagnostic.section-block-read` logs the overwritten method and one spawn-chunk read. `benchmark`, `profileSession`, `clientBenchmark`, and `clientBenchmarkMatrix` reject that diagnostic. Leave it unset for performance sessions.

## Rejected alternatives

Keeping `Integer.remainderUnsigned` would preserve the call but not the result. The two expressions match for divisor 16, and the tests lock that match.

A constructor redirect or an inject would still allocate. Copying the callback-elimination ASM rewrite would replace a method the mixin overwrite already replaces, with a wider maintenance surface.

## Bytecode

`SectionBlockRead.blockId(Chunk, ChunkTilePosc)`:

```
ALOAD 1
INVOKEINTERFACE ChunkTilePosc.inBounds()Z
IFNE 5
ICONST_0
IRETURN
ALOAD 0
ALOAD 1
INVOKEVIRTUAL Chunk.getSection(ChunkTilePosc)ChunkSection
ASTORE 2
ALOAD 2
ALOAD 1
INVOKEINTERFACE ChunkTilePosc.x()I
ALOAD 1
INVOKEINTERFACE ChunkTilePosc.y()I
ALOAD 1
INVOKEINTERFACE ChunkTilePosc.z()I
INVOKESTATIC SectionBlockRead.blockId(ChunkSection, int, int, int)I
IRETURN
```

`SectionBlockRead.blockId(ChunkSection, int, int, int)` loads `blocks`, returns 0 when that array is null, calls `local` on x, then y, then z, calls `index`, then `saload` and `iand 16383`. `local` is `iload`, `bipush 15`, `iand`. `index` is `y * 16 * 16 + z * 16 + x`. None of these methods contains `NEW`, `valueOf`, or `CallbackInfo`.

The compiled mixin class contains one `checkcast` to `Chunk` before that call. Mixin does not copy the cast into `Chunk`. The applied method, logged by the flag-on server, is:

```
ALOAD 0
ALOAD 1
INVOKESTATIC org/gabbromc/gabbro/chunk/SectionBlockRead.blockId(Lnet/minecraft/core/world/chunk/Chunk;Lnet/minecraft/core/world/pos/ChunkTilePosc;)I
IRETURN
```

That body has no `NEW`, `valueOf`, or `CallbackInfo`.

## Dispatch

`ChunkSection` is public and not final. `getBlockId(ChunkSectionTilePosc)` is public and not final. `blocks` is a public `short[]`. The pinned server JAR has no subclass of `ChunkSection`. `ChunkSection$1` is an empty inner class, not a section implementation.

The original `Chunk.getBlockId` uses `invokevirtual` for `ChunkSection.getBlockId`. The overwrite does not. It reads `blocks` with `getfield` and repeats that method's null check, index, `saload`, and `16383` mask. The section position's `inBounds` is true for every `ChunkSectionTilePos` produced from an in-bounds chunk position, because `remainderUnsigned(n, 16)` is `n & 15`. The original calls `x()`, `y()`, and `z()` once on the chunk position, inside the constructor, and later calls the same names on the new section position. Those later calls read the stored fields. The replacement calls `x()`, `y()`, and `z()` once on the chunk position, after `getSection`, and does not call them again.

`Chunk.getBlockId` is not final. `EmptyChunk.getBlockId` returns 0. `DisplayChunk.getBlockId` returns `displayBlockId` at one static position and 0 otherwise. `@Overwrite` replaces the method on `Chunk`. A call on `EmptyChunk` or `DisplayChunk` still enters those overrides. The pinned JAR has no other `Chunk` subclass that overrides this method.

A mixin that injects into `ChunkSection.getBlockId`, or that redirects the `invokevirtual` inside `Chunk.getBlockId`, does not see this path while the flag is on. A mixin that injects into `Chunk.getBlockId` can conflict with the overwrite. That is a compatibility limitation of the overwrite. It is not a difference among the section implementations in the pinned JAR.

## Random ticks

`updateBlocksAndPlayCaveSounds` is unchanged. Its bytecode still steps the LCG with `1013904223`, calls `getBlockID(int, int, int)` for the cave-sound sample, and calls `getBlockId(ChunkTilePosc)` for the block-tick sample. The unit test replays that LCG and the block-tick coordinates against the untransformed method and `SectionBlockRead`.

A direct call of `updateBlocksAndPlayCaveSounds` is not a small test. The method clears `positionsToUpdate`, walks `players`, steps `caveSoundCounter`, reads `RANDOM_TICK_SPEED`, and only then samples blocks. The cave-sound branch also calls light lookups and `getClosestPlayer`. Building a world, a player, and those rules would be a simulation. The remaining coverage limit is that no test invokes the world method itself.

## Consequences

- Flag off leaves `Chunk.getBlockId(ChunkTilePosc)` as the allocating method in the pinned JAR.
- Flag on replaces that method. Another mixin that injects into the same method can conflict. A BTA port must re-check the pinned shape before the overwrite applies.
- `getBlockID(int, int, int)`, `setBlock*`, and `updateBlocksAndPlayCaveSounds` stay upstream.
- Null section, null `blocks`, the 14-bit mask, section index, and exception class stay the same. The unit tests compare `SectionBlockRead` with the untransformed server method. The differential compares the live method with the flag off and on.
- The random-tick check replays the pinned LCG and coordinate formula against both readers. It does not call `updateBlocksAndPlayCaveSounds`. That method also walks players, cave sounds, light, and game rules, so a direct call is not a small test.
- No performance claim. The flag stays off by default.
