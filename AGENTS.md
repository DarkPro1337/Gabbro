# Gabbro — Agent Instructions

## Scope and sources of truth

These instructions apply repository-wide unless a more specific `AGENTS.md` applies. Gabbro is an unofficial server-side optimization and plugin platform for Better than Adventure! (BTA), inspired by Paper and Lithium. It extends the existing server rather than rewriting Minecraft. Gabbro's original code uses the MIT License. On 15 December 2026 the BTA team clarified that an ordinary mod does not need separate permission to publish its own source under MIT and a separate mod JAR. Players obtain BTA separately. That clarification is not an approval of Gabbro. The project name, `org.gabbromc` namespace, and any distributable release remain unapproved.

- Support the BTA version pinned in `upstream.lock` and the loader pinned in `babric.lock`. Initially support BTA 8.0.1 only.
- Determine the active task from the maintainer's request and associated issue. An issue, roadmap entry, or unblocked dependency does not authorize work by itself.
- Use `README.md` for implementation status, requirements, commands, and verified compatibility; `docs/adr/` for accepted architecture decisions; and `docs/benchmarks/` for measurement definitions and evidence. Inspect the actual code and build before assuming a feature exists.
- Consult relevant sections of `docs/architecture/gabbro-project-plan.md` for design rationale and roadmap. It is the original proposal, not an implemented specification. Prefer accepted decisions and verified behavior over superseded proposals; report material conflicts.
- Preserve compatibility with unmodified BTA clients, existing saves, and original mechanics. Do not require client-side Gabbro. Treat compatibility as unverified until tested for the relevant configuration.

## 1. Agent workflow

1. Inspect the branch, working tree, relevant instructions, issue, build, and affected code. Preserve unrelated changes.
2. Identify the smallest useful increment, invariants, risks, and tests. Obtain approval for changes to public compatibility contracts, licensing, world formats, thread ownership, loaders, network transports, or distribution policy.
3. Implement only the requested scope; add focused regression tests and update affected documentation. Record significant approved architecture decisions as ADRs when useful.
4. Run relevant checks, starting with the smallest. Review the diff for correctness, scope, and prohibited content.
5. Report changes, actual commands/results, skipped checks, limitations, risks, and the next step. Distinguish facts from hypotheses. Stop at the agreed handoff; do not start future milestones without approval.

## 2. Documentation and encoding

- Write tracked documentation, code comments, commit messages, issues, and pull requests in English. Prefer Markdown for repository documentation.
- Use UTF-8 without BOM for tracked text files and GitHub issue/PR bodies. Respect `.gitattributes` and file-specific line endings; do not normalize unrelated files. Preserve `gradlew` as LF text with mode `100755`.
- Preserve Markdown line breaks when submitting multiline content through GitHub CLI. Prefer `--body-file` using UTF-8 without BOM. Verify the stored body when practical.
- Keep proposals, verified status, and historical measurements distinct. Update their authoritative documents when facts change. Do not duplicate changing status, checksums, or benchmark tables here.

### README

Keep README.md short and useful to someone visiting the repository for the first time. Cover the project's purpose, current status, build instructions, and links to documentation.

Update it when user-facing functionality, requirements, or project status changes. Detailed implementation notes, test output, benchmark results, checksums, and milestone progress belong in their respective documents or GitHub issues.

Use plain technical English. Avoid promotional language, unnecessary headings, repeated disclaimers, and generic summaries.

## 3. Upstream analysis

Local, non-distributed inputs:

| Path | Purpose |
| --- | --- |
| `upstream/jars/bta.v8.0.1.server.jar` | Original compile-time and runtime input |
| `upstream/babric/8.0.1/bta_fabric_server_8.0.1.zip` | Pinned Babric dedicated-server distribution |
| `upstream/decompiled/8.0.1/net/minecraft/` | Vineflower-generated reference, if available |

- Use `upstream.lock` and `babric.lock` for artifact paths, versions, hashes, and recorded provenance. A hash identifies bytes, not official provenance or redistribution rights.
- Treat original artifacts and upstream references as read-only. Only explicitly scoped tooling may regenerate references. Never modify the original JAR in place.
- Inspect relevant classes, callers, invariants, and side effects before implementing hooks. Verify names, descriptors, fields, access modifiers, and targets with `javap -p -c -s` or ASM. Never invent a BTA API.
- Decompiled output is approximate and not a compilable source project. Bytecode is authoritative; test behavioral assumptions against the original server. Use Vineflower when needed, retaining the fat JAR for type resolution. Do not decompile unrelated dependencies or introduce analysis tools without need.
- If required inputs are missing or fail verification, report the mismatch and stop affected checks. Do not silently fetch replacements, change versions, or claim success.

