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
