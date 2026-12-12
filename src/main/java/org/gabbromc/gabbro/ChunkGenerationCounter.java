package org.gabbromc.gabbro;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Counts {@code ChunkGenerator.generate} calls in this JVM.
 * The ready line is logged when the world finishes initializing. The shutdown line is the total.
 * A chunk loaded from a region file does not increment the count.
 */
public final class ChunkGenerationCounter {
    private static final AtomicInteger generated = new AtomicInteger();

    private ChunkGenerationCounter() {
    }

    public static void record() {
        generated.incrementAndGet();
    }

    public static void log(String phase) {
        GabbroServer.LOGGER.info("GABBRO_CHUNK_GENERATION phase={} count={}", phase, generated.get());
    }
}
