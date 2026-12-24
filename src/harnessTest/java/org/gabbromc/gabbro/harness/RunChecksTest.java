package org.gabbromc.gabbro.harness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RunChecksTest {
    @Test
    void exitZeroAndSavingChunksDoNotProveShutdown() {
        IllegalStateException missingStop = assertThrows(IllegalStateException.class, () -> RunChecks.requireRun(
                "0",
                """
                Starting Minecraft server on 127.0.0.1:35565
                Done (10ns)!
                Saving chunks
                """,
                "127.0.0.1",
                "35565"));
        assertTrue(missingStop.getMessage().contains("not in order"));

        IllegalStateException thrownShutdown = assertThrows(IllegalStateException.class, () -> RunChecks.requireRun(
                "0",
                healthyBody("35565") + "Caught throwable in shutdown sequence!\n",
                "127.0.0.1",
                "35565"));
        assertTrue(thrownShutdown.getMessage().contains("Caught throwable in shutdown sequence!"));
    }

    @Test
    void knownLog4jNoiseAndConsoleParseWarningAreNotFatal() {
        String log = """
                main ERROR Error processing element Queue ([Appenders: null]): CLASS_NOT_FOUND
                main ERROR Unable to locate appender "ServerGuiConsole" for logger config "root"
                main ERROR Unable to locate appender "IngameConsole" for logger config "root"
                Can't remove Log4J2 JNDI substitution Lookup
                Unrecognised gamemode "minecraft:gamemode/survival"
                Failed to load ban list: java.io.FileNotFoundException: banned-players.txt
                **** SERVER IS RUNNING IN OFFLINE/INSECURE MODE!
                Unexpected exception while parsing console command
                """ + healthyBody("35571");
        RunChecks.requirePlainBabric("0", log, "127.0.0.1", "35571");
    }

    @Test
    void wrongPortWildcardBindAndStaleShapeAreRejected() {
        assertThrows(IllegalStateException.class, () -> RunChecks.requireRun(
                "0", healthyBody("25565"), "127.0.0.1", "35565"));
        String wildcard = healthyBody("35565").replace("127.0.0.1:35565", "*:35565");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireRun("0", wildcard, "127.0.0.1", "35565"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireRun("1", healthyBody("35565"), "127.0.0.1", "35565"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireRun(
                "0",
                healthyBody("35565") + "Unexpected exception\n",
                "127.0.0.1",
                "35565"));
    }

    @Test
    void differentialShutdownReusesSmokeChecksAndGabbroCompletion() {
        RunChecks.requireDifferentialRun("0", healthyBody("35590"), "127.0.0.1", "35590", false);
        RunChecks.requireDifferentialRun("0", gabbroLog().replace("35572", "35590"), "127.0.0.1", "35590", true);
        assertThrows(IllegalStateException.class, () -> RunChecks.requireDifferentialRun(
                "0",
                healthyBody("35590") + "Caught throwable in shutdown sequence!\n",
                "127.0.0.1",
                "35590",
                false));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireDifferentialRun(
                "0",
                gabbroLog().replace("35572", "35590").replace("GABBRO_SHUTDOWN_COMPLETE\n", ""),
                "127.0.0.1",
                "35590",
                true));
        RunChecks.requireGabbroShutdown(gabbroLog());
        assertThrows(IllegalStateException.class, () -> RunChecks.requireGabbroShutdown(
                gabbroLog().replace("GABBRO_SHUTDOWN_BEGIN\n", "")));
    }

    @Test
    void gabbroRequiresInitializationBeforeReadyAndNormalReturnAfterSave() {
        RunChecks.requireGabbroRun("0", gabbroLog(), "127.0.0.1", "35572", "0.0.1-SNAPSHOT", "8.0.1", "false");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireGabbroRun(
                "0",
                gabbroLog() + "org.spongepowered.asm.mixin.injection.throwables.InvalidInjectionException: bad descriptor\n",
                "127.0.0.1",
                "35572",
                "0.0.1-SNAPSHOT",
                "8.0.1",
                "false"));

        String reversed = gabbroLog().replace("GABBRO_SHUTDOWN_COMPLETE\n", "");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireGabbroRun(
                "0", reversed, "127.0.0.1", "35572", "0.0.1-SNAPSHOT", "8.0.1", "false"));

        String mismatch = gabbroLog() + "GABBRO_THREAD_MISMATCH expected=main actual=Server thread\n";
        assertThrows(IllegalStateException.class, () -> RunChecks.requireGabbroRun(
                "0", mismatch, "127.0.0.1", "35572", "0.0.1-SNAPSHOT", "8.0.1", "false"));
    }

    @Test
    void loadedChunkLookupMustMatchWhetherTheProviderWasTransformed() {
        String enabled = gabbroLog()
                .replace("enabled=false", "enabled=true")
                .replace("Preparing level \"baseline\"",
                        "GABBRO_OPTIMIZATION id=loaded-chunk-lookup applied=true\nPreparing level \"baseline\"");
        RunChecks.requireGabbroRun("0", enabled, "127.0.0.1", "35572", "0.0.1-SNAPSHOT", "8.0.1", "true");

        String enabledWithoutApply = gabbroLog().replace("enabled=false", "enabled=true");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireGabbroRun(
                "0", enabledWithoutApply, "127.0.0.1", "35572", "0.0.1-SNAPSHOT", "8.0.1", "true"));

        String disabledButApplied = gabbroLog().replace(
                "Preparing level \"baseline\"",
                "GABBRO_OPTIMIZATION id=loaded-chunk-lookup applied=true\nPreparing level \"baseline\"");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireGabbroRun(
                "0", disabledButApplied, "127.0.0.1", "35572", "0.0.1-SNAPSHOT", "8.0.1", "false"));

        assertThrows(IllegalStateException.class, () -> RunChecks.requireGabbroRun(
                "0", gabbroLog(), "127.0.0.1", "35572", "0.0.1-SNAPSHOT", "8.0.1", "true"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireGabbroRun(
                "0", enabled, "127.0.0.1", "35572", "0.0.1-SNAPSHOT", "8.0.1", "false"));
        String missingFlag = gabbroLog().replace("GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=false\n", "");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireGabbroRun(
                "0", missingFlag, "127.0.0.1", "35572", "0.0.1-SNAPSHOT", "8.0.1", "false"));
    }

    @Test
    void enabledObservabilityRequiresConfigSummaryAndCleanMixinApply() {
        String enabled = gabbroLog()
                .replace("GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=false\n",
                        "GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=false\n"
                                + "GABBRO_OBS_CONFIG loop=true phases=true periodic=true reportSeconds=1\n")
                + "GABBRO_OBS_SUMMARY ticks=20\n";
        RunChecks.requireObservabilityRun(
                "0",
                enabled,
                "127.0.0.1",
                "35572",
                "0.0.1-SNAPSHOT",
                "8.0.1",
                "false",
                "GABBRO_OBS_CONFIG loop=true phases=true periodic=true reportSeconds=1");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireObservabilityRun(
                "0",
                gabbroLog(),
                "127.0.0.1",
                "35572",
                "0.0.1-SNAPSHOT",
                "8.0.1",
                "false",
                "GABBRO_OBS_CONFIG loop=true phases=true periodic=true reportSeconds=1"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireObservabilityRun(
                "0",
                enabled.replace("GABBRO_OBS_SUMMARY ticks=20\n", ""),
                "127.0.0.1",
                "35572",
                "0.0.1-SNAPSHOT",
                "8.0.1",
                "false",
                "GABBRO_OBS_CONFIG loop=true phases=true periodic=true reportSeconds=1"));
    }

    @Test
    void profileWorkloadFlagMustMatchTheRequestedFlag(@TempDir Path root) throws Exception {
        Path workload = root.resolve("1/workload.properties");
        Files.createDirectories(workload.getParent());
        Files.writeString(workload, "loadedChunkLookup=false\n");
        RunChecks.requireWorkloadFlags(root, "false");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireWorkloadFlags(root, "true"));
        Files.writeString(workload, "status=completed\n");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireWorkloadFlags(root, "false"));
    }

    @Test
    void plainBabricRejectsGabbroAndHalplibe() {
        assertThrows(IllegalStateException.class, () -> RunChecks.requirePlainBabric(
                "0",
                healthyBody("35571") + "halplibe\n",
                "127.0.0.1",
                "35571"));
    }

    @Test
    void warmLoadRequiresAnUnchangedRegionFile() {
        RunChecks.requireRetainedRegions("2");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireRetainedRegions("0"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireRetainedRegions("nope"));
    }

    @Test
    void runtimeZipSkipsGameJarAndModsAndRejectsTraversal() {
        assertTrue(RunChecks.isRuntimeEntry("fabric-server-launch.jar"));
        assertTrue(RunChecks.isRuntimeEntry("libraries/net/fabricmc/fabric-loader/loader.jar"));
        assertFalse(RunChecks.isRuntimeEntry("server.jar"));
        assertFalse(RunChecks.isRuntimeEntry("mods/halplibe-6.2.0+8.0.1.jar"));
        assertFalse(RunChecks.isRuntimeEntry("start.bat"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireSafeZipEntry("../server.jar"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireSafeZipEntry("/tmp/server.jar"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireSafeZipEntry("C:/server.jar"));
        RunChecks.requireSafeZipEntry("libraries/net/fabricmc/fabric-loader/loader.jar");
    }

    @Test
    void modJarRejectsEmbeddedArchivesAndUpstreamEntries() {
        RunChecks.requireModEntry("fabric.mod.json", "false");
        RunChecks.requireModEntry("gabbro.mixins.json", "false");
        RunChecks.requireModEntry("org/gabbromc/gabbro/TickStats.class", "false");
        RunChecks.requireModEntry("org/", "false");
        RunChecks.requireModEntry("META-INF/MANIFEST.MF", "false");
        assertThrows(IllegalStateException.class, () -> RunChecks.requireModEntry("net/minecraft/server/MinecraftServer.class", "false"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireModEntry("libs/upstream.jar", "false"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireModEntry("org/gabbromc/gabbro/payload.bin", "true"));
        assertThrows(IllegalStateException.class, () -> RunChecks.requireModEntry("assets/minecraft/textures/block.png", "false"));
    }

    @Test
    void metadataPinsBtaAndMixinHooksStayMandatory() throws Exception {
        String mod = Files.readString(Path.of("src/main/resources/fabric.mod.json"));
        String mixins = Files.readString(Path.of("src/main/resources/gabbro.mixins.json"));
        String server = Files.readString(Path.of("src/main/java/org/gabbromc/gabbro/GabbroServer.java"));
        String mixin = Files.readString(Path.of("src/main/java/org/gabbromc/gabbro/mixin/MinecraftServerMixin.java"));
        assertTrue(mod.contains("\"minecraft\": \"8.0.1\""));
        assertFalse(mod.contains("\"minecraft\": \">="));
        assertTrue(mixins.contains("\"required\": true"));
        assertTrue(mixins.contains("\"defaultRequire\": 1"));
        assertTrue(server.contains("SUPPORTED_BTA_VERSION = \"8.0.1\""));
        assertEquals(6, count(mixin, "require = 1"));
        assertEquals(6, count(mixin, "expect = 1"));
        assertEquals(6, count(mixin, "allow = 1"));
        assertTrue(mixin.contains("method = \"doTick()V\""));
        assertTrue(mixin.contains("method = \"stopServer()V\""));
        assertTrue(mixin.contains("method = \"commandLineParser()V\""));
        assertTrue(mixin.contains("initWorld(Lnet/minecraft/core/world/save/ISaveFormat;Ljava/lang/String;J)V"));
    }

    private static int count(String text, String token) {
        int found = 0;
        int from = 0;
        while (true) {
            int at = text.indexOf(token, from);
            if (at < 0) {
                return found;
            }
            found++;
            from = at + token.length();
        }
    }

    private static String healthyBody(String port) {
        return """
                Loading Minecraft 8.0.1 with Fabric Loader 0.18.4-bta.11
                Starting Minecraft server on 127.0.0.1:%s
                Done (10ns)!
                Stopping server
                Saving chunks
                """.formatted(port);
    }

    private static String gabbroLog() {
        return """
                Loading Minecraft 8.0.1 with Fabric Loader 0.18.4-bta.11
                \t- gabbro 0.0.1-SNAPSHOT
                Compatibility level set to JAVA_17
                GABBRO_INITIALIZED version=0.0.1-SNAPSHOT bta=8.0.1
                GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=false
                GABBRO_CHUNK_GENERATION phase=ready count=4
                Preparing level "baseline"
                Starting Minecraft server on 127.0.0.1:35572
                Done (10ns)!
                GABBRO_SHUTDOWN_BEGIN
                Stopping server
                Saving chunks
                GABBRO_CHUNK_GENERATION phase=shutdown count=4
                GABBRO_SHUTDOWN_COMPLETE
                GABBRO_TICK_STATS count=101 meanMspt=65.838 p50=6.784 p95=20.754 p99=362.835 max=5499.467 over50ms=2 tps=20.012 window=101
                """;
    }
}
