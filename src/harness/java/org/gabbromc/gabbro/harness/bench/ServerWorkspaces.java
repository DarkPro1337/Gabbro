package org.gabbromc.gabbro.harness.bench;

import java.nio.file.Path;

/** Fixture copies and Babric extraction used by differential cases. The copy rules stay in {@link BenchmarkFiles}. */
public final class ServerWorkspaces {
    private ServerWorkspaces() {
    }

    public static void extractRuntime(Path zip, Path workDir) {
        BenchmarkFiles.extractRuntime(zip, workDir);
    }

    public static void copyWorld(Path source, Path destination) {
        BenchmarkFiles.copyWorld(source, destination);
    }

    public static void writeServerProperties(Path workDir, String port) {
        BenchmarkFiles.writeServerProperties(workDir, port);
    }

    public static String sha256(Path file) {
        return BenchmarkFiles.sha256(file);
    }
}
