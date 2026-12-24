package org.gabbromc.gabbro.harness;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Provenance and copy checks for the warm-world fixture. A fixture is reusable only when its
 * published record matches the current upstream hash and world-generation inputs, and {@code level.dat}
 * is non-empty and unchanged. This type does not delete fixtures.
 */
public final class PreparedWorld {
    private PreparedWorld() {
    }

    public static String acceptance(
            String propertiesText,
            String upstreamSha256,
            String seed,
            String viewDistance,
            String difficulty,
            String spawnMonsters,
            String levelDatSha256,
            String levelDatBytes) {
        try {
            requirePublished(
                    propertiesText,
                    upstreamSha256,
                    seed,
                    viewDistance,
                    difficulty,
                    spawnMonsters,
                    levelDatSha256,
                    levelDatBytes);
            return "ok";
        } catch (IllegalArgumentException exception) {
            String message = exception.getMessage() == null ? "rejected" : exception.getMessage();
            return "reject: " + message.replace('\r', ' ').replace('\n', ' ');
        }
    }

    public static void requirePublished(
            String propertiesText,
            String upstreamSha256,
            String seed,
            String viewDistance,
            String difficulty,
            String spawnMonsters,
            String levelDatSha256,
            String levelDatBytes) {
        Properties properties = load(propertiesText);
        requireEqual(properties, "status", "published");
        requireEqual(properties, "upstreamSha256", normalizeSha(upstreamSha256, "upstream SHA-256"));
        requireEqual(properties, "seed", token(seed, "seed"));
        requireEqual(properties, "viewDistance", token(viewDistance, "view-distance"));
        requireEqual(properties, "difficulty", token(difficulty, "difficulty"));
        requireEqual(properties, "spawnMonsters", bool(spawnMonsters));
        long bytes = parseBytes(levelDatBytes);
        if (bytes <= 0) {
            throw new IllegalArgumentException("level.dat is missing or empty");
        }
        requireEqual(properties, "levelDatBytes", Long.toString(bytes));
        requireEqual(properties, "levelDatSha256", normalizeSha(levelDatSha256, "level.dat SHA-256"));
    }

    public static void requireCopiedWorld(String sourcePath, String destinationPath) {
        Path source = Path.of(sourcePath).toAbsolutePath().normalize();
        Path destination = Path.of(destinationPath).toAbsolutePath().normalize();
        if (source.equals(destination)) {
            throw new IllegalArgumentException("world copy source and destination are the same directory");
        }
        Map<String, String> sourceFiles = fingerprint(source);
        Map<String, String> destinationFiles = fingerprint(destination);
        if (sourceFiles.isEmpty()) {
            throw new IllegalArgumentException("prepared world has no files");
        }
        if (!sourceFiles.containsKey("level.dat")) {
            throw new IllegalArgumentException("prepared world is missing level.dat");
        }
        if (!sourceFiles.equals(destinationFiles)) {
            throw new IllegalArgumentException("copied world does not match the prepared fixture");
        }
        try {
            if (Files.size(destination.resolve("level.dat")) <= 0) {
                throw new IllegalArgumentException("copied level.dat is empty");
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("copied level.dat is unreadable");
        }
    }

    private static Map<String, String> fingerprint(Path root) {
        if (!Files.isDirectory(root)) {
            throw new IllegalArgumentException("world directory is missing");
        }
        Map<String, String> files = new LinkedHashMap<>();
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(Files::isRegularFile).sorted(Comparator.comparing(path -> relative(root, path))).forEach(path -> {
                String name = relative(root, path);
                files.put(name, sha256(path));
            });
        } catch (IOException exception) {
            throw new IllegalArgumentException("world directory is unreadable");
        }
        return files;
    }

    private static String relative(Path root, Path path) {
        String name = root.relativize(path).toString().replace('\\', '/');
        if (name.isBlank() || name.startsWith("/") || name.equals("..") || name.startsWith("../") || name.contains("/../")) {
            throw new IllegalArgumentException("world file escapes its directory");
        }
        return name;
    }

    private static String sha256(Path path) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(Files.readAllBytes(path));
            byte[] hash = digest.digest();
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (IOException | NoSuchAlgorithmException exception) {
            throw new IllegalArgumentException("world file is unreadable");
        }
    }

    private static Properties load(String text) {
        Properties properties = new Properties();
        try {
            properties.load(new StringReader(text == null ? "" : text));
        } catch (IOException exception) {
            throw new IllegalArgumentException("fixture record is not readable");
        }
        return properties;
    }

    private static void requireEqual(Properties properties, String key, String expected) {
        String actual = properties.getProperty(key);
        if (actual == null || !actual.trim().equals(expected)) {
            throw new IllegalArgumentException(key + " does not match the current inputs");
        }
    }

    private static String normalizeSha(String value, String name) {
        if (value == null || !value.trim().matches("[0-9a-fA-F]{64}")) {
            throw new IllegalArgumentException(name + " is not a SHA-256");
        }
        return value.trim().toLowerCase();
    }

    private static String token(String value, String name) {
        if (value == null || !value.trim().matches("[A-Za-z0-9._-]{1,64}")) {
            throw new IllegalArgumentException(name + " is not a fixture input");
        }
        return value.trim();
    }

    private static String bool(String value) {
        if (value == null) {
            throw new IllegalArgumentException("spawn-monsters is not a fixture input");
        }
        String trimmed = value.trim();
        if (!trimmed.equals("true") && !trimmed.equals("false")) {
            throw new IllegalArgumentException("spawn-monsters is not a fixture input");
        }
        return trimmed;
    }

    private static long parseBytes(String raw) {
        if (raw == null || !raw.trim().matches("[0-9]{1,18}")) {
            throw new IllegalArgumentException("level.dat size is not a number");
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("level.dat size is not a number");
        }
    }
}
