# Contributing

Gabbro is an experimental server-side mod for Better than Adventure! 8.0.1. The [README](README.md) describes what is implemented, what is still planned, and the project disclaimer.

## Setup

Install JDK 21. The build emits Java 17 bytecode. Place the BTA server JAR and the Babric distribution where the README describes. The build checks those files and does not download them.

[Local development](docs/development.md) explains the server tasks, the disposable worlds under `run/`, and what a passing smoke run does and does not prove.

## Testing

Start here when you do not have the game files:

```sh
./gradlew harnessTest
```

On Windows, use `.\gradlew.bat`.

With the local BTA and Babric files in place:

```sh
./gradlew check
./gradlew smokeTest
./gradlew differentialCheck
```

`check` verifies those files and the Gabbro JAR. `smokeTest` checks that disposable servers start and shut down. It does not connect a client. `differentialCheck` checks loaded-chunk behavior on disposable worlds, including saved state. The rules are in [differential testing](docs/differential.md).

## Pull requests

Branch from the latest `dev`. Use a [Conventional Commit](https://www.conventionalcommits.org/) title for the commit and the pull request. Open the pull request against `dev`.

Feature and fix branches are squash-merged. `dev` is merged into `main` with a merge commit.

Leave game JARs, decompiled sources, world saves, JFR recordings, credentials, and local benchmark evidence out of the commit.

## Licensing

Code written for Gabbro is under the [MIT License](LICENSE).

The Gradle Wrapper stays under the Apache License 2.0. Do not relicense these files:

- `gradlew`
- `gradlew.bat`
- `gradle/wrapper/gradle-wrapper.jar`

Their notices are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Do not copy BTA, Minecraft, or decompiled game code into patches, tests, or documentation, and do not add game binaries or assets to the repository.

To report a vulnerability, follow [SECURITY.md](SECURITY.md).
