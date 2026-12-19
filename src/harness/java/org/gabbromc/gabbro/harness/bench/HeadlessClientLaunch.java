package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Direct Knot launch of the verified BTA client. It does not start Prism, a display
 * server, or a software renderer.
 */
final class HeadlessClientLaunch {
    static final String MAIN_CLASS = "net.fabricmc.loader.impl.launch.knot.KnotClient";
    static final List<String> CRASH_MARKERS = List.of(
            "Failed to start game",
            "GLFW initialization failed",
            "Better than Adventure has crashed",
            "Minecraft has crashed",
            "Mixin apply failed",
            "GABBRO_TESTKIT_FAILED");

    private HeadlessClientLaunch() {
    }

    static Path gameDir(Path workDir) {
        return workDir.resolve("client");
    }

    static Path clientLog(Path workDir) {
        return gameDir(workDir).resolve("logs").resolve("latest.log");
    }

    static void prepare(Path workDir, Path testkitJar) throws IOException {
        Path gameDir = gameDir(workDir);
        Path mods = gameDir.resolve("mods");
        Files.createDirectories(mods);
        Files.createDirectories(gameDir.resolve("logs"));
        try (var listing = Files.list(mods)) {
            for (Path child : listing.toList()) {
                Files.deleteIfExists(child);
            }
        }
        Files.copy(testkitJar, mods.resolve(testkitJar.getFileName().toString()));
        Files.writeString(gameDir.resolve("options.txt"), options(), StandardCharsets.UTF_8);
    }

    static List<String> command(
            Path clientJava,
            HeadlessLibraries.Resolved libraries,
            Path clientJar,
            Path gameDir,
            String token,
            int controlPort) {
        List<String> command = new ArrayList<>();
        command.add(clientJava.toString());
        command.add("-Xms512M");
        command.add("-Xmx2048M");
        command.add("-Djava.library.path=" + libraries.natives.toAbsolutePath());
        command.add("-Dorg.lwjgl.librarypath=" + libraries.natives.toAbsolutePath());
        command.add("-Dgabbro.testkit.headless=true");
        if (token != null && !token.isBlank()) {
            command.add("-Dgabbro.testkit.token=" + token);
            command.add("-Dgabbro.testkit.controlHost=127.0.0.1");
            command.add("-Dgabbro.testkit.controlPort=" + controlPort);
            command.add("-Dgabbro.testkit.serverHost=127.0.0.1");
            command.add("-Dgabbro.testkit.serverPort=" + ClientBenchmark.PORT);
        }
        command.add("-Dfabric.gameJarPath=" + clientJar.toAbsolutePath());
        command.add("-cp");
        command.add(classpath(libraries, clientJar));
        command.add(MAIN_CLASS);
        command.add("--username");
        command.add("GabbroTestKit");
        command.add("--session");
        command.add("0");
        command.add("--uuid");
        command.add(offlineUuid());
        command.add("--gameDir");
        command.add(gameDir.toAbsolutePath().toString());
        command.add("--server");
        command.add("127.0.0.1");
        command.add("--port");
        command.add(ClientBenchmark.PORT);
        command.add("--width");
        command.add("854");
        command.add("--height");
        command.add("480");
        return command;
    }

    static Process launch(
            Path clientJava,
            HeadlessLibraries.Resolved libraries,
            Path clientJar,
            Path workDir,
            String token,
            int controlPort) throws IOException {
        Path gameDir = gameDir(workDir);
        Path stdout = workDir.resolve("client-stdout.log");
        Path stderr = workDir.resolve("client-stderr.log");
        ProcessBuilder builder = new ProcessBuilder(command(clientJava, libraries, clientJar, gameDir, token, controlPort));
        builder.directory(gameDir.toFile());
        builder.redirectOutput(stdout.toFile());
        builder.redirectError(stderr.toFile());
        Map<String, String> environment = builder.environment();
        environment.remove("DISPLAY");
        environment.remove("WAYLAND_DISPLAY");
        environment.remove("PULSE_SERVER");
        return builder.start();
    }

