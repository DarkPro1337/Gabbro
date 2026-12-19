package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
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
        assertTrue(controller.contains("stopDestroyBlock()V"));
        assertTrue(controller.contains("require = 1"));
    }

    @Test
    void nativeMapParserRejectsAWindowOrDisplayAndAllowsMappedGlfw() {
        HeadlessNativeMaps.Snapshot clean = new HeadlessNativeMaps.Snapshot(
                12L, Set.of("libglfw.so", "liblwjgl.so"), Set.of(), Set.of());
        assertEquals("", HeadlessNativeMaps.problem(clean));
        assertTrue(HeadlessNativeMaps.render("ready", clean).contains("glfwMapped=true"));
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
        StringBuilder maps = new StringBuilder();
        for (String phase : HeadlessNativeMaps.phases()) {
            maps.append("phase=").append(phase).append('\n')
                    .append("displaySockets=none\n")
                    .append("displayEnvironment=none\n")
                    .append("softwareRasterizer=false\n\n");
        }
        Files.writeString(workDir.resolve("client-native-maps.txt"), maps.toString());
        assertEquals("", HeadlessClientLaunch.evidenceProblem(workDir));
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

    private static String javaBinary() {
        String name = System.getProperty("os.name", "").toLowerCase().contains("win") ? "java.exe" : "java";
        return Path.of(System.getProperty("java.home"), "bin", name).toString();
    }

    private static String classpath() {
        return System.getProperty("java.class.path");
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
