package org.gabbromc.gabbro;

import java.io.IOException;
import java.nio.file.Path;
import java.text.ParseException;
import jdk.jfr.Configuration;
import jdk.jfr.Recording;
import jdk.jfr.RecordingState;

/**
 * JDK flight recorder using the built-in {@code profile} configuration.
 * Available on Java 17 and Java 21. No recording exists until {@link #open(String)}.
 */
final class JdkFlightRecorder implements FlightRecorder {
    private final Recording recording;

    private JdkFlightRecorder(Recording recording) {
        this.recording = recording;
    }

    static FlightRecorder open(String workload) throws IOException {
        Recording recording;
        try {
            recording = new Recording(Configuration.getConfiguration("profile"));
        } catch (IOException | ParseException exception) {
            throw new IOException("JFR profile configuration is unavailable", exception);
        }
        recording.setName(workload);
        recording.setToDisk(true);
        recording.setDumpOnExit(false);
        return new JdkFlightRecorder(recording);
    }

    @Override
    public void prepare(Path destination) throws IOException {
        recording.setDestination(destination);
    }

    @Override
    public void start() {
        recording.start();
    }

    @Override
    public void stop() throws IOException {
        if (recording.getState() == RecordingState.RUNNING) {
            recording.stop();
        }
    }

    @Override
    public void close() {
        recording.close();
    }
}
