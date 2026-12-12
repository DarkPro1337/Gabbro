# Gabbro — Agent Instructions

## Scope and project status

These instructions apply to the entire repository unless a more specific `AGENTS.md` applies. Gabbro is an unofficial, open-source server-side optimization and plugin platform for Better than Adventure! (BTA), inspired by Paper and Lithium. It extends the existing Java server; it is not a rewrite of Minecraft.

- Target upstream: **BTA 8.0.1** only for the initial release.
- Current milestone: **M2.0 — profiling and a reproducible performance baseline**. M0, M1, and M1.1 are implemented in this working tree. No performance patch is implemented yet.
- The tested server runtime is Temurin 21, selected with the Gradle Java 21 toolchain. Gabbro class files are Java 17 bytecode. A Java 17 server run has not been executed. An unmodified BTA client has not been connected.
- Read `docs/architecture/gabbro-project-plan.md` for the engineering proposal, roadmap, and design rationale. The proposal contains hypotheses and planned interfaces, not implemented features. Inspect the actual repository before assuming anything exists.
- Preserve compatibility with an unmodified BTA client, existing world saves, and original game mechanics. Do not require client-side Gabbro installation.
- Prefer small, independently verifiable changes. Do not implement future milestones or introduce major architectural changes unless requested.

## Documentation

- Write tracked project documentation, code comments, commit messages, issues, and pull requests in English.
- Prefer Markdown for repository documentation.
- Keep architecture proposals distinct from verified implementation status.

## 1. Upstream and source-of-truth rules

Local development inputs (not source-controlled):

| Path | Purpose |
| --- | --- |
| `upstream/jars/bta.v8.0.1.server.jar` | Original server binary; compile-time and runtime input |
| `upstream/decompiled/8.0.1/net/minecraft/` | Vineflower-generated Java reference |
| `vineflower-1.12.0.jar` | Currently available local decompiler |

Known SHA-256 of the supplied BTA 8.0.1 JAR:

```text
8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106
```

The hash identifies the supplied artifact; it does not establish its official provenance. The latest supplied decompilation log contains no `ERROR:` or `OutOfMemoryError`; the tree lists 1,210 Java files. Decompiled method correctness is not established by these observations.

- Treat `upstream/` as read-only reference material during implementation. Only explicitly scoped tooling may create or replace generated upstream snapshots. Never modify the original JAR in place.
- Inspect the relevant decompiled classes, callers, invariants, and side effects before implementing a hook. Confirm exact class names, method descriptors, fields, and access modifiers against the original bytecode with `javap -p -c -s` or ASM. Never invent a BTA API.
- Decompiled output is an approximation, not authoritative source code or a compilable project. If it disagrees with bytecode, use bytecode as the authority. Confirm behavioral assumptions with tests against the original server.
- Do not decompile third-party dependencies unnecessarily. Keep the original fat JAR available for resolving types. Use Vineflower for local analysis; REA/Ghidra are not required. Recaf is optional.
- If upstream inputs are missing or have a different hash, report the mismatch. Do not silently fetch an unverified replacement, select a different version, or claim the build was verified.

## 2. Copyright, licensing, and publication (hard constraints)

- Do not commit or redistribute BTA/Minecraft JARs, modified game binaries, decompiled source trees, copied game assets, or substantial portions of their implementation. Do not use decompiled methods as templates for mechanical rewrites or copy them into mixins/tests/docs.
- Write independent Gabbro implementations. Refer to necessary type names, signatures, and minimal integration points; do not reproduce upstream implementations. Prefer small injections or independent replacements over large copied method bodies.
- Do not expose upstream content in patches, Git history, CI logs, public caches, build scans, uploaded artifacts, test fixtures, or source distributions. Verify both tracked files and release contents, including nested JARs.
- Ensure `/upstream/`, `/libs/bta*.jar`, `/decompiled/`, `/patched/`, `/runtime/`, `/run/`, and `/vineflower-*.jar` are ignored before staging files. Also ignore generated build and IDE state. Keep Gradle Wrapper files tracked when added. `.gitignore` does not remove already tracked content; check the index explicitly.
- Use the original BTA JAR as a non-distributed dependency (`compileOnly` where appropriate); never shade it into Gabbro. Obtain runtime/test inputs separately through permitted channels.
- Paper, Folia, Lithium and similar projects are architectural references, not unrestricted sources of code. Verify licenses and compatibility before copying any third-party implementation; preserve required notices. Escalate unclear cases to the maintainer.
- Apache-2.0 is proposed for Gabbro's own code; the final license, brand/namespace rights, and BTA-specific distribution permissions remain maintainer decisions. Do not claim legal clearance, add a final license on your own, or publish a release before approval. Do not imply affiliation with BTA or Mojang.

