package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The official BTA client instance declares {@code compatibleJavaMajors} of 17.
 * Prism refuses a newer runtime. The benchmark server stays on its own JVM.
 */
final class ClientJava {
    private ClientJava() {
    }

    static Path resolve(Path serverJava, String configured) {
        if (configured != null && !configured.isBlank()) {
            return require17(Path.of(configured));
        }
        List<Path> roots = new ArrayList<>();
        Path serverHome = jdkHome(serverJava);
        if (serverHome != null && serverHome.getParent() != null) {
            roots.add(serverHome.getParent());
        }
        add(roots, System.getenv("ProgramFiles"), "Eclipse Adoptium");
        add(roots, System.getenv("ProgramFiles"), "Java");
        add(roots, System.getenv("ProgramFiles"), "Microsoft");
        add(roots, System.getenv("ProgramFiles(X86)"), "Eclipse Adoptium");
        String local = System.getenv("LOCALAPPDATA");
        if (local != null && !local.isBlank()) {
            roots.add(Path.of(local, "Programs", "Eclipse Adoptium"));
        }
        for (Path root : roots) {
            Path found = scan(root);
            if (found != null) {
                return found;
            }
        }
        throw new IllegalArgumentException(
                "The official BTA client instance accepts Java 17 only. "
                        + "Set -Pgabbro.bench.clientJava to a Java 17 javaw.");
    }

    static Path scan(Path root) {
        if (root == null || !Files.isDirectory(root)) {
            return null;
        }
        try (var listing = Files.list(root)) {
            return listing
                    .filter(Files::isDirectory)
                    .filter(path -> path.getFileName().toString().startsWith("jdk-17"))
                    .sorted(Comparator.comparing((Path path) -> path.getFileName().toString()).reversed())
                    .map(ClientJava::javaw)
                    .filter(path -> path != null && isJava17(path))
                    .findFirst()
                    .orElse(null);
        } catch (IOException exception) {
            return null;
        }
    }

    static Path require17(Path configured) {
        Path executable = Files.isDirectory(configured) ? javaw(configured) : preferJavaw(configured);
        if (executable == null || !Files.isRegularFile(executable) || !isJava17(executable)) {
            throw new IllegalArgumentException("gabbro.bench.clientJava must be a Java 17 runtime: " + configured);
        }
        return executable;
    }

    private static Path preferJavaw(Path executable) {
        if (executable == null || executable.getFileName() == null) {
            return executable;
        }
        String name = executable.getFileName().toString();
        if (name.startsWith("javaw")) {
            return executable;
        }
        String replacement = name.startsWith("java") ? name.replace("java", "javaw") : name;
        Path javaw = executable.resolveSibling(replacement);
        return Files.isRegularFile(javaw) ? javaw : executable;
    }

    private static Path javaw(Path home) {
        Path bin = home.resolve("bin");
        for (String name : List.of("javaw.exe", "javaw", "java.exe", "java")) {
            Path candidate = bin.resolve(name);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static Path jdkHome(Path executable) {
        if (executable == null || executable.getParent() == null) {
            return null;
        }
        return executable.getParent().getParent();
    }

    static boolean isJava17(Path executable) {
        Path home = jdkHome(executable);
        if (home == null) {
            return false;
        }
        Path release = home.resolve("release");
        if (!Files.isRegularFile(release)) {
            return false;
        }
        try {
            String text = Files.readString(release);
            return text.contains("JAVA_VERSION=\"17.") || text.contains("JAVA_VERSION=\"17\"");
        } catch (IOException exception) {
            return false;
        }
    }

    private static void add(List<Path> roots, String programFiles, String child) {
        if (programFiles == null || programFiles.isBlank()) {
            return;
        }
        roots.add(Path.of(programFiles, child));
    }
}