## 4. Copyright, licensing, and publication — hard constraints

- Never commit or redistribute original/modified BTA or Minecraft binaries, decompiled source trees, copied game assets, or substantial upstream implementation. Write independent Gabbro code using necessary signatures and minimal integration points. Do not mechanically translate or copy decompiled methods into mixins, tests, or docs.
- Keep prohibited content out of patches, Git history, CI logs, caches, build scans, uploaded artifacts, fixtures, and distributions. Check the staged index and deliverables, including nested archives. `.gitignore` does not untrack existing files.
- Keep local inputs, decompilation tools, patched/extracted runtimes, worlds, raw benchmark data, JFR recordings, credentials, and generated build/IDE state gitignored. Preserve ignore rules for `/upstream/`, `/libs/bta*.jar`, `/decompiled/`, `/patched/`, `/runtime/`, `/run/`, and `/vineflower-*.jar`. Track legitimate Gradle Wrapper files.
- Use the original game JAR as a non-distributed dependency (`compileOnly` where appropriate). Never shade game classes/assets into Gabbro. Obtain runtime/test inputs separately through permitted channels.
- Paper, Folia, Lithium, and similar projects are architectural references, not unrestricted code sources. Verify licenses and preserve required notices before adopting third-party code. Escalate unclear cases.
- Gabbro's original code is under the MIT License, Copyright (c) 2026 Artem Chernykh, adopted 2026-12-13. That license does not relicense third-party material. `gradlew`, `gradlew.bat`, and `gradle/wrapper/gradle-wrapper.jar` remain under the Apache License 2.0; see `THIRD_PARTY_NOTICES.md` and `LICENSES/Apache-2.0.txt`. On 15 December 2026 the BTA team clarified that an ordinary mod does not need separate permission to publish its own source under MIT and a separate mod JAR. Players obtain BTA separately. That clarification is not an approval or refusal of Gabbro. The project name, GitHub organization, domain, and namespace remain open. `org.gabbromc` is provisional, not proof of ownership. Do not imply affiliation with BTA or Mojang, claim that BTA has approved or refused Gabbro, claim legal clearance, or publish a release without approval.

## 5. Architecture and build conventions

- Use the verified Babric/Fabric loader and Mixin integration. Prefer Mixins for game integration; use ASM for inspection or transformations that cannot reasonably use Mixins. Do not introduce a custom loader/bootstrapper without demonstrated need and approval.
- Keep public plugin contracts independent of BTA. Core implements API and depends on internal SPI; version adapters implement SPI and interact with the game. API/core must not import or expose `net.minecraft.*` types. Keep dependency direction explicit and avoid cycles.
- Introduce API, SPI, core, adapters, optimization and tooling modules as actual responsibilities justify them. Do not create empty modules or speculative abstractions to match the proposal.
- Use Java, Gradle Kotlin DSL, the Wrapper, and pinned dependencies. Compile with Java 21 and emit Java 17 bytecode. Distinguish the Gradle JVM from the server runtime. Temurin 21 is the primary benchmark runtime. Java 17 bytecode alone does not prove runtime compatibility. Java 17 has completed `smokeTest` and a five-second idle profile probe. Connected-player workloads have not been run on Java 17. See `docs/development.md` and `docs/benchmarks/m2.1-findings.md`.
- Preserve dependency verification and artifact locks. Use trusted repositories; no dynamic versions, unapproved repositories, or unnecessary dependencies. Do not silently update BTA, Babric, Mixin, Gradle, JVM flags, or runtime requirements.
- Write idiomatic Java with explicit ownership, narrow visibility, and existing formatting conventions. Avoid unnecessary allocations/reflection on hot paths without sacrificing correctness.
- Keep configuration typed and validated. Reject malformed explicit inputs; version persistent formats where needed. Risky behavior must be opt-in. Do not silently migrate worlds or install updates.
- Gradle should orchestrate builds; prefer testable Java tooling for complex process management, sessions, and result validation. Avoid unrelated refactoring.

## 6. Patch and compatibility policy

Every optimization needs a stable ID, measured rationale, feature flag, supported upstream version, exact targets/descriptors, expected match counts, preconditions, documented semantics, and regression coverage. A simple registry/configuration is sufficient initially.

