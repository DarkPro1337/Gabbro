package org.gabbromc.gabbro;

import java.io.IOException;

final class JdkFlightRecorders implements FlightRecorders {
    @Override
    public FlightRecorder open(String workload) throws IOException {
        return JdkFlightRecorder.open(workload);
    }
}
