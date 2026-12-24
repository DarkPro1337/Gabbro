# Gabbro — Engineering Proposal

*A solid foundation for adventure.*

An open-source server platform for Better than Adventure! (BTA): optimization of the existing game server, a stable plugin API, and reproducible upstream maintenance without rewriting Minecraft from scratch.

| | |
| --- | --- |
| Document version | Draft 0.1 |
| Target upstream | BTA 8.0.1 |
| Original proposal date | December 12, 2026 |
| Working name | Gabbro |
| Status | Engineering proposal |

> This document describes the original engineering proposal, not the current implementation status. Consult [README](../../README.md), [AGENTS.md](../../AGENTS.md), [the loader integration ADR](../adr/0001-loader-integration.md), and the benchmark documentation for verified implementation details. Proposed modules, interfaces, commands, and schedules are not commitments to an existing implementation.

## Contents

1. [Product vision and scope](#1-product-vision-and-scope)
2. [Upstream audit: BTA 8.0.1](#2-upstream-audit-bta-801)
3. [System architecture](#3-system-architecture)
4. [Development stack and repository structure](#4-development-stack-and-repository-structure)
5. [Performance workstream](#5-performance-workstream)
6. [Plugin API](#6-plugin-api)
7. [Upstream maintenance](#7-upstream-maintenance)
8. [Testing and performance verification](#8-testing-and-performance-verification)
9. [Build, distribution, and operations](#9-build-distribution-and-operations)
10. [Licensing, branding, and publication](#10-licensing-branding-and-publication)
11. [Implementation roadmap](#11-implementation-roadmap)
12. [Open risks and decisions](#12-open-risks-and-decisions)
13. [References](#13-references)

## 1. Product vision and scope

Gabbro is a server-side extension for BTA, similar in philosophy to PaperMC and Lithium. It aims to preserve original gameplay mechanics and the wire protocol while providing configurable optimizations, observability, and an independent plugin API.

### Goals

- Reduce tick latency and allocations under reproducible workloads.
- Do not require Gabbro on the client.
- Provide stable commands, events, scheduling, and extension contracts.
- Isolate dependencies on the BTA version.
- Distribute only independently developed code and permitted dependencies.

### Non-goals for the MVP

- Rewriting the game engine in Rust or C#.
- Binary compatibility with Bukkit or Paper.
- A full equivalent of Folia.
- Simultaneous support for all older BTA versions.
- Changing gameplay mechanics, protocol, or world formats without explicit administrator consent.

**Branding:** Gabbro is the working name replacing Basalt, which is already used by a C++ Minecraft server project. `GabbroMC` is a possible organization name; the Maven group and Java package `org.gabbromc` remain provisional until naming and control of the corresponding domain have been verified.

## 2. Upstream audit: BTA 8.0.1

| Property | Observed value |
| --- | --- |
| Server JAR size | 30.9 MiB (32,396,643 bytes) |
| Class entries | 17,298 |
| `net.minecraft` class entries | 1,447 |
| Game class-file versions | Java 17 and Java 21 |
| Manifest main class | `net.minecraft.server.MinecraftServer` |
| Manifest implementation version | `8.0.1` |
| SHA-256 | `8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106` |

The supplied `bta.v8.0.1.server.jar` contains readable names for important classes, methods, and fields. Of the game classes, 1,432 have class-file major version 61 (Java 17), and 15 have major version 65 (Java 21). JDK 21 was selected provisionally for development; the minimum actual runtime must be verified by executing the server.

The artifact was inspected using ZIP inventory, class-file header inspection, and selective `javap -p -c` disassembly. The hash identifies the supplied artifact, not its official provenance.

### Confirmed areas for investigation

| Class or subsystem | Bytecode observation | Engineering implication |
| --- | --- | --- |
| `MinecraftServer.doTick()` | Sequential dimension ticks, an `updatingLighting()` loop, entity updates, followed by the network handler and player list. | Measure individual stages and long ticks during generation and lighting. |
| `NetworkManager` | Blocking sockets, two threads per connection, synchronized `ArrayList` queues, indexed removal. | Investigate `remove(0)`, packet ordering, contention, and backpressure. |
| `ChunkProviderServer` | `prepareChunk()` loads chunks from disk or generates them; a `HashMap` is present. `WorldServer` constructs this provider. | Separate reading, generation, lighting, decoration, and publication to the world. |
| `LevelStorageServer` | Creates `ChunkLoaderRegion`. A separate `ChunkLoaderRegionAsync` implementation queues references to live `World`/`Chunk` objects under a lock. | Design asynchronous saving around immutable snapshots rather than moving mutable game state across threads. |
| `LightingEngineLegacy` | An emergency path discards the first 500,000 updates when the queue exceeds 1,000,000. | Investigate queue correctness and cost before replacing the algorithm. |
| `ObjectPool` | `get()` calls `getUnpooled()`; `resetAllPools()` is called at the beginning of the tick. | Profile allocations; do not restore pooling without validating ownership and lifetime. |
| `CommandManager` | Provides `registerCommand` and `registerServerCommand`. | Reuse the existing command infrastructure through an adapter. |

**Evidence boundary:** These are static architectural observations from the initial audit. Actual bottlenecks, the minimum Java runtime, correctness of parallel execution paths, client protocol compatibility, and performance improvements were not established by that audit. Subsequent runtime evidence belongs in the verification and benchmark documentation.

## 3. System architecture

The initial approach is to extend the existing BTA dedicated server using Mixins through a compatible Babric/Fabric loader. A separate bootstrapper is intended to provide reproducible startup and version verification, but a custom class loader is not required for the initial prototype. Use ASM only where Mixin is insufficient.

```text
Third-party plugins (Homes, Permissions, Admin tools)
    |
    v
gabbro-api                       Stable public contracts
    |
    v
gabbro-core + optimizations      Lifecycle, events, scheduler, shared algorithms
    |
    v
gabbro-spi                       Internal adapter contracts
    |
    +--> adapter-bta-8.0.1        Mixins / hooks
    |         |
    |         v
    |    BTA 8.0.1
    |
    +--> Future adapter          Only when needed
              |
              v
         Future BTA version
```

The bootstrapper sits outside this stack: it verifies the version, prepares the environment, and launches the loader. Core implements the API and uses the SPI; an adapter implements the SPI and interacts with BTA. Neither API nor core imports `net.minecraft.*`. Avoid allocating adapter wrappers on every hot-path call; profile the adapter boundary.

### Design rules

- Keep a single owner of mutable game state (the server thread) until another model is demonstrably necessary.
- Independent I/O, encoding, and computation may run in a worker pool; commit game state on an authorized thread.
- Each patch has an ID, feature flag, preconditions, tests, affected classes, and a description of semantic changes.
- Fail fast when a mandatory hook cannot be applied. If an optional optimization fails preflight validation, do not activate it. Never leave a feature partially transformed.

## 4. Development stack and repository structure

| Area | Proposal |
| --- | --- |
| Language and build | Java, JDK 21 (provisional), Gradle Kotlin DSL, version catalog, Gradle Wrapper. |
| Integration | Babric/Fabric and SpongePowered Mixin; ASM for specific transformations. |
| Analysis | `javap`, Vineflower, ASM, japicmp or Revapi for public API ABI verification. |
| Testing | JUnit 5, JMH, a dedicated integration harness, Java Flight Recorder, async-profiler. |
| CI and artifacts | GitHub Actions, GitHub Releases; Maven registry for the API after namespace selection. |
| Configuration | TOML or another format after dependency review; versioned configuration with a defined schema. |

Proposed long-term layout:

```text
Gabbro/
├── .github/workflows/         # Build, upstream checks, releases
├── gabbro-api/                # Public API without BTA dependencies
├── gabbro-spi/                # Internal contracts
├── gabbro-core/               # Plugins, events, scheduler
├── gabbro-bootstrap/          # Launch and artifact verification
├── gabbro-optimizations/      # Shared algorithms and metrics
├── adapters/bta-8.0.1/        # BTA-specific hooks and mixins
├── tooling/                  # Upstream diff, patch validation
├── benchmarks/
├── integration-tests/
├── docs/
├── gradle/libs.versions.toml
├── upstream.lock
├── settings.gradle.kts
├── build.gradle.kts
├── LICENSE
└── THIRD-PARTY-NOTICES.md
```

Larger modules are acceptable initially: API, runtime/adapter, and build tooling. Split artifacts as independent contracts emerge rather than creating empty projects in advance.

## 5. Performance workstream

Priorities are determined by measurements, not the amount of rewritten code. Begin with changes with a small regression surface, then investigate asynchronous subsystems, and finally experimental concurrency.

| Priority and area | Proposed change | Acceptance conditions |
| --- | --- | --- |
| P0 — Observability | Tick-stage timing, MSPT, TPS, GC, queues, and chunk/entity counts. | Measured instrumentation overhead and an original-server baseline. |
| P1 — Packet queues | O(1) dequeue using an appropriate queue; investigate a synchronized deque before lock-free alternatives. | Preserve packet order and priority, limits, disconnect behavior, and thread safety. |
| P1 — Chunk lookup | Primitive long-key FastUtil collections if benefits are demonstrated. | No coordinate collisions or ordering changes relevant to gameplay. |
| P1 — Allocation hotspots | Reduce temporary objects; use pooling only when measured benefits justify it. | Lower allocation rate without stale state, leaks, or increased retained heap. |
| P2 — Chunk saving | Snapshot → bounded queue → worker → revision acknowledgement; coalesce dirty state. | Flush on save/stop, no loss during normal shutdown, error handling, and crash recovery. |
| P2 — Chunk loading | Separate disk I/O, decoding, and publication; deduplicate in-flight requests. | Consistency with pending saves, unload, teleport, and cancellation; no main-thread blocking on the normal path. |
| P2 — Parallel generation | Isolated generators/RNG state, neighbor dependency graph, publication on the server thread. | Compare worlds by seed, structures, blocks, and metadata; verify decoration order. |
| P3 — Network transport | Netty/NIO only when justified; JDK 21 virtual threads are a separate experiment, not a guarantee of improvement. | Compatible wire protocol, session ordering, backpressure, resilience to malformed packets. |
| P3 — Lighting and entities | Optimize light propagation, spatial queries, AI, and entity tracking. | Equivalent lighting and behavior; changes to gameplay semantics must be opt-in. |
| Research — Regions | Investigate world isolation first, then regional ownership and scheduling. | Region boundaries, portals, cross-region interactions, plugin threading contracts, and absence of deadlocks. |

### Safe saving pipeline

```text
Server thread
    Dirty chunk -> immutable snapshot + revision
        |
        v
Bounded save queue
    Deduplication, write ordering, backpressure
        |
        v
I/O worker
    Serialization, writing, error handling
        |
        v
Completion on server thread
    Acknowledge the saved revision; flush on shutdown
```

A chunk must not be considered saved before the write succeeds. An older write must not overwrite a newer revision. Durability guarantees depend on the region-file format and filesystem capabilities.

## 6. Plugin API

An independent contract designed for BTA, not a Bukkit clone. Public `Player`, `World`, and `Entity` models and registry keys must not expose internal game objects. The early API remains experimental until stabilized.

### MVP API

- Manifest, enable/disable lifecycle, and dependencies.
- Join/quit, chat, commands, and initial block events.
- Event bus with priorities, cancellation, and error isolation.
- Scheduler for main-thread and asynchronous tasks.
- Permissions and minimal read-only world/player handles.

### Later versions

- World and inventory mutations.
- Entity events, teleport, and world lifecycle.
- Services and managed plugin dependencies.
- Documentation, SDK, examples, and ABI verification.
- A region-aware scheduler if region threading is introduced.

Illustrative future API, not an existing implementation:

```java
public final class WelcomePlugin implements Plugin {
    @Override
    public void onEnable(PluginContext context) {
        context.events().subscribe(
            PlayerJoinEvent.class,
            event -> event.player().sendMessage("Welcome!"));
    }
}
```

Proposed manifest format (`gabbro-plugin.yml`):

```yaml
name: BetterHomes
version: 1.0.0
main: dev.example.betterhomes.BetterHomesPlugin
api-version: "0.1"
```

A class loader per plugin helps isolate dependencies but is not a security sandbox. Java plugins are trusted code running with the server process's privileges. Do not promise safe hot reload: tasks, listeners, and resources must be stopped or released, and plugin updates in the MVP require a restart. Optional Babric mod compatibility is tested separately; not every combination can be guaranteed.

## 7. Upstream maintenance

Paper and Folia use reproducible patch systems and pin their upstream. Lithium uses Mixins adapted to each game version. Gabbro initially follows the Lithium model while adopting Paper's verifiable build and release pipeline.

| Project | Mechanism | Lessons for Gabbro |
| --- | --- | --- |
| PaperMC | paperweight, source/feature patches, patch rebuilding. | Reproducible upstream preparation and independent changes. |
| Folia | Patches on a pinned Paper revision. | Exact upstream pinning and explicit thread ownership. |
| Lithium | Configurable Mixin-based optimizations. | Isolated feature flags and injection verification. |

### Porting procedure

1. Obtain the new version from an authorized official source and update a candidate `upstream.lock` with version, SHA-256, provenance, loader, and JDK.
2. Use ASM to compare classes, fields, method descriptors, inheritance, and normalized instructions. Exclude debug information and unstable constant-pool indices.
3. Check the patch registry for missing targets, changed signatures, bytecode changes, or changed injection context. Produce an impacted-patch report.
4. Port changed hooks and temporarily disable unverified experimental optimizations. Do not duplicate the entire adapter unnecessarily.
5. Build the server and run headless smoke tests, integration scenarios, and benchmarks. Verify public API ABI and the demonstration plugin.
6. Manually review and release the supported BTA/Gabbro combination. Keep the previous release available.

Proposed Gradle tasks (not implemented in the original proposal):

```sh
./gradlew compareUpstream -Pfrom=8.0.1 -Pto=NEXT
./gradlew validatePatches
./gradlew build integrationTest
```

### Patch registry

Illustrative configuration; the descriptor must be established during implementation:

```toml
[patch]
id = "network.packet-queue"
required = false
supported-versions = ["8.0.1"]

[[targets]]
class = "net.minecraft.core.net.NetworkManager"
# Method, descriptor, expected match count, fingerprint

[validation]
verify-signatures = true
verify-injection-points = true
verify-bytecode = true
```

A matching fingerprint does not establish behavioral equivalence: called methods, lifecycle, and state may change without a change to the target method body. Mandatory Mixin hooks must validate match counts (for example, `require`, `expect`, and `allow`, with the appropriate configuration). Reject unsupported JARs by default.

**Support policy:** The MVP supports a single BTA version. API and SPI are designed for future adapters, but older versions are maintained through separate releases unless demand for LTS support is established.

## 8. Testing and performance verification

Compare original BTA and Gabbro on the same hardware with the same JDK, GC, heap, seed, view distance, player count, and workload. Isolate JVM flag differences. Measure cold startup separately from warmed-up JVM operation. Repeat runs and retain raw measurements and environment configuration.

| Metric | Measurements |
| --- | --- |
| Tick latency | MSPT p50/p95/p99, maximum, and count of ticks exceeding 50 ms at a target of 20 TPS. |
| CPU and GC | Process/thread CPU, allocation rate, GC pauses, and collection frequency. |
| Memory | Used/committed heap, RSS, native allocations, queues, retained objects. |
| Chunks and disk | Chunks/s, load/save/generate latency, backlog, bytes written, flush duration. |
| Network | Packets/s, queue depth, latency, disconnects, bandwidth. |

### Integration scenario matrix

- Start an empty world, connect an original client, chat, execute commands, and disconnect.
- Follow a fixed route through existing and new chunks; teleport and change dimensions.
- Exercise bulk block updates, lighting, fluids, redstone, and entities.
- Save, stop, restart, and verify chunk contents, inventories, entities, and metadata.
- Exercise queue pressure, disk failures, reconnects, shutdown with pending jobs, and recovery after forced termination.
- Test plugin lifecycle, isolated plugin handler failures, and compatibility with selected Babric mods.

**Release gate:** No critical functional regressions; persistence tests pass; the API is compatible within its declared boundaries; a benchmark report is available. Define target improvements and acceptable regression thresholds after establishing a baseline. Do not claim unverified speedup percentages.

## 9. Build, distribution, and operations

The repository and release artifacts must not include the game JAR, decompiled sources, third-party game resources, or accidentally shaded BTA classes. The compile-time dependency is supplied locally or obtained from an official source if permitted.

Illustrative dependency declaration (the actual pinned path is defined in `upstream.lock`):

```kotlin
dependencies {
    compileOnly(files("libs/bta.v8.0.1.server.jar"))
}
```

Proposed deployment layout:

```text
server/
├── gabbro.jar                 # Intended launcher / bootstrap
├── bta.v8.0.1.server.jar       # Supplied separately
├── gabbro.toml
├── plugins/
├── mods/                      # If Babric is used
├── logs/
└── world/
```

Proposed CLI, not an existing command-line interface:

```sh
java -jar gabbro.jar --verify
java -jar gabbro.jar --check-update
java -jar gabbro.jar --update
java -Xms512M -Xmx2G -jar gabbro.jar
```

The CLI updates only an explicitly verified version pair, checks hashes, and replaces files while the server is stopped. Automatic updates are disabled by default. Back up worlds, configuration, and plugins before migration; rolling back binaries does not guarantee compatibility with an upgraded world.

### Versioning

Use independent SemVer versions for Gabbro and its plugin API, with an explicit upstream version. Example: `gabbro-0.1.0+bta.8.0.1.jar`. Build metadata after `+` does not affect SemVer precedence, so a resolver must check BTA compatibility separately. Publish a compatibility matrix covering BTA, loader, JDK, and API versions.

### CI/CD

Build → unit tests → patch-target verification → integration → benchmarks (separate job) → artifact and license-notice scan → checksums → release review.

Scheduled upstream checks may open a PR with a report, but must not publish releases automatically. CI must not distribute game JARs or decompiled material through artifacts, caches, or logs.

## 10. Licensing, branding, and publication

Apache-2.0 is proposed for independently developed Gabbro code (or MIT if a minimal license is preferred). It does not apply to Minecraft, Better than Adventure!, or third-party libraries. Mojang/Microsoft and the BTA authors have independent rights. The availability of an unobfuscated JAR does not make its source code open source.

Clarification, 2026-12-13: the maintainer adopted the standard MIT License for Gabbro's original code, Copyright (c) 2026 Artem Chernykh. The Apache-2.0 alternative in the proposal above was not selected for that code. Third-party files keep their own licenses. See `LICENSE` and `THIRD_PARTY_NOTICES.md`. The proposal paragraph is unchanged.

Clarification, 2026-12-15: Jonkadelic, the Better than Adventure! lead developer, said that an ordinary mod does not need separate permission to publish its own source under MIT and a separate mod JAR. Players obtain BTA separately. The repository and any release must exclude BTA and Minecraft binaries, decompiled code, and game assets. That clarification is not an approval of Gabbro, and it does not settle the project name or the `org.gabbromc` namespace.

### Suitable for publication

- Independently written APIs, algorithms, hooks, and launcher code.
- Tests, Gradle configuration, and original tools.
- Gabbro artifacts and permitted dependencies with required notices.

### Do not publish without permission

- Original or modified BTA JARs.
- Decompiled Minecraft/BTA source code or resources.
- Patches containing substantial copied code.
- Code borrowed from other projects without complying with their licenses.

Illustrative `.gitignore`:

```gitignore
/libs/bta*.jar
/decompiled/
/upstream/
/patched/
/runtime/
**/build/
.gradle/
```

Review dependencies and licensing before borrowing code from Paper, Lithium, or other reference projects. Independently implementing an idea is different from copying source code. Mechanically translating decompiled Java into another language does not automatically establish a clean-room implementation.

**Before a distributable release:** Review the applicable Minecraft EULA and Usage Guidelines, and verify rights to the name, GitHub organization, domain, and Maven namespace. The 15 December 2026 clarification covers an ordinary mod's own source under MIT and a separate mod JAR. It does not settle those names. The initial discussion did not identify an explicit license for the BTA game core. The proposed distribution model reduces risk but is not a legal opinion or a guarantee against claims.

## 11. Implementation roadmap

The original estimates are approximate for a single developer without established delivery velocity. Milestones may overlap; part-time work increases calendar duration. These are planning estimates, not current status or deadlines.

| Milestone | Original estimate | Scope | Exit criteria |
| --- | --- | --- | --- |
| M0 — Discovery and reproducible environment | 1–3 working days | Identify official upstream, verify Java and loader, establish local development, run original server, baseline; license selection and initial BTA contact. | Documented setup, hash lock, and a runnable original server. |
| M1 — Bootstrap and initial hooks | 3–7 working days | Working Babric/Mixin prototype, lifecycle hooks, verification, logging, configuration, tick metrics, CI. | An unmodified client connects to the modified server; reproducible startup and shutdown. |
| M2 — Low-risk performance | 2–5 working days for initial changes | Profile queues and allocations, implement the first switchable patch, test packet ordering, compare MSPT and GC. | Measured benchmark with no detected regression; do not enable a patch without demonstrated benefit. |
| M3 — Minimal plugin API | 1–2 weeks | Plugin loader, manifest, events, commands, scheduler, permissions, demonstration `WelcomePlugin`, threading model documentation. | A third-party plugin compiles against `gabbro-api` alone. |
| M4 — Experimental chunk I/O | 1–3 weeks for asynchronous saving | Snapshots, bounded queue, shutdown flush, failure scenarios, save comparison. Asynchronous loading follows separately. | Persistence integration tests pass; feature disabled by default until reliability is verified. |
| M5 — Deeper optimizations | 2–6 weeks and beyond | Parallel generation, lighting, transport (approximately 2–4 weeks as a separate project), entity ticking. Region threading is a months-long research branch. | Independently verifiable releases that do not block the basic platform. |

**First public MVP:** M0–M3 plus release gates. Asynchronous saving is deferred to an experimental phase, or included only after all relevant persistence tests pass. The first release must not depend on the riskiest optimization.

Status, 2026-12-22: M0 and M1 are on `dev`. M2 work on `dev` includes loaded-chunk lookup, differential checks, and opt-in observability. Loaded-chunk lookup and observability stay off by default. M3, the plugin API, has not started. No release has been published. The checklist below gates the first downloadable release. M3 remains part of the original MVP proposal.

### First-release checklist

These items gate the first downloadable release.

- [x] Pin BTA 8.0.1, the Babric loader, and Java compatibility. The build emits Java 17 bytecode. Java 21 is the benchmark runtime. On 12 December 2026, Java 17 completed `smokeTest` and a five-second idle profile probe. Connected-player workloads have not been run on Java 17.
- [x] Configure Gradle, portable Ubuntu and Windows CI, local launch, and testing.
- [x] Establish baseline measurements and built-in metrics.
- [x] Implement the first verified optimization. Loaded-chunk lookup is off by default.
- [ ] Confirm the project name and namespace. `LICENSE` and third-party notices are in the repository. `org.gabbromc` remains provisional.
- [ ] Implement a minimal API and sample plugin.
- [ ] Before release, verify client compatibility, save and restart, and the absence of game classes in the release JAR. `smokeTest` checks server startup and shutdown on loopback and does not connect a client. Client joins and the placed-block restart were separate manual sessions. `differentialCheck` checks loaded-chunk persistence on disposable worlds. `verifyGabbroJar` checks the current build. No release artifact exists.
- [ ] Publish release notes, a compatibility matrix, and a benchmark report.

## 12. Open risks and decisions

| Risk | Next action |
| --- | --- |
| R1 — Upstream changes break injections | Strict checks, version locks, diff reports, mandatory integration tests. |
| R2 — World corruption during asynchronous I/O | Snapshots, revisions, bounded queues, flush, fault injection; disabled until validated. |
| R3 — Behavioral changes | Compare vanilla scenarios; explicitly document incompatible or opt-in optimizations. |
| R4 — Mod incompatibility | Test loader and a limited mod set; control Mixin ordering and conflicts. |
| R5 — Unsafe plugins | Trusted code, minimal OS privileges, no sandbox guarantees. |
| R6 — Licensing and branding | The 15 December 2026 clarification covers an ordinary mod's own source under MIT and a separate mod JAR. Avoid copying code. The name and namespace remain unverified. |
| R7 — Maintenance complexity | One upstream version in MVP, simple modules; do not implement Folia or Netty prematurely. |

### Proposed architectural decisions

- ADR-001 — Mixin-first instead of a source fork.
- ADR-002 — API/SPI boundary.
- ADR-003 — Single-owner simulation.
- ADR-004 — Pinned upstream and strict compatibility.
- ADR-005 — Separately supplied original game JAR.
- ADR-006 — Benchmark-driven optimizations.

These decisions were proposed during the initial design discussion, not established as immutable requirements or as evidence of implementation. The original proposal preceded the bootstrapper, plugin system, patches, benchmarks, and automatic updates; its immediate next step was M0/M1 and loader verification on BTA 8.0.1. See the actual ADRs and implementation documentation for subsequent decisions and results.

## 13. References

The proposal is based on project design discussions and selective inspection of the supplied server JAR. The links below are engineering and legal references from that discussion; their current contents were not independently reverified as part of this document migration.

| Reference | Purpose |
| --- | --- |
| [Paper](https://github.com/PaperMC/Paper), [paperweight](https://github.com/PaperMC/paperweight), [Paperclip](https://github.com/PaperMC/Paperclip) | Patches, upstream workflow, bootstrapper model. |
| [Folia](https://github.com/PaperMC/Folia) | Region-based concurrency and scheduling. |
| [Lithium](https://github.com/CaffeineMC/lithium), [C2ME](https://github.com/RelativityMC/C2ME-fabric) | Mixin-based optimizations and chunk pipeline. |
| [SpongePowered Mixin](https://github.com/SpongePowered/Mixin), [ASM](https://asm.ow2.io/), [Vineflower](https://github.com/Vineflower/vineflower) | Bytecode integration and analysis tools. |
| [Babric](https://babric.github.io/), [BTA Example Mod](https://github.com/Turnip-Labs/bta-example-mod), [HalpLibe](https://github.com/Turnip-Labs/bta-halplibe), [Better Than Documentation](https://better-than-documentation.readthedocs.io/en/latest/) | BTA ecosystem and modding. |
| [BasaltProject/Server](https://github.com/BasaltProject/Server) | Reason for moving away from the Basalt working name. |
| [Minecraft EULA](https://www.minecraft.net/en-us/eula), [Minecraft Usage Guidelines](https://www.minecraft.net/en-us/usage-guidelines) | Usage and distribution terms. |

---

Gabbro · Engineering proposal v0.1 · December 12, 2026. An unofficial project, not affiliated with BTA or Mojang.
