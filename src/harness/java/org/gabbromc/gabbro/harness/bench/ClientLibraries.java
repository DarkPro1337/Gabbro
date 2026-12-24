package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Places the hashed Fabric libraries the official client instance lists into Prism's
 * shared library folder. {@code --offline} keeps the player offline, and it also
 * stops Prism from downloading those jars itself.
 */
final class ClientLibraries {
    private static final Pattern NAME = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern SHA256 = Pattern.compile("\"sha256\"\\s*:\\s*\"([0-9a-fA-F]{64})\"");
    private static final Pattern URL = Pattern.compile("\"url\"\\s*:\\s*\"(https://[^\"]+)\"");

    private ClientLibraries() {
    }

    static void ensure(Path prismData, Path instanceDir) throws IOException {
        Path libraries = prismData.resolve("libraries");
        Path patches = instanceDir.resolve("patches");
        if (!Files.isDirectory(patches)) {
            throw new IllegalStateException("TestKit instance has no patches directory");
        }
        List<RemoteLibrary> wanted = new ArrayList<>();
        try (var listing = Files.list(patches)) {
            for (Path patch : listing.filter(path -> path.getFileName().toString().endsWith(".json")).toList()) {
                wanted.addAll(select(Files.readString(patch)));
            }
        }
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(20))
                .build();
        for (RemoteLibrary library : wanted) {
            install(libraries, library, uri -> download(client, uri));
        }
    }

    static List<RemoteLibrary> select(String json) {
        List<RemoteLibrary> found = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return found;
        }
        Matcher names = NAME.matcher(json);
        while (names.find()) {
            int objectStart = json.lastIndexOf('{', names.start());
            if (objectStart < 0) {
                continue;
            }
            String object = objectAt(json, objectStart);
            add(found, names.group(1), object);
        }
        return found;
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

    static Path mavenFile(Path libraries, String name) {
        String[] parts = name.split(":");
        if (parts.length != 3) {
            throw new IllegalArgumentException("library name is not group:artifact:version");
        }
        String group = parts[0];
        String artifact = parts[1];
        String version = parts[2];
        Path path = libraries;
        for (String segment : group.split("\\.")) {
            path = path.resolve(segment);
        }
        return path.resolve(artifact).resolve(version).resolve(artifact + "-" + version + ".jar");
    }

    static void install(Path libraries, RemoteLibrary library, Bytes source) throws IOException {
        Path destination = mavenFile(libraries, library.name);
        if (Files.isRegularFile(destination) && library.sha256.equalsIgnoreCase(BenchmarkFiles.sha256(destination))) {
            return;
        }
        System.out.println("Installing client library " + library.name);
        Path temporary = destination.resolveSibling(destination.getFileName().toString() + ".partial");
        Files.createDirectories(destination.getParent());
        byte[] body = source.get(library.uri());
        Files.write(temporary, body);
        String actual = BenchmarkFiles.sha256(temporary);
        if (!library.sha256.equalsIgnoreCase(actual)) {
            Files.deleteIfExists(temporary);
            throw new IllegalStateException("Client library hash does not match the instance patch: " + library.name);
        }
        try {
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
            Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void add(List<RemoteLibrary> found, String name, String body) {
        if (name.chars().filter(character -> character == ':').count() != 2 || body.contains("\"MMC-hint\"")) {
            return;
        }
        Matcher sha = SHA256.matcher(body);
        Matcher url = URL.matcher(body);
        if (!sha.find() || !url.find()) {
            return;
        }
        found.add(new RemoteLibrary(name, url.group(1), sha.group(1)));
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

    interface Bytes {
        byte[] get(URI uri) throws IOException;
    }

    static final class RemoteLibrary {
        final String name;
        final String url;
        final String sha256;

        RemoteLibrary(String name, String url, String sha256) {
            this.name = name;
            this.url = url;
            this.sha256 = sha256;
        }

        URI uri() {
            String base = url.endsWith("/") ? url : url + "/";
            String relative = mavenFile(Path.of("libraries"), name)
                    .toString()
                    .replace('\\', '/')
                    .substring("libraries/".length())
                    .replace("+", "%2B");
            return URI.create(base + relative);
        }
    }
}
