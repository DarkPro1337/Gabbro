# Differential regression testing

Differential checks compare server behavior. They are not MSPT measurements, and they do not replace `benchmark`, `profileSession`, `clientBenchmark`, or `clientBenchmarkMatrix`.

A case declares its inputs, the configurations that run, the observations that are compared, and the fields that are left out. Each configuration runs at least twice on its own inputs. The two runs must agree before any cross-configuration comparison is scored.

## Observations

An observation is one named fact:

| Kind | What it records |
| --- | --- |
| `block-id`, `block-metadata` | Saved block id and metadata |
| `bounds` | Whether a position is inside the world |
| `membership` | Whether a chunk is in the loaded set |
| `identity` | `same-reference` or `different-reference` inside one JVM |
| `persistence` | Whether the declared save was written |
| `scenario` | A declared probe or coordinate outcome |

Identity is an in-process result. It is not a hash code or an address. A cross-process comparison never treats two Java references as the same object. Original BTA has no Gabbro hooks, so that configuration cannot produce identity or consistency-probe observations. The report lists the gap. The case still passes when another configuration produces the observation and the value matches its expectation. The case is `unsupported` when every configuration lacks a compared observation, including when a different observation matched.

The canonical text is the sorted observations. Its SHA-256 is stored next to that text. Exclusions are written beside the hash and are not folded into it. A comparison does not drop a gameplay difference to make two runs match.

## Result status

| Status | Meaning |
| --- | --- |
| `passed` | The repetitions agree. Each compared observation matched an expected value or the other configurations that produce it |
| `semantic-mismatch` | The runs repeated, then a compared observation differed |
| `non-repeating` | Two repetitions of one configuration disagreed. This is not an optimization regression |
| `failed` | The server or the case aborted. The detail names the log |
| `incomplete` | A required observation is missing, or only one configuration produced it and no expected value was declared |
| `unsupported` | A compared observation has no configuration that can produce it |

`failed`, `incomplete`, and `non-repeating` are not reported as `passed` and are not labeled `semantic-mismatch`.

## How to add a case

Define the case in the differential model:

- A stable id.
- The fixture id or seed, and the operations that will be applied.
- Each configuration: artifact role, requested optimization, server properties, and the observation kinds it can produce.
- The observation ids that are compared, and any expected values.
- Every excluded field and why it is outside the case.

Pure cases, such as coordinate mapping and world bounds, run in `harnessTest` with no game JAR. A server case supplies an `AttemptSource` that launches through `ServerSessions` and reads back only the declared facts. Do not add a second process launcher, a protocol client, or a TestKit workload for this.

Future optimization issues add their own cases. They keep the optimization flag off by default, and they do not turn the consistency diagnostic on during a performance session.

## Loaded-chunk cases

| Case | Configurations | What is compared |
| --- | --- | --- |
| `loaded-chunk-coordinates` | Portable rule, twice | Block column to chunk, including negatives, the 16-block edge, and `Integer.MIN_VALUE` |
| `loaded-chunk-bounds` | Portable rule, twice | World bounds before a chunk answer. Height is 256. Horizontal limits are 32,000,000 |
| `loaded-chunk-consistency` | Gabbro, lookup on, existing consistency diagnostic, twice | The existing probe: insert, remove, reload, regenerate, clear, and the in-process identity result |
| `loaded-chunk-block-state` | Gabbro lookup on, the same world restarted with lookup on, that world loaded with lookup off, and original BTA loading that world. Each twice | Block id 51 and metadata 0 at `(-9, 140, 48)` after `setblock -9 140 48 minecraft:block/planks_oak_painted[0]` |

The coordinate and bounds cases compare portable rules with literals taken from the pinned server bytecode. `ChunkPos(TilePosc)` arithmetic-shifts the block column by 4. `TilePos.inBounds` accepts x and z in `[-32000000, 32000000]` and y in `[0, World.getHeightBlocks())`, and `getHeightBlocks` is 256. Two repetitions show that each rule is stable. They do not call those upstream methods, and they do not exercise a transformed server.

