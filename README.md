# Gabbro

Gabbro is an experimental server-side mod for [Better than Adventure!](https://www.betterthanadventure.net/), focused on performance, observability, and a future plugin API.

Inspired by Paper and Lithium, Gabbro extends the existing dedicated server through Babric and Mixin rather than replacing it. Its goal is to improve server performance while preserving compatibility with existing BTA clients and worlds.

## Features

- **Loaded-chunk optimization** — an alternative lookup implementation with measured MSPT improvements in tested TestKit workloads.
- **Observability** — opt-in server-loop and tick-phase measurements for diagnosing performance bottlenecks.
- **Benchmarking** — reproducible server benchmarks with automated connected-player workloads and Linux x86_64 headless client support.
- **Regression testing** — differential verification of loaded-chunk behavior and saved block state.

## Project status

Gabbro currently targets **Better than Adventure! 8.0.1** and remains experimental.

Performance optimizations and detailed observability are disabled by default. Existing BTA clients do not need to install Gabbro.

The plugin API is planned but not yet implemented. There are no published releases.

See the [benchmark findings](docs/benchmarks/m2.2-findings.md) and [project plan](docs/architecture/gabbro-project-plan.md) for more information.

## Building

Requirements:

- JDK 21
- [BTA 8.0.1 server JAR](https://downloads.betterthanadventure.net/bta-server/release/v8.0.1/bta.v8.0.1.server.jar)
- [Babric server distribution for BTA 8.0.1](https://github.com/Turnip-Labs/bta-fabric-instance-repo/releases/tag/v8.0.1)

Proprietary upstream artifacts must be supplied locally. The build does not download them.

Place the downloaded files at:

| File | Location |
| --- | --- |
| BTA server JAR | `upstream/jars/bta.v8.0.1.server.jar` |
| Babric server distribution | `upstream/babric/8.0.1/bta_fabric_server_8.0.1.zip` |

```sh
./gradlew build
```

On Windows, use `.\gradlew.bat`.

The resulting mod JAR is located in `build/libs/`. Upstream artifacts are verified against the repository's lock files.

Gabbro targets Java 17 bytecode. Java 21 is the primary tested server runtime. Java 17 has completed `smokeTest` and a five-second idle profile probe. Connected-player workloads have not been run on Java 17.

## Documentation

- [Local development](docs/development.md)
- [Project plan](docs/architecture/gabbro-project-plan.md)
- [Benchmark methodology](docs/benchmarks/methodology.md)
- [Performance findings](docs/benchmarks/m2.2-findings.md)
- [TestKit](docs/testkit.md)
- [Observability](docs/observability.md)
- [Differential testing](docs/differential.md)

## Contributing

Contributions, bug reports, and performance findings are welcome.

See [CONTRIBUTING.md](CONTRIBUTING.md) for development guidelines and [SECURITY.md](SECURITY.md) for vulnerability reporting.

## License

Gabbro's original code is licensed under the [MIT License](LICENSE). See [third-party notices](THIRD_PARTY_NOTICES.md) for separately licensed components.

Gabbro does not distribute Minecraft or BTA game binaries, decompiled sources, or assets.

**Not an official Minecraft product. Not approved by or associated with Mojang, Microsoft, or the Better than Adventure! team.**