- Prefer small injections and accessors. Justify redirects and full overwrites; avoid fragile ordinal/local-variable captures when stable targets exist.
- Validate mandatory hooks with Mixin `require` and `allow`, plus appropriate debug `expect` checks. Fail fast on mismatch; never silently ignore failed mandatory injections.
- Validate optional features before transformation. Disable the whole incompatible feature before applying it or abort startup. Never continue partially transformed or promise rollback of loaded classes.
- Preserve ordering, exceptions, synchronization, lifecycle, world and protocol semantics unless an explicitly approved change is documented. Test patch-off and patch-on behavior.
- Reject unknown artifacts through the supported verification/launch path. Runtime version checks are not cryptographic verification. Do not claim support for untested upstream versions or arbitrary mod combinations.
- For approved upstream ports, update candidate locks, compare signatures and normalized bytecode, inspect affected hooks/callers, adapt only necessary code, and run relevant build, smoke, integration, API, and benchmark checks. Fingerprints do not prove behavioral equivalence. New upstream versions do not authorize automatic releases.

## 7. Concurrency and world integrity

The server thread owns mutable game state by default. Treat worlds, chunks, entities, inventories, registries, and game-state access from callbacks as thread-confined unless thread safety is established.

- Never move arbitrary ticking or game-state mutations to worker threads, parallel streams, or `CompletableFuture`. Approved background work uses explicit executors, bounded queues, backpressure, cancellation, and controlled shutdown. Do not use the common pool implicitly for game tasks.
- Background tasks use independently owned or immutable data. Publish on the owning thread and revalidate identity, lifecycle, and revisions on commit. Do not block on work requiring the blocked thread to complete.
- Preserve packet order, priority, queue limits, disconnect semantics, and synchronization. Concurrent collections alone do not make compound operations safe.
- Async chunk I/O is experimental, not mandatory MVP. Use owner-thread snapshots, bounded queues, revision-aware writes, error handling, and save/stop flush. Never acknowledge a save or clear dirty state before its successful write. Test load/save/unload races and recovery; do not promise crash durability without verifying storage semantics.
- Parallel generation must preserve seed/RNG behavior, neighbor dependencies, decoration order, lighting, and publication invariants. Region threading, major lighting rewrites, and transport replacement remain deferred research.
- Use isolated disposable servers/worlds for destructive tests. Bind unauthenticated development servers to loopback. Back up before any approved migration; never test destructively against a real world.

## 8. Performance and benchmark policy

Static inspection identifies candidates, not measured bottlenecks. Select optimizations using representative workload evidence rather than predetermined rankings or complexity alone.

- Follow `docs/benchmarks/methodology.md` and approved successors. Preserve metric definitions or explicitly version/document changes. Never reinterpret historical results silently.
- Compare equivalent workloads using the same JDK, flags, GC, heap, hardware, fixture, seed, view distance, and relevant settings. Warm up, repeat runs, and use independent JVMs for formal comparisons. Avoid competing benchmark processes.
- Compare only equivalently measured metrics. Original BTA and plain Babric lack Gabbro's `doTick()` instrumentation; compare patch-off/on using equivalent instrumentation for optimization claims.
- Separate active MSPT from wall-clock throughput and external loop work. Retain slow ticks, stalls, and overshoot. Measure latency percentiles, max, over-budget counts, effective TPS, CPU, allocations, GC, heap/RSS, and subsystem metrics as appropriate. State percentile sample scope; distinguish missing telemetry from zero events.
- Separate startup, warmup, steady-state work, and shutdown when interpreting profiles. Use JFR or justified alternatives; JMH does not replace end-to-end tests. Document profiling overhead and workload limitations. Interactive multi-window sessions are exploratory, not independent formal repetitions.
- Preserve unique session evidence, revision/dirty status, hashes, JVM/configuration, fixture identity, and completion status. Validate fixture provenance and copies. Never overwrite earlier sessions or treat incomplete runs as successful. Raw evidence remains local and ignored.
- Use unit tests and short targeted diagnostics for routine development; run formal repetitions/full matrices when required by the change or acceptance criteria. Do not weaken checks, shorten formal measurements silently, or change inputs for convenience. Documentation-only changes need no runtime benchmarks.
- Keep instrumentation bounded and inexpensive; avoid per-tick logging, unbounded labels, and sensitive player data. Do not reintroduce pooling, change tick frequency, replace subsystems, or add lock-free structures without evidence and preserved semantics.
- Never invent measurements, speedups, or thresholds. Preliminary idle observations do not establish loaded-server performance or a statistical regression gate.

