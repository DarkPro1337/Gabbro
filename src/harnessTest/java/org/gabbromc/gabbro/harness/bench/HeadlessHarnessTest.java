package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class HeadlessHarnessTest {
    @Test
    void linuxLwjglSelectionKeepsDesktopLinuxJars() {
        assertTrue(HeadlessLibraries.linuxLwjgl(
                "org.lwjgl:lwjgl:3.3.3", "{\"name\":\"org.lwjgl:lwjgl:3.3.3\"}"));
        assertTrue(HeadlessLibraries.linuxLwjgl(
                "org.lwjgl:lwjgl-glfw-natives-linux:3.3.3",
                "{\"rules\":[{\"action\":\"allow\",\"os\":{\"name\":\"linux\"}}]}"));
        assertFalse(HeadlessLibraries.linuxLwjgl(
                "org.lwjgl:lwjgl-natives-windows:3.3.3",
                "{\"rules\":[{\"action\":\"allow\",\"os\":{\"name\":\"windows\"}}]}"));
        assertFalse(HeadlessLibraries.linuxLwjgl(
                "org.lwjgl:lwjgl-natives-linux-arm64:3.3.3-lwjgl.1",
                "{\"name\":\"org.lwjgl:lwjgl-natives-linux-arm64:3.3.3-lwjgl.1\"}"));
    }

    @Test
    void startupProblemReportsCrashMarkersWithoutWaiting(@TempDir Path workDir) throws Exception {
        Files.createDirectories(workDir);
        Files.writeString(workDir.resolve("client-stdout.log"), "GLFW initialization failed!\n");
        String problem = HeadlessClientLaunch.startupProblem(null, workDir);
        assertTrue(problem.startsWith("client-startup: GLFW initialization failed"));
    }

    @Test
    void jarmodMergeLetsTheOverlayReplaceVanillaEntries(@TempDir Path workDir) throws Exception {
        Path vanilla = workDir.resolve("vanilla.jar");
        Path overlay = workDir.resolve("overlay.jar");
        Path merged = workDir.resolve("merged.jar");
        writeJar(vanilla, Map.of("a.class", "vanilla-a", "keep.class", "vanilla-keep", "META-INF/TEST.SF", "sig"));
        writeJar(overlay, Map.of("a.class", "bta-a", "bta.class", "bta"));
        HeadlessGameJar.merge(vanilla, overlay, merged);
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(merged.toFile())) {
            assertEquals("bta-a", new String(zip.getInputStream(zip.getEntry("a.class")).readAllBytes()));
            assertEquals("vanilla-keep", new String(zip.getInputStream(zip.getEntry("keep.class")).readAllBytes()));
            assertEquals("bta", new String(zip.getInputStream(zip.getEntry("bta.class")).readAllBytes()));
            assertEquals(null, zip.getEntry("META-INF/TEST.SF"));
        }
    }

    @Test
    void jarmodMergeKeepsDirectoryEntries(@TempDir Path workDir) throws Exception {
        Path vanilla = workDir.resolve("vanilla.jar");
        Path overlay = workDir.resolve("overlay.jar");
        Path merged = workDir.resolve("merged.jar");
        writeJar(vanilla, Map.of("keep.class", "vanilla-keep"));
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(overlay))) {
            output.putNextEntry(new ZipEntry("assets/minecraft/lang/en_US/"));
            output.closeEntry();
            output.putNextEntry(new ZipEntry("assets/minecraft/lang/en_US/options.lang"));
            output.write("options.on=On".getBytes());
            output.closeEntry();
        }
        HeadlessGameJar.merge(vanilla, overlay, merged);
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(merged.toFile())) {
            assertEquals(true, zip.getEntry("assets/minecraft/lang/en_US/") != null);
            assertEquals("options.on=On", new String(zip.getInputStream(zip.getEntry("assets/minecraft/lang/en_US/options.lang")).readAllBytes()));
        }
    }

    @Test
    void headlessOptionsKeepTheExistingTickSettings() {
        String options = HeadlessClientLaunch.options();
        assertTrue(options.contains("customFpsLimit:30"));
        assertTrue(options.contains("pauseOnLostFocus:false"));
        assertTrue(options.contains("enableVsync:false"));
        assertTrue(options.contains("downloadSoundfiles:false"));
        assertEquals("net.fabricmc.loader.impl.launch.knot.KnotClient", HeadlessClientLaunch.MAIN_CLASS);
        assertTrue(options.contains("discordRichPresence:false"));
        assertTrue(options.contains("sound.master:0.0"));
    }

    @Test
    void headlessMixinsFailClosedInSource() throws Exception {
        List<String> problems = HeadlessMixinAudit.sourceProblems(
                Path.of("src/testkit/java/org/gabbromc/gabbro/testkit/client/mixin"),
                Path.of("src/testkit/resources/gabbro-testkit.mixins.json"));
        assertEquals(List.of(), problems);
        Path game = Path.of("run/headless/game/bta-8.0.1.jar");
        Path libraries = Path.of("run/headless/libraries");
        if (Files.isRegularFile(game) && Files.isDirectory(libraries)) {
            assertEquals(List.of(), HeadlessMixinAudit.problems(Path.of("."), true));
        }
        String mixins = Files.readString(Path.of("src/testkit/resources/gabbro-testkit.mixins.json"));
        String controller = Files.readString(Path.of(
                "src/testkit/java/org/gabbromc/gabbro/testkit/client/mixin/PlayerControllerMixin.java"));
        assertTrue(mixins.contains("\"PlayerControllerMixin\""));
        assertTrue(mixins.contains("HeadlessMixinPlugin"));
        assertTrue(controller.contains("stopDestroyBlock()V"));
        assertTrue(controller.contains("require = 1"));
        assertTrue(org.gabbromc.gabbro.testkit.HeadlessMixins.apply(
                "org.gabbromc.gabbro.testkit.client.mixin.PlayerControllerMixin", false));
        assertFalse(org.gabbromc.gabbro.testkit.HeadlessMixins.apply(
                "org.gabbromc.gabbro.testkit.client.mixin.HeadlessGlfwMixin", false));
        assertTrue(org.gabbromc.gabbro.testkit.HeadlessMixins.apply(
                "org.gabbromc.gabbro.testkit.client.mixin.HeadlessGlfwMixin", true));
    }

    @Test
    void nativeMapParserRejectsAWindowOrDisplayAndAllowsMappedGlfw() {
        HeadlessNativeMaps.Snapshot clean = new HeadlessNativeMaps.Snapshot(
                12L, Set.of("libglfw.so", "liblwjgl.so"), Set.of(), Set.of());
        assertEquals("", HeadlessNativeMaps.problem(clean));
        assertTrue(HeadlessNativeMaps.render("ready", clean).contains("glfwMapped=true"));
        assertTrue(HeadlessNativeMaps.render("ready", clean).contains("inspection=ok"));
        HeadlessNativeMaps.Snapshot display = new HeadlessNativeMaps.Snapshot(
                12L, Set.of("libGL.so"), Set.of("/tmp/.X11-unix/X0"), Set.of());
        assertTrue(HeadlessNativeMaps.problem(display).contains("display socket"));
        HeadlessNativeMaps.Snapshot environment = new HeadlessNativeMaps.Snapshot(
                12L, Set.of(), Set.of(), Set.of("DISPLAY=:0"));
        assertTrue(HeadlessNativeMaps.problem(environment).contains("display environment"));
        HeadlessNativeMaps.Snapshot raster = new HeadlessNativeMaps.Snapshot(
                12L, Set.of("libGLX_mesa.so.0", "swrast_dri.so"), Set.of(), Set.of());
        assertTrue(HeadlessNativeMaps.problem(raster).contains("software rasterizer"));
        assertEquals("headless-native: client pid is missing", HeadlessNativeMaps.problem(
                new HeadlessNativeMaps.Snapshot(0L, Set.of(), Set.of(), Set.of())));
        HeadlessNativeMaps.Snapshot unavailable = HeadlessNativeMaps.Snapshot.unavailable(12L, "maps file is missing");
        assertTrue(HeadlessNativeMaps.problem(unavailable).contains("inspection unavailable"));
        assertTrue(HeadlessNativeMaps.supportedPlatform("Linux", "amd64"));
        assertFalse(HeadlessNativeMaps.supportedPlatform("Windows 11", "amd64"));
        assertFalse(HeadlessNativeMaps.supportedPlatform("Linux", "aarch64"));
    }

    @Test
    void missingProcFilesAreUnavailableInspection(@TempDir Path proc) throws Exception {
        Path process = proc.resolve("12");
        Files.createDirectories(process);
        HeadlessNativeMaps.Snapshot snapshot = HeadlessNativeMaps.capture(proc, 12L);
        assertFalse(snapshot.inspectionOk);
        assertTrue(HeadlessNativeMaps.problem(snapshot).contains("inspection unavailable"));
        Files.writeString(process.resolve("maps"), "7f00-7f01 r-xp 00000000 00:00 0 /usr/lib/liblwjgl.so\n");
        snapshot = HeadlessNativeMaps.capture(proc, 12L);
        assertFalse(snapshot.inspectionOk);
        Files.createDirectories(process.resolve("fd"));
        snapshot = HeadlessNativeMaps.capture(proc, 12L);
        assertFalse(snapshot.inspectionOk);
        Files.writeString(process.resolve("environ"), "PATH=/usr/bin\0");
        Files.createDirectories(proc.resolve("net"));
        Files.writeString(
                proc.resolve("net").resolve("unix"),
                "Num RefCount Protocol Flags Type St Inode Path\n");
        snapshot = HeadlessNativeMaps.capture(proc, 12L);
        assertTrue(snapshot.inspectionOk);
        assertEquals("", HeadlessNativeMaps.problem(snapshot));
    }

    @Test
    void unixSocketInodesResolveToDisplayPaths() {
        Map<String, String> table = HeadlessNativeMaps.parseUnixTable(
                """
                Num RefCount Protocol Flags Type St Inode Path
                0000000000000000: 00000002 00000000 00010000 0001 01 4242 /tmp/.X11-unix/X0
                0000000000000000: 00000003 00000000 00010000 0001 01 4343 /run/user/1000/wayland-0
                0000000000000000: 00000003 00000000 00010000 0001 01 4444 /tmp/other.sock
                """);
        assertEquals("/tmp/.X11-unix/X0", table.get("4242"));
        assertTrue(HeadlessNativeMaps.displayPath(table.get("4242")));
        assertTrue(HeadlessNativeMaps.displayPath(table.get("4343")));
        assertFalse(HeadlessNativeMaps.displayPath(table.get("4444")));
        assertEquals("4242", HeadlessNativeMaps.socketInode("socket:[4242]"));
        assertEquals(null, HeadlessNativeMaps.socketInode("pipe:[1]"));
    }

    @Test
    void liveProcessInspectionSucceedsOnLinux() {
        if (!HeadlessNativeMaps.supportedPlatform(System.getProperty("os.name"), System.getProperty("os.arch"))) {
            return;
        }
        HeadlessNativeMaps.Snapshot snapshot = HeadlessNativeMaps.capture(ProcessHandle.current().pid());
        assertTrue(snapshot.inspectionOk, snapshot.inspectionProblem);
    }

    @Test
    void startupProblemReportsMixinAndCrashMarkers(@TempDir Path workDir) throws Exception {
        Files.writeString(workDir.resolve("client-stdout.log"), "Mixin apply failed\n");
        assertTrue(HeadlessClientLaunch.startupProblem(null, workDir).contains("Mixin apply failed"));
        Files.writeString(workDir.resolve("client-stderr.log"), "GABBRO_TESTKIT_FAILED\n");
        assertTrue(HeadlessClientLaunch.startupProblem(null, workDir).contains("GABBRO_TESTKIT_FAILED"));
    }

    @Test
    void dummyWindowAndNativeMapsAreRequiredEvidence(@TempDir Path workDir) throws Exception {
        Files.createDirectories(HeadlessClientLaunch.gameDir(workDir).resolve("logs"));
        Files.writeString(HeadlessClientLaunch.clientLog(workDir), "started\n");
        assertEquals("headless-window", HeadlessClientLaunch.evidenceProblem(workDir));
        Files.writeString(
                HeadlessClientLaunch.clientLog(workDir),
                "GABBRO_TESTKIT_HEADLESS_WINDOW class=org.gabbromc.gabbro.testkit.client.headless.HeadlessGameWindow handle=1\n");
        Files.writeString(workDir.resolve("client-native-maps.txt"), "phase=startup\n");
        assertEquals("headless-native", HeadlessClientLaunch.evidenceProblem(workDir));
        Files.writeString(workDir.resolve("client-native-maps.txt"), cleanMaps());
        assertEquals("", HeadlessClientLaunch.evidenceProblem(workDir));
        Files.writeString(workDir.resolve("client-native-maps.txt"), cleanMaps().replace("inspection=ok", "inspection=unavailable"));
        assertEquals("headless-native", HeadlessClientLaunch.evidenceProblem(workDir));
        String mixed = cleanMaps().replaceFirst(
                "phase=startup\npid=1\ninspection=ok\ndisplaySockets=none",
                "phase=startup\npid=1\ninspection=ok\ndisplaySockets=/tmp/.X11-unix/X0");
        Files.writeString(workDir.resolve("client-native-maps.txt"), mixed);
        assertEquals("headless-native", HeadlessClientLaunch.evidenceProblem(workDir));
        Files.writeString(workDir.resolve("client-native-maps.txt"), cleanMaps().replace("displaySockets=none\n", ""));
        assertEquals("headless-native", HeadlessClientLaunch.evidenceProblem(workDir));
        Files.writeString(
                HeadlessClientLaunch.clientLog(workDir),
                "GABBRO_TESTKIT_HEADLESS_WINDOW class=org.gabbromc.gabbro.testkit.client.headless.HeadlessGameWindow handle=1\n"
                        + "Initializing GLFW...\n");
        assertEquals("headless-window", HeadlessClientLaunch.evidenceProblem(workDir));
    }

    @Test
    void hashMismatchStopsTheJarmodMerge(@TempDir Path workDir) throws Exception {
        Path vanilla = workDir.resolve("vanilla.jar");
        Path overlay = workDir.resolve("overlay.jar");
        Path merged = workDir.resolve("merged.jar");
        writeJar(vanilla, Map.of("a.class", "vanilla"));
        writeJar(overlay, Map.of("a.class", "bta"));
        IllegalStateException mismatch = assertThrows(
                IllegalStateException.class, () -> HeadlessLibraries.mergeGameJar(merged, vanilla, overlay));
        assertTrue(mismatch.getMessage().contains("does not match client.lock"));
        assertFalse(Files.exists(merged));
    }

    @Test
    void corruptedCachedGameJarIsRejectedAndRebuilt(@TempDir Path workDir) throws Exception {
        Path vanilla = workDir.resolve("vanilla.jar");
        Path overlay = workDir.resolve("overlay.jar");
        Path merged = workDir.resolve("merged.jar");
        writeJar(vanilla, Map.of("a.class", "vanilla"));
        writeJar(overlay, Map.of("a.class", "bta"));
        HeadlessGameJar.publish(vanilla, overlay, merged);
        assertTrue(HeadlessGameJar.current(merged, vanilla, overlay));
        String first = HeadlessGameJar.gameJarSha256(merged);
        HeadlessGameJar.publish(vanilla, overlay, workDir.resolve("merged-again.jar"));
        assertEquals(first, HeadlessGameJar.gameJarSha256(workDir.resolve("merged-again.jar")));
        Files.writeString(merged, "corrupted");
        assertFalse(HeadlessGameJar.current(merged, vanilla, overlay));
        HeadlessGameJar.publish(vanilla, overlay, merged);
        assertTrue(HeadlessGameJar.current(merged, vanilla, overlay));
        assertEquals(first, HeadlessGameJar.gameJarSha256(merged));
    }

    @Test
    void secondPublishKeepsAnAlreadyValidJar(@TempDir Path workDir) throws Exception {
        Path vanilla = workDir.resolve("vanilla.jar");
        Path overlay = workDir.resolve("overlay.jar");
        Files.createDirectories(workDir.resolve("nested"));
        Path merged = workDir.resolve("merged.jar");
        Path equivalent = workDir.resolve("nested").resolve("..").resolve("merged.jar");
        writeJar(vanilla, Map.of("a.class", "vanilla"));
        writeJar(overlay, Map.of("a.class", "bta"));
        HeadlessGameJar.publish(vanilla, overlay, merged);
        FileTime jarModified = Files.getLastModifiedTime(merged);
        FileTime stampModified = Files.getLastModifiedTime(HeadlessGameJar.stampPath(merged));
        HeadlessGameJar.publish(vanilla, overlay, equivalent);
        assertEquals(jarModified, Files.getLastModifiedTime(merged));
        assertEquals(stampModified, Files.getLastModifiedTime(HeadlessGameJar.stampPath(merged)));
        assertTrue(HeadlessGameJar.current(equivalent, vanilla, overlay));
        assertTrue(HeadlessGameJar.current(merged, vanilla, overlay));
    }

    @Test
    void publishRecoversAfterAFailedAttempt(@TempDir Path workDir) throws Exception {
        Path vanilla = workDir.resolve("vanilla.jar");
        Path overlay = workDir.resolve("overlay.jar");
        Path merged = workDir.resolve("merged.jar");
        writeJar(vanilla, Map.of("a.class", "vanilla"));
        writeJar(overlay, Map.of("a.class", "bta"));
        Files.createDirectory(merged);
        assertThrows(java.io.IOException.class, () -> HeadlessGameJar.publish(vanilla, overlay, merged));
        assertNoPartialFiles(workDir);
        Files.delete(merged);
        HeadlessGameJar.publish(vanilla, overlay, merged);
        assertTrue(HeadlessGameJar.current(merged, vanilla, overlay));
        assertNoPartialFiles(workDir);
    }

    @Test
    void failedPublishRemovesPartialFiles(@TempDir Path workDir) throws Exception {
        Path vanilla = workDir.resolve("vanilla.jar");
        Path overlay = workDir.resolve("overlay.jar");
        Path merged = workDir.resolve("merged");
        writeJar(vanilla, Map.of("a.class", "vanilla"));
        writeJar(overlay, Map.of("a.class", "bta"));
        Files.createDirectory(merged);
        assertThrows(java.io.IOException.class, () -> HeadlessGameJar.publish(vanilla, overlay, merged));
        assertNoPartialFiles(workDir);
    }

    @Test
    void concurrentPublishDoesNotShareAPartialJar(@TempDir Path workDir) throws Exception {
        Path vanilla = workDir.resolve("vanilla.jar");
        Path overlay = workDir.resolve("overlay.jar");
        Path merged = workDir.resolve("merged.jar");
        writeJar(vanilla, Map.of("a.class", "vanilla"));
        writeJar(overlay, Map.of("a.class", "bta"));
        List<Throwable> failures = Collections.synchronizedList(new ArrayList<>());
        Thread first = publisher(vanilla, overlay, merged, failures);
        Thread second = publisher(vanilla, overlay, merged, failures);
        first.start();
        second.start();
        first.join();
        second.join();
        rethrowPublishFailures(failures);
        assertTrue(HeadlessGameJar.current(merged, vanilla, overlay));
        assertNoPartialFiles(workDir);
    }

    @Test
    void concurrentProcessesPublishOneConsistentGameJar(@TempDir Path workDir) throws Exception {
        Path vanilla = workDir.resolve("vanilla.jar");
        Path overlay = workDir.resolve("overlay.jar");
        Path merged = workDir.resolve("merged.jar");
        writeJar(vanilla, Map.of("a.class", "vanilla"));
        writeJar(overlay, Map.of("a.class", "bta"));
        Process first = null;
        Process second = null;
        try {
            first = publisherProcess(workDir, "first", vanilla, overlay, merged);
            second = publisherProcess(workDir, "second", vanilla, overlay, merged);
            assertTrue(first.waitFor(60, TimeUnit.SECONDS), "first publisher did not exit\n" + publisherOutput(workDir, "first"));
            assertTrue(second.waitFor(60, TimeUnit.SECONDS), "second publisher did not exit\n" + publisherOutput(workDir, "second"));
            assertEquals(0, first.exitValue(), publisherOutput(workDir, "first"));
            assertEquals(0, second.exitValue(), publisherOutput(workDir, "second"));
        } finally {
            destroy(first);
            destroy(second);
        }
        assertTrue(HeadlessGameJar.current(merged, vanilla, overlay));
        assertNoPartialFiles(workDir);
    }

    @Test
    void headlessLaunchCommandKeepsThePinnedClientContract(@TempDir Path workDir) {
        HeadlessLibraries.Resolved libraries = new HeadlessLibraries.Resolved(
                workDir,
                workDir.resolve("libraries"),
                workDir.resolve("natives"),
                workDir.resolve("game.jar"),
                List.of(workDir.resolve("loader.jar")));
        List<String> command = HeadlessClientLaunch.command(
                Path.of("/usr/lib/jvm/temurin-17-jdk-amd64/bin/java"),
                libraries,
                workDir.resolve("game.jar"),
                workDir.resolve("client"),
                "token",
                1234);
        assertTrue(command.contains("-Dgabbro.testkit.headless=true"));
        assertTrue(command.contains(HeadlessClientLaunch.MAIN_CLASS));
        assertTrue(command.contains("--username"));
        assertTrue(command.contains("GabbroTestKit"));
        assertFalse(command.stream().anyMatch(argument -> argument.toLowerCase().contains("prism")));
        assertFalse(command.stream().anyMatch(argument -> argument.contains("StartFlightRecording")));
        List<String> profile = HeadlessClientLaunch.command(
                Path.of("/usr/lib/jvm/temurin-17-jdk-amd64/bin/java"),
                libraries,
                workDir.resolve("game.jar"),
                workDir.resolve("client"),
                "token",
                1234,
                workDir.resolve("client.jfr"));
        assertTrue(profile.stream().anyMatch(argument -> argument.contains("StartFlightRecording")));
    }

    @Test
    void ownedHeadlessProcessCleanupStopsTheChild() throws Exception {
        Process child = new ProcessBuilder(javaBinary(), "-cp", classpath(), ProcessProbe.class.getName(), "hang")
                .start();
        assertTrue(child.isAlive());
        OwnedProcess.destroy(child);
        assertFalse(child.isAlive());
        assertTrue(child.waitFor(8, TimeUnit.SECONDS));
    }

    @Test
    void headlessOptionsParseDoesNotRequirePrism(@TempDir Path workDir) throws Exception {
        Path java17 = Path.of("/usr/lib/jvm/temurin-17-jdk-amd64/bin/java");
        if (!Files.isRegularFile(java17)) {
            return;
        }
        for (String name : List.of("upstream.jar", "babric.zip", "gabbro.jar", "testkit.jar", "client.jar", "instance.zip")) {
            Files.writeString(workDir.resolve(name), name);
        }
        Path serverJava = Path.of(System.getProperty("java.home"), "bin", "java");
        ClientBenchmark.Options options = ClientBenchmark.Options.parse(new String[] {
            "--project-dir", workDir.toString(),
            "--java", serverJava.toString(),
            "--upstream-jar", workDir.resolve("upstream.jar").toString(),
            "--babric-zip", workDir.resolve("babric.zip").toString(),
            "--gabbro-jar", workDir.resolve("gabbro.jar").toString(),
            "--testkit-jar", workDir.resolve("testkit.jar").toString(),
            "--client-jar", workDir.resolve("client.jar").toString(),
            "--instance-zip", workDir.resolve("instance.zip").toString(),
            "--client-java-raw", java17.toString(),
            "--client-java-supplied", "yes",
            "--backend-raw", "headless",
            "--backend-supplied", "yes"
        });
        assertEquals("headless", options.backend);
        assertTrue(options.headless());
        IllegalArgumentException prismJfr = assertThrows(IllegalArgumentException.class, () -> ClientBenchmark.Options.parse(new String[] {
            "--project-dir", workDir.toString(),
            "--java", serverJava.toString(),
            "--upstream-jar", workDir.resolve("upstream.jar").toString(),
            "--babric-zip", workDir.resolve("babric.zip").toString(),
            "--gabbro-jar", workDir.resolve("gabbro.jar").toString(),
            "--testkit-jar", workDir.resolve("testkit.jar").toString(),
            "--client-jar", workDir.resolve("client.jar").toString(),
            "--instance-zip", workDir.resolve("instance.zip").toString(),
            "--client-java-raw", java17.toString(),
            "--client-java-supplied", "yes",
            "--backend-raw", "prism",
            "--backend-supplied", "yes",
            "--client-jfr-raw", "true",
            "--client-jfr-supplied", "yes",
            "--prism-raw", workDir.resolve("missing-prism").toString(),
            "--prism-supplied", "yes"
        }));
        assertTrue(prismJfr.getMessage().contains("client JFR"));
    }

    private static Thread publisher(Path vanilla, Path overlay, Path merged, List<Throwable> failures) {
        return new Thread(() -> {
            try {
                HeadlessGameJar.publish(vanilla, overlay, merged);
            } catch (Throwable thrown) {
                failures.add(thrown);
            }
        });
    }

    private static void rethrowPublishFailures(List<Throwable> failures) throws Exception {
        if (failures.isEmpty()) {
            return;
        }
        Throwable primary = failures.get(0);
        for (int index = 1; index < failures.size(); index++) {
            primary.addSuppressed(failures.get(index));
        }
        if (primary instanceof Exception exception) {
            throw exception;
        }
        if (primary instanceof Error error) {
            throw error;
        }
        throw new RuntimeException(primary);
    }

    private static Process publisherProcess(
            Path workDir, String name, Path vanilla, Path overlay, Path merged) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(
                javaBinary(),
                "-cp",
                classpath(),
                HeadlessPublishProbe.class.getName(),
                vanilla.toString(),
                overlay.toString(),
                merged.toString());
        builder.redirectOutput(workDir.resolve(name + ".log").toFile());
        builder.redirectErrorStream(true);
        return builder.start();
    }

    private static String publisherOutput(Path workDir, String name) throws Exception {
        Path log = workDir.resolve(name + ".log");
        return Files.isRegularFile(log) ? Files.readString(log) : "";
    }

    private static void destroy(Process process) {
        if (process != null && process.isAlive()) {
            process.destroyForcibly();
        }
    }

    private static void assertNoPartialFiles(Path workDir) throws Exception {
        try (var listing = Files.list(workDir)) {
            assertEquals(List.of(), listing.filter(path -> path.getFileName().toString().endsWith(".partial")).toList());
        }
    }

    private static String javaBinary() {
        String name = System.getProperty("os.name", "").toLowerCase().contains("win") ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", name).toString();
    }

    private static String classpath() {
        return System.getProperty("java.class.path");
    }

    private static String cleanMaps() {
        StringBuilder maps = new StringBuilder();
        for (String phase : HeadlessNativeMaps.phases()) {
            maps.append("phase=").append(phase).append('\n')
                    .append("pid=1\n")
                    .append("inspection=ok\n")
                    .append("displaySockets=none\n")
                    .append("displayEnvironment=none\n")
                    .append("softwareRasterizer=false\n\n");
        }
        return maps.toString();
    }

    private static void writeJar(Path jar, Map<String, String> entries) throws Exception {
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(jar))) {
            for (Map.Entry<String, String> entry : entries.entrySet()) {
                output.putNextEntry(new ZipEntry(entry.getKey()));
                output.write(entry.getValue().getBytes());
                output.closeEntry();
            }
        }
    }
}
