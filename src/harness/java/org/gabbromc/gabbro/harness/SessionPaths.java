package org.gabbromc.gabbro.harness;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Creates a benchmark directory and refuses to replace one that already exists. */
public final class SessionPaths {
    private SessionPaths() {
    }

    public static void createFresh(String path) {
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("session path is missing");
        }
        Path dir = Path.of(path);
        if (Files.exists(dir)) {
            throw new IllegalStateException("refusing to replace existing benchmark session " + path);
        }
        try {
            Files.createDirectories(dir);
        } catch (IOException exception) {
            throw new IllegalStateException("could not create benchmark session " + path);
        }
    }
}
