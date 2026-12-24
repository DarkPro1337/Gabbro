package org.gabbromc.gabbro.harness;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SessionManifestTest {
    @Test
    void unavailableGitMetadataIsExplicit() {
        String rendered = SessionManifest.render(draft("unavailable", "unavailable", "pending", "unavailable"));
        assertTrue(rendered.contains("gitRevision=unavailable"));
        assertTrue(rendered.contains("gitDirty=unavailable"));
    }

    @Test
    void zeroIsNotAGitRevisionOrAFixtureHash() {
        assertThrows(IllegalArgumentException.class, () -> SessionManifest.render(draft("0", "false", "pending", "unavailable")));
        assertThrows(
                IllegalArgumentException.class,
                () -> SessionManifest.render(draft("0123456789abcdef", "false", "pending", "0")));
        String published = SessionManifest.render(draft(
                "0123456789abcdef",
                "true",
                "20261212T010203004Z-abcd1234-prep",
                "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"));
        assertTrue(published.contains("status=incomplete"));
    }

    @Test
    void interactiveManifestNamesEachWindowInsteadOfTheFormalDefaults() {
        String numeric = draft("0123456789abcdef", "false", "pending", "unavailable")
                .replace("mode=formal", "mode=interactive")
                .replace("windows=none", "windows=5:15,0:15")
                .replace("configs=original,babric,gabbro", "configs=gabbro")
                .replace("scenario=both", "scenario=warm");
        assertThrows(IllegalArgumentException.class, () -> SessionManifest.render(numeric));
        String interactive = numeric
                .replace("warmupSeconds=5", "warmupSeconds=per-window")
                .replace("measureSeconds=15", "measureSeconds=per-window");
        assertTrue(SessionManifest.render(interactive).contains("windows=5:15,0:15"));
    }

    private static String draft(String revision, String dirty, String fixture, String fixtureHash) {
        return """
                status=incomplete
                startedUtc=2026-12-12T01:02:03.004Z
                gitRevision=%s
                gitDirty=%s
                upstreamSha256=8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106
                babricSha256=91b2d1a06d4f35fa8ae5bfeedbcd12147dd28e4879abb15c684bd3e4be7224d1
                jvmVersion=openjdk version "21.0.4"
                jvmArguments=-Xms1G -Xmx1G
                warmupSeconds=5
                measureSeconds=15
                runs=1
                scenario=both
                jfr=false
                configs=original,babric,gabbro
                mode=formal
                windows=none
                loadedChunkLookup=false
                observabilityLoop=false
                observabilityPhases=false
                observabilityPeriodic=false
                observabilityReportSeconds=60
                fixtureSetupMs=0
                seed=gabbro-m2
                viewDistance=10
                difficulty=2
                spawnMonsters=true
                fixture=%s
                fixtureLevelDatSha256=%s
                """.formatted(revision, dirty, fixture, fixtureHash);
    }
}
