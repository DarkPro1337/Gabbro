package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Prepares the disposable Prism instance {@code gabbro-testkit}. It refuses the playable instance.
 */
final class ClientInstance {
    static final Set<String> PROTECTED = Set.of("BTA_MANAGED_INSTANCE", "bta.updater.v3.0.mmc");

    private ClientInstance() {
    }

    static void prepare(
            Path instanceDir,
            Path instanceZip,
            Path clientJar,
            Path testkitJar,
            String javaPath,
            String jvmArgs) throws IOException {
        String name = instanceDir.getFileName().toString();
        if (PROTECTED.contains(name) || name.toLowerCase(Locale.ROOT).contains("managed")) {
            throw new IllegalArgumentException("refusing to modify the playable Prism instance " + name);
        }
        if (!"gabbro-testkit".equals(name)) {
            throw new IllegalArgumentException("TestKit instance directory must be named gabbro-testkit");
        }
        requireIdle(instanceDir);
        Files.createDirectories(instanceDir);
        extract(instanceZip, instanceDir);
        Path pack = instanceDir.resolve("mmc-pack.json");
        if (Files.exists(pack)) {
            String text = Files.readString(pack).replace("\"cachedVersion\": \"v8.0-pre2\"", "\"cachedVersion\": \"v8.0.1\"");
            Files.writeString(pack, text);
        }
        Path mods = instanceDir.resolve("minecraft").resolve("mods");
        deleteChildren(mods);
        Files.createDirectories(mods);
        Files.copy(testkitJar, mods.resolve(testkitJar.getFileName().toString()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Path jarmods = instanceDir.resolve("jarmods");
        Files.createDirectories(jarmods);
        Files.copy(clientJar, jarmods.resolve("bta-v8.0.1.jar"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(instanceDir.resolve("patches").resolve("custom.jarmod.bta.json"), jarmodPatch());
        Files.writeString(instanceDir.resolve("instance.cfg"), instanceConfig(javaPath, jvmArgs));
        Files.writeString(instanceDir.resolve("minecraft").resolve("options.txt"), options());
    }

    static void requireIdle(Path instanceDir) {
        String needle = instanceDir.toAbsolutePath().toString().replace('\\', '/').toLowerCase(Locale.ROOT);
        for (ProcessHandle handle : ProcessHandle.allProcesses().toList()) {
            if (!handle.isAlive()) {
                continue;
            }
            String command = handle.info().commandLine().orElse("").replace('\\', '/').toLowerCase(Locale.ROOT);
            if (commandUsesInstance(command, needle)) {
                throw new IllegalStateException("disposable instance is still in use by pid " + handle.pid());
            }
        }
    }

    static boolean commandUsesInstance(String command, String instancePath) {
        if (command == null || command.isBlank()) {
            return false;
        }
        String text = command.replace('\\', '/').toLowerCase(Locale.ROOT);
        String path = instancePath.replace('\\', '/').toLowerCase(Locale.ROOT);
        return text.contains(path) || text.contains("--launch gabbro-testkit") || text.contains("--launch=gabbro-testkit");
    }

    static String launchConfig(String javaPath, int width, int height, int fpsLimit, boolean pauseOnLostFocus) {
        return "java=" + BenchmarkFiles.sanitize(javaPath)
                + "\nwidth=" + width
                + "\nheight=" + height
                + "\nfpsLimit=" + fpsLimit
                + "\npauseOnLostFocus=" + pauseOnLostFocus
                + "\nvsync=false\nclouds=false\nrenderDistance=10\nparticleQuality=REDUCED\n"
                + "offlineName=GabbroTestKit\nserver=127.0.0.1:35583\n";
    }

    private static void extract(Path zip, Path destination) throws IOException {
        try (ZipFile archive = new ZipFile(zip.toFile())) {
            var entries = archive.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName().replace('\\', '/');
                if (name.contains("..") || name.startsWith("/")) {
                    throw new IOException("unsafe instance entry " + name);
                }
                Path target = destination.resolve(name).normalize();
                if (!target.startsWith(destination)) {
                    throw new IOException("unsafe instance entry " + name);
                }
                if (entry.isDirectory()) {
                    Files.createDirectories(target);
                    continue;
                }
                Files.createDirectories(target.getParent());
                try (InputStream input = archive.getInputStream(entry)) {
                    Files.copy(input, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void deleteChildren(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            return;
        }
        try (var stream = Files.list(directory)) {
            for (Path child : stream.toList()) {
                Files.walkFileTree(child, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                        Files.delete(file);
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult postVisitDirectory(Path dir, IOException exception) throws IOException {
                        if (exception != null) {
                            throw exception;
                        }
                        Files.delete(dir);
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
        }
    }

    /** Local jarmod entry in the form Prism already accepts for this client JAR. */
    private static String jarmodPatch() {
        return """
                {
                    "formatVersion": 1,
                    "jarMods": [
                        {
                            "MMC-displayname": "Better than Adventure!",
                            "MMC-filename": "bta-v8.0.1.jar",
                            "MMC-hint": "local",
                            "name": "0:0:1"
                        }
                    ],
                    "name": "Better than Adventure!",
                    "uid": "custom.jarmod.bta",
                    "version": "v8.0.1"
                }
                """;
    }

    private static String instanceConfig(String javaPath, String jvmArgs) {
        return """
                [General]
                InstanceType=OneSix
                ConfigVersion=1.3
                name=Gabbro TestKit
                iconKey=babric-bta
                AutomaticJava=false
                JavaPath=%s
                OverrideJavaLocation=true
                OverrideJavaArgs=true
                JvmArgs=%s
                OverrideMemory=true
                MinMemAlloc=512
                MaxMemAlloc=2048
                JoinServerOnLaunch=true
                JoinServerOnLaunchAddress=127.0.0.1:35583
                OverrideWindow=true
                MinecraftWinWidth=854
                MinecraftWinHeight=480
                LaunchMaximized=false
                CloseAfterLaunch=false
                QuitAfterGameStop=true
                UseAccountForInstance=false
                """.formatted(javaPath.replace("\\", "/"), jvmArgs);
    }

    private static String options() {
        return """
                pauseOnLostFocus:false
                customFpsLimit:30
                enableVsync:false
                clouds:false
                discordRichPresence:false
                particleQuality:REDUCED
                renderDistance:10
                sound.master:0.0
                """;
    }
}