    static void awaitStartupLog(Process process, Path workDir, long timeoutMs) throws IOException {
        long deadline = System.nanoTime() + timeoutMs * 1_000_000L;
        while (System.nanoTime() < deadline) {
            String problem = startupProblem(process, workDir);
            if (!problem.isEmpty()) {
                throw new IOException(problem);
            }
            String text = logs(workDir);
            if (text.contains("Startup Times:") || text.contains("Connecting to")) {
                return;
            }
            try {
                Thread.sleep(100L);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted while waiting for client startup");
            }
        }
        throw new IOException("client-startup: timed out before Startup Times" + diagnostic(logs(workDir)));
    }

    static String startupProblem(Process process, Path workDir) {
        String text = logs(workDir);
        for (String marker : CRASH_MARKERS) {
            if (text.contains(marker)) {
                return "client-startup: " + marker + diagnostic(text);
            }
        }
        if (process != null && !process.isAlive()) {
            int code = process.exitValue();
            return "client-startup: process exited " + code + diagnostic(text);
        }
        return "";
    }

    static String logs(Path workDir) {
        return read(workDir.resolve("client-stdout.log"))
                + "\n"
                + read(workDir.resolve("client-stderr.log"))
                + "\n"
                + read(clientLog(workDir));
    }

    static String options() {
        return """
                pauseOnLostFocus:false
                customFpsLimit:30
                enableVsync:false
                clouds:false
                discordRichPresence:false
                particleQuality:REDUCED
                renderDistance:10
                sound.master:0.0
                downloadSoundfiles:false
                """;
    }

    private static String classpath(HeadlessLibraries.Resolved libraries, Path clientJar) {
        StringBuilder text = new StringBuilder();
        for (Path entry : libraries.classpath) {
            if (text.length() > 0) {
                text.append(java.io.File.pathSeparator);
            }
            text.append(entry.toAbsolutePath());
        }
        text.append(java.io.File.pathSeparator).append(clientJar.toAbsolutePath());
        return text.toString();
    }

    private static String offlineUuid() {
        return UUID.nameUUIDFromBytes("OfflinePlayer:GabbroTestKit".getBytes(StandardCharsets.UTF_8))
                .toString()
                .replace("-", "");
    }

    private static String diagnostic(String text) {
        String[] lines = text.split("\\R");
        StringBuilder excerpt = new StringBuilder();
        int kept = 0;
        for (int index = lines.length - 1; index >= 0 && kept < 12; index--) {
            String line = lines[index].trim();
            if (line.isEmpty()) {
                continue;
            }
            excerpt.insert(0, line + " | ");
            kept++;
        }
        return excerpt.length() == 0 ? "" : " (" + excerpt + ")";
    }

    private static String read(Path file) {
        try {
            return Files.isRegularFile(file) ? Files.readString(file) : "";
        } catch (IOException exception) {
            return "";
        }
    }

    static boolean graphicalEnvironmentPresent() {
        String display = System.getenv("DISPLAY");
        String wayland = System.getenv("WAYLAND_DISPLAY");
        return (display != null && !display.isBlank()) || (wayland != null && !wayland.isBlank());
    }

    static String mappedLibraries(long pid) {
        Path maps = Path.of("/proc", Long.toString(pid), "maps");
        try {
            if (!Files.isRegularFile(maps)) {
                return "";
            }
            String text = Files.readString(maps).toLowerCase(Locale.ROOT);
            StringBuilder found = new StringBuilder();
            for (String name : List.of("libglfw", "liblwjgl", "libopenal", "libgl.so", "llvmpipe", "swrast")) {
                if (text.contains(name)) {
                    if (found.length() > 0) {
                        found.append(',');
                    }
                    found.append(name);
                }
            }
            return found.toString();
        } catch (IOException exception) {
            return "";
        }
    }
}
