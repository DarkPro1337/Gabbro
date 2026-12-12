package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Enumeration;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.gabbromc.gabbro.harness.PreparedWorld;
import org.gabbromc.gabbro.harness.RunChecks;

/** Files, hashes, and log text used by the benchmark driver. */
final class BenchmarkFiles {
    private BenchmarkFiles() {
    }

    static String read(Path file) {
        if (!Files.isRegularFile(file)) {
            return "";
        }
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read " + file);
        }
    }

    static void write(Path file, String text) {
        try {
            Path parent = file.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(file, text, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not write " + file);
        }
    }

    static void append(Path file, String text) {
        try {
            Files.writeString(
                    file,
                    text,
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not write " + file);
        }
    }

    static String sha256(Path file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream input = Files.newInputStream(file)) {
                byte[] buffer = new byte[1024 * 1024];
                while (true) {
                    int read = input.read(buffer);
                    if (read < 0) {
                        break;
                    }
                    digest.update(buffer, 0, read);
                }
            }
            byte[] hash = digest.digest();
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(String.format("%02x", value));
            }
            return hex.toString();
        } catch (IOException | NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Could not hash " + file);
        }
    }

    static String tail(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String[] lines = text.split("\\R", -1);
        int from = Math.max(0, lines.length - 40);
        return String.join("\n", java.util.Arrays.copyOfRange(lines, from, lines.length));
    }

    static String explain(Path logFile, RuntimeException failure) {
        String message = failure.getMessage() == null ? "verification failed" : failure.getMessage();
        if (message.contains("--- log tail ---")) {
            return message;
        }
        String log = Files.isRegularFile(logFile) ? read(logFile) : "";
        return message + "\nSee " + logFile + "\n--- log tail ---\n" + tail(log);
    }

    static int count(String text, String token) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int count = 0;
        int from = 0;
        while (from <= text.length()) {
            int at = text.indexOf(token, from);
            if (at < 0) {
                return count;
            }
            count++;
            from = at + token.length();
        }
        return count;
    }

    static String lineAt(String text, String token, int occurrence) {
        int seen = 0;
        int from = 0;
        while (from <= text.length()) {
            int at = text.indexOf(token, from);
            if (at < 0) {
                break;
            }
            seen++;
            if (seen == occurrence) {
                int lineStart = text.lastIndexOf('\n', Math.max(0, at - 1));
                lineStart = lineStart < 0 ? 0 : lineStart + 1;
                int lineEnd = text.indexOf('\n', at);
                String line = lineEnd < 0 ? text.substring(lineStart) : text.substring(lineStart, lineEnd);
                return line.trim();
            }
            from = at + token.length();
        }
        throw new IllegalArgumentException("Benchmark line " + occurrence + " is missing");
    }

    static String field(String line, String key) {
        String value = optionalField(line, key);
        if (value == null) {
            throw new IllegalArgumentException("Benchmark line is missing " + key + ": " + line);
        }
        return value;
    }

    static String optionalField(String line, String key) {
        Matcher matcher = Pattern.compile("(?:^|\\s)" + Pattern.quote(key) + "=(\\S+)").matcher(line);
        if (!matcher.find()) {
            return null;
        }
        return matcher.group(1);
    }

    static String sanitize(String value) {
        if (value == null) {
            return "unavailable";
        }
        String cleaned = value.replace('\\', '/').replace('\r', ' ').replace('\n', ' ').trim();
        return cleaned.isBlank() ? "unavailable" : cleaned;
    }

    static String command(Path directory, long timeoutSeconds, String... command) {
        Process process = null;
        try {
            process = new ProcessBuilder(command)
                    .directory(directory.toFile())
                    .redirectErrorStream(true)
                    .start();
            String text = capture(process, timeoutSeconds);
            if (text == null || process.exitValue() != 0) {
                return null;
            }
            return text.trim();
        } catch (Exception exception) {
            stop(process);
            return null;
        }
    }

    static String javaVersion(Path javaExecutable) {
        Process process = null;
        try {
            process = new ProcessBuilder(javaExecutable.toString(), "-version")
                    .redirectErrorStream(true)
                    .start();
            String text = capture(process, 15);
            if (text == null) {
                return "unavailable";
            }
            String line = text.lines().findFirst().orElse("");
            return sanitize(line);
        } catch (Exception exception) {
            stop(process);
            return "unavailable";
        }
    }

    /**
     * Reads process output on another thread so {@code waitFor} can time out while the child
     * is still running. A blocking read of the whole stream would wait until the child closed
     * its output, and the timeout would never run.
     */
    static String capture(Process process, long timeoutSeconds) throws InterruptedException {
        StringBuilder output = new StringBuilder();
        Thread reader = new Thread(() -> {
            try (InputStream input = process.getInputStream()) {
                output.append(new String(input.readAllBytes(), StandardCharsets.UTF_8));
            } catch (IOException exception) {
                // The process is being stopped, or the stream has already closed.
            }
        }, "gabbro-process-read");
        reader.setDaemon(true);
        reader.start();
        try {
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                stop(process);
                reader.join(1_000);
                return null;
            }
            reader.join(5_000);
            return output.toString();
        } catch (InterruptedException exception) {
            stop(process);
            Thread.currentThread().interrupt();
            throw exception;
        }
    }

    static void stop(Process process) {
        if (process == null || !process.isAlive()) {
            return;
        }
        process.destroyForcibly();
        try {
            process.waitFor(5, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    static void writeServerProperties(Path workDir, String port) {
        String text = "server-ip=127.0.0.1\n"
                + "online-mode=false\n"
                + "level-seed=gabbro-m2\n"
                + "server-port=" + port + "\n"
                + "view-distance=10\n"
                + "difficulty=2\n"
                + "max-players=20\n"
                + "spawn-monsters=true\n"
                + "autosaveInterval=0\n";
        write(workDir.resolve("server.properties"), text);
    }

    static void extractRuntime(Path zip, Path workDir) {
        Path root = workDir.toAbsolutePath().normalize();
        try (ZipFile archive = new ZipFile(zip.toFile())) {
            Enumeration<? extends ZipEntry> entries = archive.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                RunChecks.requireSafeZipEntry(entry.getName());
                if (entry.isDirectory() || !RunChecks.isRuntimeEntry(entry.getName())) {
                    continue;
                }
                Path relative = Path.of(entry.getName().replace('\\', '/'));
                Path destination = root.resolve(relative).normalize();
                if (!destination.startsWith(root)) {
                    throw new IllegalStateException("Zip entry escapes the work directory: " + entry.getName());
                }
                Files.createDirectories(destination.getParent());
                try (InputStream input = archive.getInputStream(entry)) {
                    Files.copy(input, destination, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Could not extract the Babric runtime into " + workDir);
        }
    }

    static void copyWorld(Path source, Path destination) {
        Path from = source.toAbsolutePath().normalize();
        Path to = destination.toAbsolutePath().normalize();
        if (Files.exists(to)) {
            throw new IllegalStateException("Refusing to replace " + to);
        }
        if (!Files.isDirectory(from)) {
            throw new IllegalStateException("Prepared world is missing at " + from);
        }
        List<Path> paths = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(from)) {
            walk.sorted(Comparator.comparing(path -> path.toString())).forEach(paths::add);
        } catch (IOException exception) {
            throw new IllegalStateException("World copy failed from " + from);
        }
        try {
            for (Path path : paths) {
                Path target = to.resolve(from.relativize(path));
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    Files.createDirectories(target.getParent());
                    Files.copy(path, target);
                }
            }
        } catch (IOException exception) {
            throw new IllegalStateException("World copy failed from " + from);
        }
        PreparedWorld.requireCopiedWorld(from.toString(), to.toString());
    }
}
