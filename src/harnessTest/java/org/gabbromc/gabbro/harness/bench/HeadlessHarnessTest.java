package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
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
