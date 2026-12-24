package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Resolves the Fabric and LWJGL jars named by the official client instance zip.
 * Downloads go to {@code run/headless}, not a Prism cache. A hash mismatch stops the launch.
 */
final class HeadlessLibraries {
    static final String LOADER_SHA256 = "d498d0279a4a72fbc95b56a9c9f8be4ffc5838d516423ec11f21899abe86e4f9";
    static final String LOADER_ENTRY = "libraries/fabric-loader-0.18.4-bta.11.jar";

    private HeadlessLibraries() {
    }

    static final String MINECRAFT_SHA1 = "43db9b498cb67058d2e12d394e6507722e71bb45";
    static final String MINECRAFT_SHA256 = "af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c";
    static final String BTA_SHA256 = "389f042bfd5c02f2bb282303a679a2371e6d6d8c80c6d7afec0a9f48c749b982";

    static Path prepareGameJar(Path projectDir, Path vanillaJar, Path btaJar) throws IOException {
        HeadlessNativeMaps.requireSupportedPlatform();
        Path game = projectDir.resolve("run/headless/game");
        Files.createDirectories(game);
        return mergeGameJar(game.resolve("bta-8.0.1.jar"), vanillaJar, btaJar);
    }

    static Resolved ensure(Path projectDir, Path instanceZip, Path vanillaJar, Path btaJar) throws IOException {
        HeadlessNativeMaps.requireSupportedPlatform();
        Path root = projectDir.resolve("run/headless");
        Path libraries = root.resolve("libraries");
        Path natives = root.resolve("natives");
        Path game = root.resolve("game");
        Files.createDirectories(libraries);
        Files.createDirectories(natives);
        Files.createDirectories(game);
        Path gameJar = mergeGameJar(game.resolve("bta-8.0.1.jar"), vanillaJar, btaJar);
        Path loader = libraries.resolve("fabric-loader-0.18.4-bta.11.jar");
        extractLoader(instanceZip, loader);
        List<Path> classpath = new ArrayList<>();
        classpath.add(loader);
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        for (RemoteLibrary library : fabricLibraries(instanceZip)) {
            Path file = libraries.resolve(fileName(library.url));
            install(file, library, client);
            classpath.add(file);
        }
        List<Path> nativeJars = new ArrayList<>();
        for (RemoteLibrary library : lwjglLibraries(instanceZip)) {
            Path file = libraries.resolve(fileName(library.url));
            install(file, library, client);
            if (library.natives) {
                nativeJars.add(file);
            } else {
                classpath.add(file);
            }
        }
        extractNatives(nativeJars, natives);
        return new Resolved(root, libraries, natives, gameJar, List.copyOf(classpath));
    }

    static Path mergeGameJar(Path destination, Path vanillaJar, Path btaJar) throws IOException {
        requireMinecraft(vanillaJar);
        requireBta(btaJar);
        if (!HeadlessGameJar.current(destination, vanillaJar, btaJar)) {
            HeadlessGameJar.publish(vanillaJar, btaJar, destination);
        }
        if (!HeadlessGameJar.current(destination, vanillaJar, btaJar)) {
            throw new IllegalStateException("Merged game JAR failed integrity verification: " + destination);
        }
        return destination;
    }

