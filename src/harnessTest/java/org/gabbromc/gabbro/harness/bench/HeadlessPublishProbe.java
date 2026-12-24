package org.gabbromc.gabbro.harness.bench;

import java.nio.file.Path;

/** Child process for concurrent headless game JAR publication. It is not a server. */
public final class HeadlessPublishProbe {
    private HeadlessPublishProbe() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 3) {
            throw new IllegalArgumentException("expected vanilla, overlay, and destination");
        }
        HeadlessGameJar.publish(Path.of(args[0]), Path.of(args[1]), Path.of(args[2]));
    }
}
