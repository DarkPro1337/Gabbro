package org.gabbromc.gabbro.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PreparedWorldTest {
    private static final String UPSTREAM = "8a148b80ee71f54c328a5a0b9d4859ed6ff5310d3317405a14e74357da940106";
    private static final String OTHER = "0000000000000000000000000000000000000000000000000000000000000001";
    private static final String LEVEL = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";

    @Test
    void publishesOnlyAMatchingNonEmptyFixture() {
        String record = record(UPSTREAM, LEVEL, "42");
        assertEquals("ok", PreparedWorld.acceptance(record, UPSTREAM, "gabbro-m2", "10", "2", "true", LEVEL, "42"));
        assertTrue(PreparedWorld.acceptance(record, OTHER, "gabbro-m2", "10", "2", "true", LEVEL, "42").startsWith("reject:"));
        assertTrue(PreparedWorld.acceptance(record(UPSTREAM, LEVEL, "0"), UPSTREAM, "gabbro-m2", "10", "2", "true", LEVEL, "0").contains("empty"));
        assertTrue(PreparedWorld.acceptance("status=preparing\n", UPSTREAM, "gabbro-m2", "10", "2", "true", LEVEL, "42").startsWith("reject:"));
    }

    @Test
    void copiedWorldMustMatchTheFixture(@TempDir Path temp) throws Exception {
        Path source = temp.resolve("source");
        Path destination = temp.resolve("destination");
        Files.createDirectories(source);
        Files.writeString(source.resolve("level.dat"), "world");
        Files.createDirectories(source.resolve("region"));
        Files.writeString(source.resolve("region/r.0.0.mcr"), "chunk");
        copy(source, destination);
        PreparedWorld.requireCopiedWorld(source.toString(), destination.toString());

        Files.writeString(destination.resolve("level.dat"), "changed");
        assertThrows(
                IllegalArgumentException.class,
                () -> PreparedWorld.requireCopiedWorld(source.toString(), destination.toString()));
    }

    @Test
    void existingSessionIsLeftInPlace(@TempDir Path temp) throws Exception {
        Path session = temp.resolve("session");
        SessionPaths.createFresh(session.toString());
        Path marker = session.resolve("summary.tsv");
        Files.writeString(marker, "kept\n");
        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> SessionPaths.createFresh(session.toString()));
        assertTrue(failure.getMessage().contains("refusing to replace"));
        assertEquals("kept\n", Files.readString(marker));
    }

    private static String record(String upstream, String levelHash, String bytes) {
        return """
                status=published
                upstreamSha256=%s
                seed=gabbro-m2
                viewDistance=10
                difficulty=2
                spawnMonsters=true
                levelDatSha256=%s
                levelDatBytes=%s
                """.formatted(upstream, levelHash, bytes);
    }

    private static void copy(Path source, Path destination) throws Exception {
        try (var walk = Files.walk(source)) {
            walk.forEach(path -> {
                try {
                    Path target = destination.resolve(source.relativize(path).toString());
                    if (Files.isDirectory(path)) {
                        Files.createDirectories(target);
                    } else {
                        Files.createDirectories(target.getParent());
                        Files.copy(path, target);
                    }
                } catch (Exception exception) {
                    throw new IllegalStateException(exception);
                }
            });
        }
    }
}
