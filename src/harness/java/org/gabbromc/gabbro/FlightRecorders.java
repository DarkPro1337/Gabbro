package org.gabbromc.gabbro;

import java.io.IOException;

/** Opens one recorder when a profile command is accepted. */
interface FlightRecorders {
    FlightRecorder open(String workload) throws IOException;
}
