# Contributing to Gabbro

Gabbro is an unofficial server-side mod for Better than Adventure! 8.0.1. It is not an official Minecraft product and is not approved by or associated with Mojang, Microsoft, or the Better than Adventure! team.

The project is experimental. It targets BTA 8.0.1, has no published releases, and has no plugin API. Gabbro's original code is under the MIT License. It does not distribute Minecraft or BTA game binaries, decompiled code, or game assets.

## Development setup

Install JDK 21. The build emits Java 17 bytecode. Obtain the BTA server JAR and Babric distribution yourself and place them where `README.md` describes. The build verifies those files and does not download them.

```sh
./gradlew harnessTest
./gradlew check
./gradlew smokeTest
```

On Windows, use `.\gradlew.bat`. `harnessTest` does not need the game JAR. `check` also verifies the local game, loader, and Gabbro JAR. `smokeTest` starts disposable servers on loopback.

## Git workflow

- Branch from the latest `dev`.
- Use [Conventional Commits](https://www.conventionalcommits.org/) for commit and pull request titles.
- Open pull requests against `dev`. Feature and fix branches are squash-merged.
- `dev` is integrated into `main` with a merge commit.
- Do not commit game JARs, decompiled sources, world saves, JFR recordings, credentials, or local benchmark evidence.
- The maintainer signs local commits. GitHub signs squash and merge commits it creates.

## Licensing

Keep Gabbro's own code under the MIT License and preserve `THIRD_PARTY_NOTICES.md`. Do not copy BTA, Minecraft, or decompiled implementation into patches, tests, or documentation. `org.gabbromc` is a provisional package name, not proof of namespace ownership.

Report unpublished vulnerabilities as described in [SECURITY.md](SECURITY.md).