## 3. Architecture and build conventions

The initial design is Mixin-first using a verified compatible Babric/Fabric loader. Use ASM for bytecode inspection and only for transformations that cannot reasonably be expressed with Mixins. Prove a minimal loader-based prototype before building a custom bootstrapper or class loader.

Logical boundaries (create modules incrementally when justified):

| Component | Responsibility |
| --- | --- |
| `gabbro-api` | Public, versioned plugin contracts |
| `gabbro-spi` | Internal adapter contracts; not a supported public API |
| `gabbro-core` | Lifecycle, event dispatch, scheduler, plugin infrastructure |
| `gabbro-optimizations` | Reusable algorithms and instrumentation where appropriate |
| `adapters/bta-8.0.1` | Version-specific hooks, mixins, accessors, and game adapters |
| `gabbro-bootstrap` | Upstream verification and reproducible server launch |
| `tooling`, `benchmarks`, `integration-tests` | Upstream maintenance, measurements, and verification |

- API and core must not import or expose `net.minecraft.*` classes. BTA-specific access belongs in the adapter. Core depends on API/SPI; adapters implement SPI. Keep dependency direction explicit and avoid cycles.
- Do not create empty modules, interfaces, registries, or frameworks solely to match the eventual directory layout. Start with the smallest useful vertical slice.
- Java with Gradle Kotlin DSL, Gradle Wrapper and version catalog (`gradle/libs.versions.toml`) is the intended stack. Compile against the Java 21 toolchain and emit Java 17 bytecode. The JAR contains both Java 17 and Java 21 class files; the 15 Java 21 classes are unreferenced `net.minecraft.datagen` classes. Temurin 21 is the tested server runtime. JDK 17 is installed. A Java 17 server run has not been executed, so that runtime remains unverified. The JDK running Gradle is not the deployment baseline.
- Pin dependency and tool versions. Prefer the existing JDK and upstream libraries where appropriate; introduce new dependencies only for a demonstrated need. Resolve dependencies from trusted repositories; no unapproved custom repositories or dynamic versions.
- `org.gabbromc` is a proposed Java/Maven namespace, not proof of domain ownership or permission to publish. Confirm the final namespace with the maintainer before public publishing.
- Use clear idiomatic Java, explicit ownership, and narrow visibility. Follow the repository's established formatting and naming. Avoid unnecessary reflection, allocations, and abstractions on hot paths; do not sacrifice correctness for speculative micro-optimizations.
- Keep configuration typed, validated, and versioned. New risky behavior must be opt-in. Do not silently migrate worlds, install updates, or change JVM flags.

## 4. Patch and compatibility policy

Every optimization must have a stable ID, rationale, feature flag, supported upstream version, exact targets/descriptors, expected injection match count, preconditions, documented semantics, and tests. A simple registry/configuration is sufficient initially.

- Prefer narrowly scoped injections and accessors; use redirects and full method overwrites only with a justified compatibility trade-off. Avoid fragile ordinal/local-variable captures when a stable target exists.
- Apply mandatory hooks strictly; verify actual match counts (e.g. Mixin `require`/`allow`, with appropriate `expect` checks in debug validation). Fail fast on mismatch. Never silently ignore a failed mandatory hook.
- Optional patches must be selected and validated before transformation. If unsafe or incompatible, disable the whole feature before applying it or abort startup. Do not continue with a partially transformed feature; do not promise runtime rollback of loaded classes.
- Preserve original ordering, exceptions, synchronization, lifecycle, and protocol semantics unless the maintainer explicitly approves a documented change. Test with optimization both enabled and disabled.
- Reject unknown upstream artifacts by default. No speculative support for untested BTA versions or universal Babric mod compatibility.