The block is the historical marked block. The check places it on a disposable copy of the published fixture. It reads that block before `setblock` and fails when the fixture already has id 51 and metadata 0. It fails again when the saved block still matches the fixture block. The command success line is not the state change. Each repetition copies the fixture independently. The restart, lookup-off, and original BTA configurations copy the world that same repetition saved. The check does not modify the M2.2 evidence or the published fixture.

The consistency case does not reimplement the probe. It reads `GABBRO_CHUNK_CONSISTENCY`. `same-reference` means the index returned the map's chunk during the probe's mutations. `different-reference` means `regenerateChunk` replaced that object. Original BTA is not launched for this case.

## Section block reads

| Case | Configurations | What is compared |
| --- | --- | --- |
| `section-block-read` | Gabbro, section read off, then Gabbro, section read on. Each twice. Loaded-chunk lookup stays off | Block ids from `Chunk.getBlockId(ChunkTilePos)` on the spawn chunk, one `getBlockID` delegate, and the spawn chunk coordinates |

The positions are chunk-local. `ChunkTilePos(int, int, int)` normalizes x and z and stores y unchanged. y outside `[0, 256)` is expected to be 0. The other ids have no fixture expectation; the two flags must agree, and the two repetitions of one flag must agree. The diagnostic property `gabbro.diagnostic.section-block-read` logs those reads. `benchmark`, `profileSession`, `clientBenchmark`, and `clientBenchmarkMatrix` reject it. The case does not place blocks and does not run `updateBlocksAndPlayCaveSounds`. The fixed random-tick sample check is a unit test against the untransformed `getBlockId` and `SectionBlockRead`. Calling the world method itself needs players, light, and game rules, so that invocation is not part of this case.

The block reader uses the server JAR's region file, NBT reader, and chunk reader for id and metadata only. These fields are excluded, and why:

| Field | Why it is excluded |
| --- | --- |
| Region file bytes | Timestamps, light, and entity NBT change without a block change |
| `level.dat` | Run metadata such as `LastPlayed` |
| Light | Not the declared block observation |
| Entities | Not the placed block |
| Object identity | Not comparable across JVMs |

Integer block ids do not depend on HotSpot `Math` intrinsics. A later case that hashes noise or lighting must say so. These cases do not.

## Commands

Portable checks, no game JAR:

```bat
.\gradlew.bat harnessTest --tests org.gabbromc.gabbro.harness.differential.DifferentialTest --console=plain
```

Full portable and artifact checks:

```bat
.\gradlew.bat check --console=plain
```

Real servers, on disposable copies of the prepared fixture. This does not run a benchmark window:

```bat
.\gradlew.bat differentialCheck --console=plain "-Pgabbro.differential.fixture=run/benchmarks/fixtures/20261212T145620273Z-3e99910e-prep/baseline"
```

Quote `-P` arguments in PowerShell. The fixture must already be the published warm world. The task does not generate a new one and does not start Prism or a client.

## Reports

Each run writes `run/differential/<report-id>/`. The id defaults to a UTC timestamp. Pass `-Pgabbro.differential.report=` to choose one. A second run with the same id refuses to replace server directories.

| File | Contents |
| --- | --- |
| `case.properties` | Case id, fixture, seed, configurations, compared keys |
| `operations.txt` | Declared operations |
| `exclusions.txt` | Excluded fields and reasons |
| `attempt-<configuration>-<repetition>.observations.txt` | Canonical observations |
| `attempt-<configuration>-<repetition>.context.properties` | Artifact, fixture, requested and effective optimization, inputs, hash, failure detail |
| `mismatches.txt` | Differing values, or `none` |
| `unsupported.txt` | Observations a configuration cannot produce, or `none` |
| `verdict.properties` | Status, detail, and the semantic hash of each configuration's first repetition |

Server work directories for that report stay under `run/differential/<report-id>/servers/`. Logs remain there when a launch fails.

## Diagnostic isolation

`gabbro.diagnostic.loaded-chunk-consistency` walks the chunk map and runs the probe. `benchmark`, `profileSession`, `clientBenchmark`, and `clientBenchmarkMatrix` reject it. Benchmark server-property lists reject it as well. `differentialCheck` is the path that sets it, and only on the consistency case. Loaded-chunk lookup stays off unless a case asks for it. The production default is unchanged.
