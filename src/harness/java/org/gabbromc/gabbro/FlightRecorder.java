package org.gabbromc.gabbro;

import java.io.IOException;
import java.nio.file.Path;

/**
 * One flight recording. Preparation, start, and disk writes stay off the measured tick.
 */
interface FlightRecorder {
    void prepare(Path destination) throws IOException;

    void start();

    void stop() throws IOException;

    void close();
}
