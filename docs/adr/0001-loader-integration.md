# ADR 0001: Babric loader integration

Status: accepted for the M1 server mod. M2 has not started.

## Context

Gabbro targets the pinned BTA 8.0.1 dedicated server JAR and must stay a server-side addition. The official Babric server distribution for that version is `bta_fabric_server_8.0.1.zip` from Turnip-Labs/bta-fabric-instance-repo tag v8.0.1. Its SHA-256 is `91b2d1a06d4f35fa8ae5bfeedbcd12147dd28e4879abb15c684bd3e4be7224d1`.

## Decision

Launch the dedicated server with that distribution's `fabric-server-launch.jar`. Its manifest main class is `net.fabricmc.loader.impl.launch.server.FabricServerLauncher`, and `launch.mainClass` is `net.fabricmc.loader.impl.launch.knot.KnotServer`. The working directory's game JAR must be named `server.jar`.

The `server.jar` entry inside the verified zip has the same size and SHA-256 as `upstream/jars/bta.v8.0.1.server.jar` (`8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106`). Gradle copies the pinned JAR into the run directory after hashing the zip. It does not replace the pinned artifact, and it does not trust a previously extracted library tree. Each Babric run deletes its work directory and extracts `fabric-server-launch.jar` and `libraries/` from the hashed zip.

Compilation uses `javac --release 17` against the pinned JAR, `net.fabricmc:fabric-loader:0.18.4-bta.11`, and `net.fabricmc:sponge-mixin:0.17.0+mixin.0.8.7`. Mixin `remap` is false. The selectors are the bytecode names `doTick()V` and `stopServer()V`. Fabric Loom is not used. BTA 8.0.1 dedicated-server classes are unobfuscated, so there is no mapping set to apply.

HalpLibe is not a loader requirement. The zip contains `mods/halplibe-6.2.0+8.0.1.jar`. The example mod can depend on it. Gabbro does not. Runtime extraction skips `mods/`. A plain Babric start with an empty `mods/` directory is part of `smokeTest`.

The loader's game id is `minecraft`, and the builtin mod version is the normalized game version. For this JAR that version is `8.0.1`. `fabric.mod.json` depends on `minecraft` `8.0.1`, which rejects a different loader-reported version when the mod is dropped into `mods/` by hand. Gabbro also refuses to initialize when `Global.VERSION` is not `8.0.1`. Both checks compare version strings. Neither hashes the JAR. SHA-256 verification stays in Gradle (`verifyUpstream` and `verifyBabric`) and runs before compilation against the game JAR.

The tested server JVM is the Gradle Java 21 toolchain, normally Temurin 21. JDK 17 is the version BTA documents and is installed in this workspace. A Java 17 server run has not been executed.

`MinecraftServer.main` constructs `new Thread(server, "Server thread")` and starts it. The Fabric entrypoint runs on the launcher thread before that. Gabbro treats the thread that enters `doTick()` as the owner of the tick and of `stopServer()`.

## Consequences

- A manual install on a BTA build whose loader does not report `minecraft` `8.0.1` fails before the mod runs.
- A repackaged JAR that still reports version `8.0.1` passes the mod metadata check. Only the Gradle hash checks reject it.
- The mod metadata environment is `server`. That does not prove an unmodified BTA client can connect. No client connection has been run.
- Loom and HalpLibe stay out of the build unless a later change demonstrates they are required.