    private static void requireMinecraft(Path jar) throws IOException {
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException(
                    "Minecraft b1.7.3 client JAR is missing at " + jar
                            + ". The BTA client JAR is a jarmod and cannot start alone.");
        }
        if (jar.toFile().length() != 1_465_375L
                || !MINECRAFT_SHA1.equalsIgnoreCase(sha1(jar))
                || !MINECRAFT_SHA256.equalsIgnoreCase(BenchmarkFiles.sha256(jar))) {
            throw new IllegalStateException("Minecraft b1.7.3 client JAR does not match client.lock: " + jar);
        }
    }

    private static void requireBta(Path jar) throws IOException {
        if (!Files.isRegularFile(jar) || !BTA_SHA256.equalsIgnoreCase(BenchmarkFiles.sha256(jar))) {
            throw new IllegalStateException("BTA client JAR does not match client.lock: " + jar);
        }
    }

    static List<RemoteLibrary> fabricLibraries(Path instanceZip) throws IOException {
        String json = zipText(instanceZip, "patches/net.fabricmc.fabric-loader.json");
        List<RemoteLibrary> found = new ArrayList<>();
        for (ClientLibraries.RemoteLibrary library : ClientLibraries.select(json)) {
            found.add(new RemoteLibrary(
                    library.name,
                    library.uri().toString().replace("%2B", "+"),
                    library.sha256,
                    null,
                    false));
        }
        return found;
    }

    static List<RemoteLibrary> lwjglLibraries(Path instanceZip) throws IOException {
        String json = zipText(instanceZip, "patches/org.lwjgl.json");
        List<RemoteLibrary> found = new ArrayList<>();
        int index = 0;
        while (true) {
            int nameAt = json.indexOf("\"name\": \"org.lwjgl:", index);
            if (nameAt < 0) {
                break;
            }
            String object = objectAt(json, libraryObjectStart(json, nameAt));
            index = nameAt + 6;
            String name = quoted(object, "name");
            if (name == null || !linuxLwjgl(name, object)) {
                continue;
            }
            String url = quoted(object, "url");
            String sha1 = quoted(object, "sha1");
            if (url == null || sha1 == null) {
                throw new IllegalStateException("LWJGL library is missing a URL or SHA-1: " + name);
            }
            found.add(new RemoteLibrary(name, url, null, sha1, name.contains("natives")));
        }
        if (found.isEmpty()) {
            throw new IllegalStateException("The client instance zip lists no Linux LWJGL 3.3.3 libraries");
        }
        return found;
    }

    static boolean linuxLwjgl(String name, String object) {
        if (name == null || !name.startsWith("org.lwjgl:") || name.contains("arm")) {
            return false;
        }
        if (name.contains("natives") && !name.contains("linux")) {
            return false;
        }
        if (object.contains("\"os\"") && !object.contains("\"linux\"")) {
            return false;
        }
        return name.endsWith(":3.3.3");
    }

    private static void extractLoader(Path instanceZip, Path destination) throws IOException {
        if (Files.isRegularFile(destination) && LOADER_SHA256.equalsIgnoreCase(BenchmarkFiles.sha256(destination))) {
            return;
        }
        try (ZipFile zip = new ZipFile(instanceZip.toFile())) {
            ZipEntry entry = zip.getEntry(LOADER_ENTRY);
            if (entry == null) {
                throw new IllegalStateException("Client instance zip is missing " + LOADER_ENTRY);
            }
            Path temporary = destination.resolveSibling(destination.getFileName() + ".partial");
            try (InputStream input = zip.getInputStream(entry)) {
                Files.copy(input, temporary, StandardCopyOption.REPLACE_EXISTING);
            }
            String actual = BenchmarkFiles.sha256(temporary);
            if (!LOADER_SHA256.equalsIgnoreCase(actual)) {
                Files.deleteIfExists(temporary);
                throw new IllegalStateException("Fabric loader SHA-256 " + actual + " does not match " + LOADER_SHA256);
            }
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void install(Path destination, RemoteLibrary library, HttpClient client) throws IOException {
        if (Files.isRegularFile(destination) && library.matches(destination)) {
            return;
        }
        System.out.println("Installing headless client library " + library.name);
        Path temporary = destination.resolveSibling(destination.getFileName() + ".partial");
        Files.createDirectories(destination.getParent());
        byte[] body = download(client, URI.create(library.url));
        Files.write(temporary, body);
        if (!library.matches(temporary)) {
            Files.deleteIfExists(temporary);
            throw new IllegalStateException("Client library hash does not match the instance patch: " + library.name);
        }
        Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
    }

    private static void extractNatives(List<Path> jars, Path natives) throws IOException {
        for (Path jar : jars) {
            try (ZipInputStream input = new ZipInputStream(Files.newInputStream(jar))) {
                ZipEntry entry;
                while ((entry = input.getNextEntry()) != null) {
                    String name = entry.getName().replace('\\', '/');
                    if (entry.isDirectory() || name.contains("..") || !name.endsWith(".so")) {
                        continue;
                    }
                    Path target = natives.resolve(Path.of(name).getFileName().toString());
                    Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static byte[] download(HttpClient client, URI uri) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(60)).GET().build();
        try {
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode() + " for " + uri);
            }
            return response.body();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("download interrupted for " + uri);
        }
    }

    static String zipText(Path zip, String entry) throws IOException {
        try (ZipFile archive = new ZipFile(zip.toFile())) {
            ZipEntry found = archive.getEntry(entry);
            if (found == null) {
                throw new IllegalStateException("Client instance zip is missing " + entry);
            }
            try (InputStream input = archive.getInputStream(found)) {
                return new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
        }
    }

    static int libraryObjectStart(String json, int nameAt) {
        int depth = 0;
        for (int index = nameAt; index >= 0; index--) {
            char character = json.charAt(index);
            if (character == '}') {
                depth++;
            } else if (character == '{') {
                if (depth == 0) {
                    return index;
                }
                depth--;
            }
        }
        return 0;
    }

    private static String objectAt(String json, int start) {
        int depth = 0;
        for (int index = start; index < json.length(); index++) {
            char character = json.charAt(index);
            if (character == '{') {
                depth++;
            } else if (character == '}') {
                depth--;
                if (depth == 0) {
                    return json.substring(start, index + 1);
                }
            }
        }
        return json.substring(start);
    }

    private static String quoted(String object, String key) {
        String needle = "\"" + key + "\"";
        int at = object.indexOf(needle);
        if (at < 0) {
            return null;
        }
        int colon = object.indexOf(':', at + needle.length());
        int first = object.indexOf('"', colon + 1);
        int second = object.indexOf('"', first + 1);
        if (colon < 0 || first < 0 || second < 0) {
            return null;
        }
        return object.substring(first + 1, second);
    }

    private static String fileName(String url) {
        int slash = url.lastIndexOf('/');
        return slash < 0 ? url : url.substring(slash + 1);
    }

    static String sha1(Path file) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            digest.update(Files.readAllBytes(file));
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception exception) {
            throw new IllegalStateException("Could not hash " + file);
        }
    }

    static final class RemoteLibrary {
        final String name;
        final String url;
        final String sha256;
        final String sha1;
        final boolean natives;

        RemoteLibrary(String name, String url, String sha256, String sha1, boolean natives) {
            this.name = name;
            this.url = url;
            this.sha256 = sha256;
            this.sha1 = sha1;
            this.natives = natives;
        }

        boolean matches(Path file) {
            if (sha256 != null) {
                return sha256.equalsIgnoreCase(BenchmarkFiles.sha256(file));
            }
            return sha1 != null && sha1.equalsIgnoreCase(sha1(file).toLowerCase(Locale.ROOT));
        }
    }

    static final class Resolved {
        final Path root;
        final Path libraries;
        final Path natives;
        final Path gameJar;
        final List<Path> classpath;

        Resolved(Path root, Path libraries, Path natives, Path gameJar, List<Path> classpath) {
            this.root = root;
            this.libraries = libraries;
            this.natives = natives;
            this.gameJar = gameJar;
            this.classpath = classpath;
        }
    }
}