For an upstream port, update a candidate `upstream.lock` (version, source/provenance, SHA-256, loader/JDK), compare signatures and normalized bytecode with ASM, review affected hooks and callers, adapt only what changed, then run build, smoke, integration, API and benchmark checks. A matching fingerprint does not prove behavioral equivalence. Keep support limited to one upstream version initially; no automatic releases on new BTA versions.

## 5. Concurrency and data integrity

The default model is a single owner of mutable game state: the server thread. Treat world, chunks, entities, inventories, registries and plugin callbacks as thread-confined unless their thread safety is established.

- Never move arbitrary ticking or world mutations into `CompletableFuture`, parallel streams, or worker threads. Use explicit executors, bounded queues, backpressure, cancellation, and controlled shutdown for approved background work. Do not use the common pool implicitly for game tasks.
- Background tasks operate on independently owned or immutable data. Publish results on the owning thread; revalidate lifecycle, identity and revisions on commit. Avoid blocking the server thread on tasks that require it to complete.
- Preserve packet order, priority, queue limits, disconnect semantics and synchronization when modifying networking. A concurrent collection alone does not make compound operations safe.
- Async chunk I/O is experimental and outside mandatory MVP: snapshot on the owner thread, use bounded queues, version writes, handle errors and dirty state, flush on save/stop, and test load/save/unload races and recovery. Never clear dirty state or acknowledge a save before its corresponding successful write. Do not promise crash durability without verifying storage semantics.
- Parallel generation must preserve seed/RNG behavior, neighbor dependencies, decoration order, lighting and publication invariants. Region threading, major lighting rewrites and transport replacement are deferred research, not quick wins.
- Never run destructive tests against a real world. Use isolated temporary server instances and disposable worlds; back up before any approved migration.

## 6. Performance work

The upstream audit identified candidate subsystems, not proven bottlenecks. Inspect actual bytecode and measure before deciding whether to optimize.

| Priority | Work |
| --- | --- |
| P0 | Baseline server, tick-stage timings, TPS/MSPT, GC/allocation and queue metrics |
| P1 | Packet queue operations (`NetworkManager`), chunk lookup, measured allocation hotspots |
| P2 | Experimental async chunk saving/loading and parallel generation |
| P3 / research | NIO/Netty or virtual-thread experiments, lighting, entity ticking, regional concurrency |

- Compare original BTA and Gabbro under the same JDK/GC, heap, seed, view distance, workload and hardware. Warm up the JVM, repeat runs and retain raw measurements. Record configuration, versions and machine characteristics.
- Measure MSPT p50/p95/p99 and ticks above 50 ms, CPU, allocation rate, GC pauses, heap/RSS, and relevant queue/I/O/network metrics. TPS alone is insufficient. Use JFR/async-profiler and JMH where appropriate; microbenchmarks do not replace end-to-end tests.
- Do not reactivate object pooling, change tick frequency, replace a subsystem or introduce lock-free structures merely because they appear faster. Preserve semantics; keep the simpler implementation when measured benefits do not justify complexity.
- Instrumentation must be inexpensive and bounded; avoid per-tick log spam, unbounded metric labels, and recording sensitive player data.
- Never invent performance results, regression thresholds, or speedup percentages. Label hypotheses and unmeasured work explicitly.

## 7. Plugin API contract

Do not attempt Bukkit/Paper binary compatibility. The early API is experimental until declared stable. Use Gabbro-owned handles, IDs/registry keys and interfaces instead of exposing game internals.

- MVP: manifest, load/enable/disable, dependencies, join/quit/chat and initial block events, commands, event priorities/cancellation, permissions, and explicit server-thread/async scheduler contracts. Start with minimal read-only world/player handles; add mutations later.
- Reuse verified upstream Brigadier command integration through the adapter. Do not design a parallel command dispatcher without a demonstrated need.
- Plugins must compile against `gabbro-api` alone. Keep the API's version separate from the upstream version and verify binary compatibility once promised (japicmp/Revapi or equivalent).
- Isolate plugin dependency loading and ordinary handler exceptions where safe; do not swallow fatal JVM errors. Validate manifests and dependency graphs; clean up tasks, listeners and resources on disable. Plugins are trusted in-process code, not sandboxed by class loaders. No hot-reload guarantees; restart-based updates are the MVP policy.

