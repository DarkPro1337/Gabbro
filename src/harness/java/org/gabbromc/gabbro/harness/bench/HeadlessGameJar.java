package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Builds the disposable game JAR that Prism would produce: Minecraft b1.7.3 with
 * the BTA client applied as a jarmod. The inputs stay unmodified.
 * The published JAR is hashed. A stamp of the input hashes alone is not enough.
 * One destination is published at a time across threads and processes. A publisher
 * that finds a matching JAR and stamp after it acquires the lock leaves them in place.
 * Otherwise the stamp is replaced only after the JAR, so a reader cannot accept a torn pair.
 */
final class HeadlessGameJar {
    static final String FORMAT = "3";

    private static final ConcurrentHashMap<String, Object> PUBLICATION_MONITORS = new ConcurrentHashMap<>();

    private HeadlessGameJar() {
    }

    static Path publish(Path vanillaJar, Path btaJar, Path destination) throws IOException {
        Files.createDirectories(destination.getParent());
        return withPublicationLock(destination, () -> writePublished(vanillaJar, btaJar, destination));
    }

    static Path merge(Path vanillaJar, Path btaJar, Path destination) throws IOException {
        Files.createDirectories(destination.getParent());
        Map<String, byte[]> entries = new TreeMap<>();
        read(vanillaJar, entries);
        read(btaJar, entries);
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(destination))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                ZipEntry zipEntry = new ZipEntry(entry.getKey());
                zipEntry.setTime(0L);
                output.putNextEntry(zipEntry);
                output.write(entry.getValue());
                output.closeEntry();
            }
        }
        return destination;
    }

    static boolean current(Path destination, Path vanillaJar, Path btaJar) throws IOException {
        Path parent = destination.getParent();
        if (parent != null && !Files.isDirectory(parent)) {
            return false;
        }
        return withPublicationLock(destination, () -> consistent(destination, vanillaJar, btaJar));
    }

    static String gameJarSha256(Path destination) {
        if (!Files.isRegularFile(destination)) {
            return "unavailable";
        }
        return BenchmarkFiles.sha256(destination);
    }

    static Path stampPath(Path destination) {
        return destination.resolveSibling(destination.getFileName() + ".sha256");
    }

    private static Path writePublished(Path vanillaJar, Path btaJar, Path destination) throws IOException {
        if (consistent(destination, vanillaJar, btaJar)) {
            return destination;
        }
        String token = ProcessHandle.current().pid() + "-" + Thread.currentThread().getId();
        Path stamp = stampPath(destination);
        Path jarPartial = destination.resolveSibling(destination.getFileName() + "." + token + ".partial");
        Path stampPartial = stamp.resolveSibling(stamp.getFileName() + "." + token + ".partial");
        IOException failure = null;
        try {
            Files.deleteIfExists(jarPartial);
            Files.deleteIfExists(stampPartial);
            merge(vanillaJar, btaJar, jarPartial);
            String gameHash = BenchmarkFiles.sha256(jarPartial);
            Files.writeString(stampPartial, stampText(vanillaJar, btaJar, gameHash) + "\n", StandardCharsets.UTF_8);
            move(jarPartial, destination);
            move(stampPartial, stamp);
            if (!consistent(destination, vanillaJar, btaJar)) {
                throw new IOException("Merged game JAR failed integrity verification after publish: " + destination);
            }
            return destination;
        } catch (IOException exception) {
            failure = exception;
            throw exception;
        } finally {
            IOException cleanup = deletePartials(jarPartial, stampPartial);
            if (cleanup != null && failure != null) {
                failure.addSuppressed(cleanup);
            } else if (cleanup != null) {
                throw cleanup;
            }
        }
    }

    private static boolean consistent(Path destination, Path vanillaJar, Path btaJar) throws IOException {
        Path stamp = stampPath(destination);
        if (!Files.isRegularFile(destination) || !Files.isRegularFile(stamp)) {
            return false;
        }
        String recorded = Files.readString(stamp, StandardCharsets.UTF_8).trim();
        String actual = BenchmarkFiles.sha256(destination);
        return recorded.equals(stampText(vanillaJar, btaJar, actual));
    }

    private static <T> T withPublicationLock(Path destination, Publication<T> action) throws IOException {
        Path lockPath = publicationLock(destination);
        Object monitor = PUBLICATION_MONITORS.computeIfAbsent(monitorKey(lockPath), ignored -> new Object());
        synchronized (monitor) {
            try (FileChannel channel = FileChannel.open(
                            lockPath,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.READ,
                            StandardOpenOption.WRITE);
                    FileLock publication = channel.lock()) {
                return action.run();
            }
        }
    }

    private static Path publicationLock(Path destination) {
        return destination.resolveSibling(destination.getFileName() + ".publish.lock").toAbsolutePath().normalize();
    }

    private static String monitorKey(Path lockPath) {
        String key = lockPath.toString();
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win")) {
            return key.toLowerCase(Locale.ROOT);
        }
        return key;
    }

    private static String stampText(Path vanillaJar, Path btaJar, String gameJarSha256) {
        return "format=" + FORMAT
                + "\nvanillaSha256=" + BenchmarkFiles.sha256(vanillaJar)
                + "\nbtaSha256=" + BenchmarkFiles.sha256(btaJar)
                + "\ngameJarSha256=" + gameJarSha256;
    }

    private static void move(Path source, Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static IOException deletePartials(Path jarPartial, Path stampPartial) {
        IOException failure = deletePartial(jarPartial, null);
        return deletePartial(stampPartial, failure);
    }

    private static IOException deletePartial(Path partial, IOException failure) {
        try {
            Files.deleteIfExists(partial);
        } catch (IOException exception) {
            if (failure == null) {
                return exception;
            }
            failure.addSuppressed(exception);
        }
        return failure;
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

    @FunctionalInterface
    private interface Publication<T> {
        T run() throws IOException;
    }
}
