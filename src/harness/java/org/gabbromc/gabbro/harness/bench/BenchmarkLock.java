package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * Exclusive lock for one benchmark invocation. A second invocation fails immediately.
 * The operating system releases the lock when this process exits, including after an
 * uncatchable kill that does not run shutdown hooks. That release does not stop a server
 * the driver was unable to destroy.
 */
public final class BenchmarkLock implements AutoCloseable {
    private final FileChannel channel;
    private final FileLock lock;

    private BenchmarkLock(FileChannel channel, FileLock lock) {
        this.channel = channel;
        this.lock = lock;
    }

    public static BenchmarkLock acquire(Path path) {
        FileChannel channel = null;
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            channel = FileChannel.open(
                    path,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.READ,
                    StandardOpenOption.WRITE);
            FileLock lock;
            try {
                lock = channel.tryLock();
            } catch (OverlappingFileLockException exception) {
                closeQuietly(channel);
                throw busy(path);
            }
            if (lock == null) {
                closeQuietly(channel);
                throw busy(path);
            }
            return new BenchmarkLock(channel, lock);
        } catch (IOException exception) {
            closeQuietly(channel);
            throw new IllegalStateException("Could not acquire benchmark lock " + path);
        }
    }

    @Override
    public void close() {
        try {
            lock.release();
        } catch (IOException exception) {
            closeQuietly(channel);
            throw new IllegalStateException("Could not release benchmark lock");
        }
        try {
            channel.close();
        } catch (IOException exception) {
            throw new IllegalStateException("Could not release benchmark lock");
        }
    }

    private static IllegalStateException busy(Path path) {
        return new IllegalStateException(
                "Another benchmark process holds "
                        + path
                        + ". This invocation stops instead of waiting. Benchmark runs are sequential.");
    }

    private static void closeQuietly(FileChannel channel) {
        if (channel == null) {
            return;
        }
        try {
            channel.close();
        } catch (IOException exception) {
            // The caller is already reporting the lock failure.
        }
    }
}
