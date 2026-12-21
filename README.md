# Gabbro

> Not an official Minecraft product. Not approved by or associated with Mojang, Microsoft, or the Better than Adventure! team.

Gabbro is an experimental server-side mod for [Better than Adventure!](https://www.betterthanadventure.net/). The idea is to bring some of what Paper and Lithium do for modern Minecraft to BTA, with a small plugin API eventually.

I'm currently working on server performance. Gabbro uses Babric and Mixin to patch the existing server, so there's no separate server implementation to maintain. I'd like existing BTA clients and worlds to keep working without modification.

## Project status

Gabbro targets BTA 8.0.1 and is experimental. There are no published releases. Publishing this source repository is separate from publishing a downloadable release.

The initial server integration and profiling tools are in place. I've tested the server with an unmodified BTA client, including saving and reopening the world. Loaded-chunk lookup is implemented and off by default. Opt-in server-loop and tick-phase observability is implemented and off by default. A TestKit measurement for the tested workloads is in the [M2.2 findings](docs/benchmarks/m2.2-findings.md). Observability overhead for the tested workloads is in the [observability findings](docs/benchmarks/server-loop-observability-findings.md). Neither is a general performance claim.

There's no plugin API yet.

## Building

You'll need JDK 21 and the following files:

| File | Location |
| --- | --- |
| [BTA 8.0.1 server JAR](https://downloads.betterthanadventure.net/bta-server/release/v8.0.1/bta.v8.0.1.server.jar) | `upstream/jars/bta.v8.0.1.server.jar` |
| [Babric server distribution for 8.0.1](https://github.com/Turnip-Labs/bta-fabric-instance-repo/releases/tag/v8.0.1) | `upstream/babric/8.0.1/bta_fabric_server_8.0.1.zip` |

The build checks these files against `upstream.lock` and `babric.lock`. You'll need to obtain them yourself.

```sh
./gradlew build
```

On Windows, use `.\gradlew.bat` instead of `./gradlew`. The mod JAR is built into `build/libs/`.

Gabbro is compiled for Java 17. Java 21 is the runtime I use for benchmarks; Java 17 has also passed the server smoke tests and a short profiling run.

## Local development

```sh
./gradlew harnessTest
./gradlew check
./gradlew smokeTest
```

`harnessTest` can run without the BTA server files. `check` also verifies the game, loader and mod artifacts. `smokeTest` starts the original server, Babric without Gabbro, Babric with Gabbro twice (cold, then warm on that world), and Gabbro once with observability enabled, then checks their shutdowns.

To start a server and connect a BTA client locally:

```sh
./gradlew profileSession --console=plain
```

Connect to `127.0.0.1:35583`. You can use `profile connected-idle 10 120` in the server console to collect a two-minute JFR recording after a ten-second warmup. The server stays running after the recording finishes.

The development tasks use disposable worlds under `run/`. They aren't intended for hosting a live server.

`clientBenchmark` runs one TestKit session on the Prism backend by default. `headlessClientBenchmark` is the direct-client backend for the same workloads. `clientBenchmarkMatrix` orders those sessions into explicit pairs. `gabbro.bench.backend` selects `prism` or `headless`. Setup is in [TestKit](docs/testkit.md) and [the matrix runner](docs/benchmarks/matrix.md).

`differentialCheck` compares loaded-chunk behavior on disposable worlds. It is a correctness check, not a benchmark. The rules are in [differential testing](docs/differential.md).

## Documentation

- [Contributing](CONTRIBUTING.md)
- [Security](SECURITY.md)
- [Local development](docs/development.md)
- [Project plan](docs/architecture/gabbro-project-plan.md)
- [Babric and Mixin integration](docs/adr/0001-loader-integration.md)
- [Benchmark methodology](docs/benchmarks/methodology.md)
- [Idle server baseline](docs/benchmarks/m2.0-findings.md)
- [Connected-player profiling](docs/benchmarks/m2.1-findings.md)
- [Loaded-chunk lookup](docs/adr/0002-loaded-chunk-lookup.md)
- [M2.2 findings](docs/benchmarks/m2.2-findings.md)
- [Paired benchmark matrix](docs/benchmarks/matrix.md)
- [Differential regression testing](docs/differential.md)
- [Server-loop observability](docs/observability.md)
- [Observability findings](docs/benchmarks/server-loop-observability-findings.md)

## License

Gabbro's original code is licensed under the [MIT License](LICENSE). See [Third-party notices](THIRD_PARTY_NOTICES.md) for separately licensed components.

Gabbro does not distribute Minecraft or BTA game binaries or assets.
