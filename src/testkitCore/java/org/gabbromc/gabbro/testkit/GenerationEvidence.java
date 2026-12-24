package org.gabbromc.gabbro.testkit;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads {@code GABBRO_CHUNK_GENERATION} when a server build emits it.
 * A missing line stays unavailable. It is not treated as zero.
 */
public final class GenerationEvidence {
    private static final Pattern COUNT = Pattern.compile(
            "GABBRO_CHUNK_GENERATION phase=(ready|shutdown) count=([0-9]{1,9})");

    private GenerationEvidence() {
    }

    public static Result read(String log) {
        Integer ready = null;
        Integer shutdown = null;
        if (log != null) {
            Matcher matcher = COUNT.matcher(log);
            while (matcher.find()) {
                int count = Integer.parseInt(matcher.group(2));
                if ("ready".equals(matcher.group(1))) {
                    ready = count;
                } else {
                    shutdown = count;
                }
            }
        }
        if (ready == null || shutdown == null) {
            return new Result(false, -1, -1, -1);
        }
        return new Result(true, ready, shutdown, shutdown - ready);
    }

    public static final class Result {
        public final boolean present;
        public final int readyCount;
        public final int shutdownCount;
        public final int generatedAfterReady;

        Result(boolean present, int readyCount, int shutdownCount, int generatedAfterReady) {
            this.present = present;
            this.readyCount = readyCount;
            this.shutdownCount = shutdownCount;
            this.generatedAfterReady = generatedAfterReady;
        }
    }
}