## 8. Testing and release gates

Use JUnit 5 for unit tests and an isolated integration harness for server behavior. Every bug fix or optimization needs a relevant regression test when feasible. Keep tests deterministic; prefer synchronization primitives and bounded waits over arbitrary sleeps.

- Test server startup/shutdown, unmodified client connection, chat/commands, chunk generation/loading, dimension changes, entity/block behavior, save/restart, and plugin lifecycle as relevant to the change. For persistence and threading changes, include failure injection, cancellation, ordering, race and recovery cases.
- Run the smallest relevant tests first, then the full available checks. Use the Gradle Wrapper (`./gradlew` on Unix, `.\gradlew.bat` on Windows). `harnessTest` covers tick and log checks and does not need the BTA JAR. `check` also verifies the local upstream JAR, the Babric zip, and the Gabbro jar. `smokeTest` runs the original server, plain Babric, and two Gabbro starts. `compareUpstream`, `validatePatches` and `integrationTest` are proposed tasks until implemented.
- Release gates: verified upstream/loader/JDK combination, required hooks validated, functional and save tests passed, API compatibility checked where promised, benchmark evidence for performance claims, and artifact/license review. Do not ship upstream binaries or resources. Keep update checks separate from release approval; no automatic publishing.
- Explicitly report unavailable tools, missing fixtures, skipped checks, test failures and unverified client behavior. A successful compilation is not a successful runtime test.

## 9. Git workflow

- `main` holds accepted milestone snapshots. `dev` is branched from `main` and is the integration branch. Feature branches are branched from `dev`, for example `feature/benchmark-harness`.
- Do not merge a feature branch into `dev` or `main` unless the maintainer asks.
- Commits are signed with the existing SSH signing key. Do not skip signing.
- Do not commit or push upstream binaries, decompiled sources, worlds, raw benchmark results, JFR recordings, or credentials. Those paths stay gitignored.
- New commits and pull request titles use [Conventional Commits](https://www.conventionalcommits.org/). Issues and pull requests stay in English, as required under Documentation.
- Pull requests use `.github/PULL_REQUEST_TEMPLATE.md`. Mark a validation line `N/A` when it does not apply, including on a documentation-only change.
- Associate non-trivial implementation work with one GitHub issue and the matching milestone. Reuse an existing issue, milestone, or label. Do not add status, priority, or milestone labels.
- A pull request states the validation that actually ran and the known limitations. A performance claim needs reproducible benchmark evidence.
- Do not mark an issue complete before its acceptance criteria are met. Keep this tracking lightweight: do not create a duplicate issue, milestone, or label, and do not create, merge, close, or publish GitHub resources outside the maintainer's authorized scope.

## 10. Agent workflow and current implementation order

1. Inspect the working tree, existing instructions, build configuration and relevant upstream classes. Preserve unrelated user changes. Never reset/clean the tree, force-push, commit, publish, or change repository settings without authorization.
2. Identify the active milestone, constraints, and smallest testable increment. For a high-risk change (public API break, licensing, data format, concurrency ownership, new loader/transport or release), explain the trade-offs and obtain maintainer approval before proceeding.
3. Implement only the requested scope; write tests and update affected documentation/configuration. Record significant approved architecture decisions as ADRs when useful.
4. Run available verification. Review the diff for accidental upstream content, unrelated changes, and correctness. Report changed files, commands/results, remaining risks and next concrete step. Distinguish verified facts from hypotheses.

Milestone order:

- **M0:** establish ignore rules and upstream provenance/hash; verify local reference, JDK and loader; set up a minimal reproducible Gradle build; run original BTA in an isolated directory and record a baseline. Resolve licensing/branding decisions with the maintainer before public release.
- **M1:** prove loader/Mixin integration with one minimal server-side lifecycle hook and tick metrics; verify startup/stop and original-client compatibility; add basic CI.
- **M2:** ship the first measured, low-risk, switchable optimization with regression coverage.
- **M3:** implement the minimal plugin contract and demonstrate a plugin compiled against API alone.
- **M4+:** experimental chunk I/O and deeper optimizations only after earlier gates. Full region threading and multi-version support are not MVP requirements.

The first public MVP is M0–M3 plus release gates. Do not skip baseline or integrity checks to accelerate the roadmap.
