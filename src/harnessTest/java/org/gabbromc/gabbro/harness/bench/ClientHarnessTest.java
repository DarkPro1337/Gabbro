package org.gabbromc.gabbro.harness.bench;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import jdk.jfr.Recording;
import org.gabbromc.gabbro.testkit.ControlLines;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ClientHarnessTest {
    @Test
    void controlChannelAcceptsTheSessionTokenAndTimesOut(@TempDir Path directory) throws Exception {
        String token = "22222222-2222-2222-2222-222222222222";
        try (ControlServer server = ControlServer.open()) {
            Thread client = new Thread(() -> send(server.port(), ControlLines.hello(token, 7L) + "\nREADY x=1.000 y=2.000 z=3.000 dimension=0 ticks=0\n"));
            client.start();
            server.acceptHello(token, 5_000L);
            ControlLines.Message ready = server.await(message -> "READY".equals(message.type), 2_000L);
            assertEquals("READY", ready.type);
            assertEquals(7L, server.clientPid());
            assertNull(server.await(message -> "COMPLETED".equals(message.type), 200L));
            client.join(2_000L);
        }
        assertTrue(directory.toString() != null);
    }

    @Test
    void controlChannelRejectsADifferentToken() throws Exception {
        try (ControlServer server = ControlServer.open()) {
            Thread client = new Thread(() -> send(
                    server.port(),
                    ControlLines.hello("33333333-3333-3333-3333-333333333333", 9L) + "\n"));
            client.start();
            assertThrows(IllegalStateException.class, () -> server.acceptHello(
                    "44444444-4444-4444-4444-444444444444", 5_000L));
            client.join(2_000L);
        }
    }

    @Test
    void profileLaunchDoesNotStartASecondRecording(@TempDir Path directory) {
        List<String> command = ClientBenchmark.serverCommand(Path.of("java"), directory, true, "");
        assertTrue(command.stream().noneMatch(argument -> argument.contains("StartFlightRecording")));
        assertTrue(command.stream().anyMatch(argument -> argument.contains("gabbro.profile.directory")));
    }

    @Test
    void completionRequiresExitShutdownAndClientDisconnect() {
        ClientRunChecks.Input input = healthy();
        assertEquals("", ClientRunChecks.reason(input));
        input.exiting = false;
        assertEquals("client-disconnect", ClientRunChecks.reason(input));
        input = healthy();
        input.clientForced = true;
        assertEquals("client-exit", ClientRunChecks.reason(input));
        input = healthy();
        input.clientDead = false;
        assertEquals("client-exit", ClientRunChecks.reason(input));
        input = healthy();
        input.serverDisconnect = false;
        assertEquals("server-disconnect", ClientRunChecks.reason(input));
        input = healthy();
        input.launcherExitObserved = true;
        input.launcherExitCode = 0;
        assertEquals("", ClientRunChecks.reason(input));
        input.launcherExitCode = 3;
        assertEquals("client-exit", ClientRunChecks.reason(input));
        input = healthy();
        input.clientExitObserved = true;
        input.clientExitCode = 0;
        assertEquals("", ClientRunChecks.reason(input));
        input.clientExitCode = 1;
        assertEquals("client-exit", ClientRunChecks.reason(input));
        assertFalse(ClientRunChecks.serverSawDisconnect("GabbroTestKit lost connection: Internal exception"));
        assertTrue(ClientRunChecks.serverSawDisconnect("GabbroTestKit lost connection: disconnect.quitting"));
        assertEquals("false", ClientRunChecks.loadedChunkRequest("absent"));
        assertEquals("false", ClientRunChecks.loadedChunkRequest("false"));
        assertEquals("true", ClientRunChecks.loadedChunkRequest("true"));
        input = healthy();
        input.requestedLoadedChunkLookup = "true";
        assertEquals("optimization", ClientRunChecks.reason(input));
        input = healthy();
        input.serverForced = true;
        input.serverGraceful = false;
        assertEquals("server-shutdown", ClientRunChecks.reason(input));
        input = healthy();
        input.serverExitCode = 1;
        input.serverGraceful = false;
        assertEquals("server-shutdown", ClientRunChecks.reason(input));
        input = healthy();
        input.serverLog = input.serverLog.replace("GABBRO_SHUTDOWN_COMPLETE", "GABBRO_SHUTDOWN_ABORTED");
        assertEquals("server-shutdown", ClientRunChecks.reason(input));
        input = healthy();
        input.failure = "stuck";
        assertEquals("stuck", ClientRunChecks.reason(input));
        input = healthy();
        input.startupRecording = true;
        assertEquals("jfr", ClientRunChecks.reason(input));
    }

    @Test
    void gcSummarySeparatesTheProcessFromTheWindow() {
        String log = "[1.000s][info][gc     ] GC(0) Pause Young (Normal) 1.500ms\n"
                + "[10.000s][info][gc     ] GC(1) Pause Young (Normal) 4.000ms\n";
        String approximate = ClientGc.summarize(log, 9_000L, 11_000L, "", "");
        assertTrue(approximate.contains("process scope=process"));
        assertTrue(approximate.contains("pauses=2"));
        assertTrue(approximate.contains("clock=approximate-process-start"));
        assertTrue(approximate.contains("label=approximate"));
        assertTrue(approximate.contains("pauses=1"));
        String profiled = ClientGc.summarize(log, null, null, "0.5", "1.5");
        assertTrue(profiled.contains("clock=jvm-uptime"));
        assertTrue(profiled.contains("label=profile-boundaries"));
        assertFalse(profiled.contains("label=approximate"));
    }

    @Test
    void profileEvidenceRequiresTheCompletedRecording() throws Exception {
        Path directory = Files.createTempDirectory("gabbro-profile-evidence");
        try {
            assertProfileEvidence(directory);
        } finally {
            deleteQuietly(directory);
        }
    }

    private static void assertProfileEvidence(Path directory) throws Exception {
        assertEquals(
                "missing GABBRO_PROFILE_COMPLETED",
                ProfileEvidence.problem(directory, "connected-idle", "server"));
        Path evidence = directory.resolve("profiles").resolve("connected-idle").resolve("1");
        Files.createDirectories(evidence);
        Path recording = evidence.resolve("recording.jfr");
        try (Recording flight = new Recording()) {
            flight.start();
            flight.stop();
            flight.dump(recording);
        }
        Files.writeString(evidence.resolve("metrics.properties"), "status=completed\n");
        Files.writeString(evidence.resolve("workload.properties"), "status=completed\n");
        Files.writeString(evidence.resolve("gc.properties"), "fromSeconds=1.0\ntoSeconds=6.0\n");
        String log = "GABBRO_PROFILE_COMPLETED workload=connected-idle directory=session\n";
        assertEquals("", ProfileEvidence.problem(directory, "connected-idle", log));
        Path broken = directory.resolve("broken");
        Path brokenEvidence = broken.resolve("profiles").resolve("connected-idle").resolve("1");
        Files.createDirectories(brokenEvidence);
        Files.write(brokenEvidence.resolve("recording.jfr"), new byte[] {1, 2, 3, 4});
        Files.writeString(brokenEvidence.resolve("metrics.properties"), "status=completed\n");
        Files.writeString(brokenEvidence.resolve("workload.properties"), "status=completed\n");
        Files.writeString(brokenEvidence.resolve("gc.properties"), "fromSeconds=1.0\n");
        assertEquals("recording is unreadable", ProfileEvidence.problem(broken, "connected-idle", log));
    }

    @Test
    void instanceCommandDoesNotMatchAnUnrelatedProcess() {
        assertFalse(ClientInstance.commandUsesInstance("java -jar server.jar", "C:/Prism/instances/gabbro-testkit"));
        assertTrue(ClientInstance.commandUsesInstance(
                "prismlauncher.exe --launch gabbro-testkit --offline GabbroTestKit",
                "C:/Prism/instances/gabbro-testkit"));
        assertFalse(ClientInstance.commandUsesInstance(
                "javaw.exe -Duser.dir=C:/Prism/instances/Better than Adventure!",
                "C:/Prism/instances/gabbro-testkit"));
    }

    @Test
    void exitStatusUsesTheProcessCodeAndDoesNotInventZero() throws Exception {
        assertEquals("unavailable", ClientProcesses.exitStatus(null));
        assertEquals("unavailable", ClientProcesses.gameExit("launcher started"));
        assertEquals("0", ClientProcesses.gameExit("Process exited with code 0.\n"));
        assertEquals("0", ClientProcesses.gameExit("Process exited with code 3. Process exited with code 0."));
        assertEquals("3", ClientProcesses.gameExit("Process exited with code 3."));
        String executable = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("java.class.path");
        Process exiting = new ProcessBuilder(executable, "-cp", classpath, ClientHarnessTest.class.getName(), "exit", "3")
                .redirectErrorStream(true)
                .start();
        assertTrue(exiting.waitFor(15, java.util.concurrent.TimeUnit.SECONDS));
        assertEquals("3", ClientProcesses.exitStatus(exiting));
        Process running = sleeper(executable, classpath);
        try {
            assertEquals("unavailable", ClientProcesses.exitStatus(running));
            ClientProcesses.Selection selection = ClientProcesses.selectGame(
                    running.toHandle(), Path.of("gabbro-testkit"), null);
            assertTrue(selection.stale);
            assertNull(selection.game);
            assertTrue(running.isAlive());
        } finally {
            OwnedProcess.destroy(running);
        }
    }

    @Test
    void ownedProcessLeavesAnUnrelatedProcessAlive() throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String classpath = System.getProperty("java.class.path");
        Process owned = sleeper(java, classpath);
        Process unrelated = sleeper(java, classpath);
        try {
            assertFalse(ClientBenchmark.ownedClient(unrelated.toHandle(), Path.of("gabbro-testkit"), owned));
            OwnedProcess.destroy(owned);
            assertFalse(owned.isAlive());
            assertTrue(unrelated.isAlive());
        } finally {
            OwnedProcess.destroy(unrelated);
        }
    }

    @Test
    void fabricLibrariesAreInstalledFromThePatchHash(@TempDir Path directory) throws Exception {
        String json = """
                {
                  "libraries": [
                    {
                      "name": "org.ow2.asm:asm:9.9",
                      "url": "https://maven.fabricmc.net/",
                      "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                    },
                    {
                      "MMC-hint": "local",
                      "name": "net.fabricmc.fabric-loader:fabric-loader:0.18.4-bta.11"
                    }
                  ]
                }
                """;
        List<ClientLibraries.RemoteLibrary> selected = ClientLibraries.select(json);
        assertEquals(1, selected.size());
        assertEquals("org.ow2.asm:asm:9.9", selected.get(0).name);
        assertEquals(
                directory.resolve("libraries/org/ow2/asm/asm/9.9/asm-9.9.jar"),
                ClientLibraries.mavenFile(directory.resolve("libraries"), selected.get(0).name));
        byte[] body = "asm".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String hash = sha256(body);
        ClientLibraries.RemoteLibrary library = new ClientLibraries.RemoteLibrary(
                selected.get(0).name, selected.get(0).url, hash);
        ClientLibraries.install(directory.resolve("libraries"), library, uri -> body);
        Path jar = ClientLibraries.mavenFile(directory.resolve("libraries"), library.name);
        assertTrue(Files.isRegularFile(jar));
        assertThrows(IllegalStateException.class, () -> ClientLibraries.install(
                directory.resolve("libraries"),
                new ClientLibraries.RemoteLibrary(library.name, library.url, "ab".repeat(32)),
                uri -> "other".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    @Test
    void clientRuntimeMustBeJava17(@TempDir Path directory) throws Exception {
        Path home17 = directory.resolve("jdk-17.0.21");
        Path home21 = directory.resolve("jdk-21.0.4");
        writeJdk(home17, "17.0.21");
        writeJdk(home21, "21.0.4");
        Path serverJava = home21.resolve("bin").resolve("java.exe");
        Path resolved = ClientJava.scan(directory);
        assertEquals(home17.resolve("bin").resolve("javaw.exe"), resolved);
        assertTrue(ClientJava.isJava17(resolved));
        assertFalse(ClientJava.isJava17(serverJava));
        assertThrows(IllegalArgumentException.class, () -> ClientJava.require17(serverJava));
    }

    @Test
    void instancePreparationRefusesThePlayableInstance(@TempDir Path directory) {
        Path playable = directory.resolve("BTA_MANAGED_INSTANCE");
        assertThrows(IllegalArgumentException.class, () -> ClientInstance.prepare(
                playable, directory.resolve("missing.zip"), directory.resolve("client.jar"),
                directory.resolve("testkit.jar"), "java", ""));
        assertFalse(Files.exists(playable));
    }

    @Test
    void regionCensusDistinguishesNewFilesFromRewrites(@TempDir Path world) throws Exception {
        Path region = world.resolve("region");
        Files.createDirectories(region);
        Files.writeString(region.resolve("r.0.0.mcr"), "before");
        Map<String, String> before = RegionCensus.snapshot(world);
        Files.writeString(region.resolve("r.0.0.mcr"), "after");
        Files.writeString(region.resolve("r.1.0.mcr"), "new");
        RegionCensus.Comparison comparison = RegionCensus.compare(before, world);
        assertEquals(1, comparison.created);
        assertEquals(1, comparison.changed);
        assertTrue(comparison.detail.contains("created region/r.1.0.mcr"));
        assertTrue(comparison.detail.contains("rewritten region/r.0.0.mcr"));
    }

    public static void main(String[] args) throws Exception {
        if ("exit".equals(args[0])) {
            System.exit(Integer.parseInt(args[1]));
        }
        Thread.sleep(Long.parseLong(args[0]));
    }

    private static String sha256(byte[] body) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] hash = digest.digest(body);
        StringBuilder text = new StringBuilder();
        for (byte value : hash) {
            text.append(String.format("%02x", value));
        }
        return text.toString();
    }

    private static ClientRunChecks.Input healthy() {
        ClientRunChecks.Input input = new ClientRunChecks.Input();
        input.exiting = true;
        input.clientCompleted = true;
        input.serverDisconnect = true;
        input.clientDead = true;
        input.serverGraceful = true;
        input.serverExitCode = 0;
        input.serverLog = """
                Loading Minecraft 8.0.1 with Fabric Loader 0.18.4-bta.11
                \t- gabbro 0.0.1-SNAPSHOT
                Compatibility level set to JAVA_17
                GABBRO_INITIALIZED version=0.0.1-SNAPSHOT bta=8.0.1
                GABBRO_OPTIMIZATION id=loaded-chunk-lookup enabled=false
                GABBRO_OPTIMIZATION id=section-block-read enabled=false
                GABBRO_CHUNK_GENERATION phase=ready count=0
                Preparing level "baseline"
                Starting Minecraft server on 127.0.0.1:35583
                Done (10ns)!
                [00:00:01] [Gabbro/INFO]: GABBRO_BENCH_OPEN index=1 warmupSeconds=2 measureSeconds=5
                [00:00:06] [Gabbro/INFO]: GABBRO_BENCH index=1 elapsedMs=5003 count=101 meanMspt=4.591 p50=4.516 p95=5.487 p99=7.274 max=7.597 over50ms=0 tps=20.004 window=101 meanIntervalMs=49.991 intervalMinusMeanMs=45.400 wallMs=5049 nominalMs=5000 overshootMs=49 lastReturnMs=5003 effectiveTps=20.001
                [00:00:07] [Gabbro/INFO]: GABBRO_SHUTDOWN_BEGIN
                Stopping server
                Saving chunks
                GABBRO_CHUNK_GENERATION phase=shutdown count=0
                GABBRO_SHUTDOWN_COMPLETE
                GABBRO_TICK_STATS count=101 meanMspt=4.591 p50=4.516 p95=5.487 p99=7.274 max=7.597 over50ms=0 tps=20.004 window=101
                """;
        input.benchLine = "GABBRO_BENCH index=1";
        input.serverLogPresent = true;
        input.clientLogPresent = true;
        return input;
    }

    private static void deleteQuietly(Path directory) {
        try (var walk = Files.walk(directory)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (Exception ignored) {
                    // A JFR dump can keep the file mapped until the process exits.
                }
            });
        } catch (Exception ignored) {
            // The assertions already ran.
        }
    }

    private static void writeJdk(Path home, String version) throws Exception {
        Files.createDirectories(home.resolve("bin"));
        Files.writeString(home.resolve("bin").resolve("java.exe"), "java");
        Files.writeString(home.resolve("bin").resolve("javaw.exe"), "javaw");
        Files.writeString(home.resolve("release"), "JAVA_VERSION=\"" + version + "\"\n");
    }

    private static Process sleeper(String java, String classpath) throws Exception {
        return new ProcessBuilder(java, "-cp", classpath, ClientHarnessTest.class.getName(), "30000")
                .redirectErrorStream(true)
                .start();
    }

    private static void send(int port, String text) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 5_000);
            BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
            BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            writer.write(text);
            writer.flush();
            socket.shutdownOutput();
            while (reader.readLine() != null) {
                // REJECT or a closed socket ends the client.
            }
        } catch (Exception ignored) {
            // A rejected token closes the socket.
        }
    }
}