## 9. Plugin API contract

The early API is experimental until declared stable. No Bukkit/Paper binary compatibility goal. Use Gabbro-owned handles, IDs/registry keys, and interfaces instead of game internals.

- Initial scope: manifest, dependencies, lifecycle, player/chat/block events, commands, event priorities/cancellation, permissions, and explicit server-thread/async scheduling. Start with minimal read-only world/player handles; add mutations later.
- Reuse verified Brigadier integration through the adapter; no parallel command dispatcher without need.
- Plugins compile against the public API alone. Version API separately from upstream and verify promised binary compatibility (japicmp, Revapi, or equivalent).
- Isolate dependencies and ordinary handler exceptions where safe; do not swallow fatal JVM errors. Validate manifests/graphs; clean up tasks, listeners, and resources on disable. Plugins are trusted in-process code, not sandboxed. MVP updates require restart; no hot-reload guarantees.

## 10. Testing and release gates

Use JUnit 5 and isolated integration harnesses. Add relevant regression tests for fixes/optimizations where feasible. Prefer deterministic tests, synchronization primitives, and bounded waits over arbitrary sleeps.

- Use `./gradlew` (Unix) or `./gradlew.bat` (Windows). Consult README and the build for actual tasks. `harnessTest` is portable without the game JAR; `check` also verifies local artifacts and Gabbro's JAR; `smokeTest` exercises server lifecycle with local inputs.
- Test startup/stop, unmodified-client connection, chat/commands, chunks, dimensions, entities/blocks, save/restart, and plugin lifecycle as relevant. Persistence/threading changes require relevant failure, cancellation, ordering, race, and recovery tests.
- Compilation, portable CI, or exit code zero alone do not prove successful runtime behavior or persistence. Validate lifecycle markers, known failure paths, and saved state. Distinguish manual observations from automated tests.
- Report actual test scope/revision, missing inputs, skipped/failed checks, and unverified compatibility. Never claim tests that did not run or imply portable CI verifies upstream-dependent runtime behavior.
- Release gates: verified upstream/loader/JDK, required hooks, functional and save tests, promised API compatibility, benchmark evidence for performance claims, and artifact/license review. Complete required milestones and release criteria. Obtain explicit approval for tags, releases, visibility changes, and distribution. No automatic publishing.

## 11. Git and GitHub workflow

### Branches, merges, and signatures

- `main` holds accepted stable milestone/release snapshots; `dev` is the integration branch. Create short-lived feature/fix/experimental branches from the latest `dev`, normally updated from `origin/dev`. Do not reuse a squash-merged branch.
- Squash short-lived branches into `dev`. Use merge commits for `dev` into `main` to preserve shared ancestry. Keep `dev` linear; do not routinely merge `main` integration merge commits back into it. Escalate divergence or hotfixes requiring a different strategy.
- Delete short-lived remote branches after integration when authorized, or use configured automatic deletion. Never delete `main` or `dev`. Verify no unpublished work before deleting local squash-merged branches.
- Use [Conventional Commits](https://www.conventionalcommits.org/) for commits, PR titles, and resulting squash messages. Sign local commits with the existing SSH signer. GitHub-generated merge/squash commits use GitHub signing where available, not the original feature signatures. Verify signatures and respect repository rules.
- Stage only intended paths; inspect the staged diff. Never blindly stage the entire tree. Keep prohibited content and credentials out of commits.
- Never bypass signing or protections, change credentials, rewrite published history, force-push, reset/clean destructively, or change settings without explicit authorization. Commit, push, merge, branch deletion, and publication require authorization; task completion alone does not grant it.

### Pull requests and issues

- Use `.github/PULL_REQUEST_TEMPLATE.md`. Include actual validation, tested revision where relevant, compatibility risks, performance evidence or N/A, and limitations. Mark non-applicable checks `N/A`.
- Associate non-trivial work with relevant existing issue(s) and milestone. Apply relevant labels. Avoid duplicates and redundant status, priority, or milestone labels; keep tracking lightweight.
- Link related issues accurately. Close issues only after acceptance criteria are met and changes integrated, with authorization. Closing keywords do not automatically close issues on PRs targeting `dev` instead of the default branch.
- Do not create, update, close, merge, or publish GitHub resources outside the authorized scope. A request to prepare code or review a PR does not authorize posting comments/reviews or changing repository settings.
