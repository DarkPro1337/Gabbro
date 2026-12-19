package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Builds the disposable game JAR that Prism would produce: Minecraft b1.7.3 with
 * the BTA client applied as a jarmod. The inputs stay unmodified.
 */
final class HeadlessGameJar {
    static final String FORMAT = "2";

    private HeadlessGameJar() {
    }

    static Path merge(Path vanillaJar, Path btaJar, Path destination) throws IOException {
        Files.createDirectories(destination.getParent());
        Path temporary = destination.resolveSibling(destination.getFileName() + ".partial");
        Map<String, byte[]> entries = new LinkedHashMap<>();
        read(vanillaJar, entries);
        read(btaJar, entries);
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(temporary))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                output.putNextEntry(zipEntry);
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
        return destination;
    }

    static boolean current(Path destination, Path vanillaJar, Path btaJar) throws IOException {
        Path stamp = destination.resolveSibling(destination.getFileName() + ".sha256");
        if (!Files.isRegularFile(destination) || !Files.isRegularFile(stamp)) {
            return false;
        }
        return Files.readString(stamp).trim().equals(stampText(vanillaJar, btaJar));
    }

    static void writeStamp(Path destination, Path vanillaJar, Path btaJar) throws IOException {
        Path stamp = destination.resolveSibling(destination.getFileName() + ".sha256");
        Files.writeString(stamp, stampText(vanillaJar, btaJar) + "\n");
    }

    private static String stampText(Path vanillaJar, Path btaJar) {
        return FORMAT + " " + BenchmarkFiles.sha256(vanillaJar) + " " + BenchmarkFiles.sha256(btaJar);
    }

    private static void read(Path jar, Map<String, byte[]> entries) throws IOException {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            var listing = zip.entries();
            while (listing.hasMoreElements()) {
                ZipEntry entry = listing.nextElement();
                String name = entry.getName().replace('\\', '/');
                if (name.contains("..") || signature(name)) {
                    continue;
                }
                if (entry.isDirectory() || name.endsWith("/")) {
                    entries.put(name.endsWith("/") ? name : name + "/", new byte[0]);
                    continue;
                }
                try (InputStream input = zip.getInputStream(entry)) {
                    entries.put(name, input.readAllBytes());
                }
            }
        }
    }

    private static boolean signature(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        return upper.startsWith("META-INF/")
                && (upper.endsWith(".SF") || upper.endsWith(".RSA") || upper.endsWith(".DSA") || upper.endsWith(".EC"));
    }
}
