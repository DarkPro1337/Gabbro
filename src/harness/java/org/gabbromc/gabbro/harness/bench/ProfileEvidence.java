package org.gabbromc.gabbro.harness.bench;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import jdk.jfr.consumer.RecordingFile;

/**
 * The one recording started by the console {@code profile} command.
 * A startup {@code StartFlightRecording} file is not accepted.
 */
final class ProfileEvidence {
    private ProfileEvidence() {
    }

    static String problem(Path workDir, String workload, String serverLog) {
        String completed = "GABBRO_PROFILE_COMPLETED workload=" + workload + " ";
        if (serverLog == null || !serverLog.contains(completed)) {
            return "missing GABBRO_PROFILE_COMPLETED";
        }
        Path directory = workDir.resolve("profiles").resolve(workload).resolve("1");
        Path recording = directory.resolve("recording.jfr");
        if (!Files.isRegularFile(recording)) {
            return "recording is missing";
        }
        try {
            if (Files.size(recording) <= 0L) {
                return "recording is empty";
            }
            try (RecordingFile file = new RecordingFile(recording)) {
                if (file.hasMoreEvents()) {
                    file.readEvent();
                }
            }
        } catch (IOException exception) {
            return "recording is unreadable";
        }
        String metrics = status(directory.resolve("metrics.properties"));
        String workloadStatus = status(directory.resolve("workload.properties"));
        if (!"completed".equals(metrics) || !"completed".equals(workloadStatus)) {
            return "profile evidence is not completed";
        }
        Path gc = directory.resolve("gc.properties");
        try {
            if (!Files.isRegularFile(gc) || Files.size(gc) <= 0L) {
                return "profile gc evidence is missing";
            }
        } catch (IOException exception) {
            return "profile gc evidence is missing";
        }
        return "";
    }

    static String uptimeBound(Path workDir, String workload, String key) {
        Path gc = workDir.resolve("profiles").resolve(workload).resolve("1").resolve("gc.properties");
        if (!Files.isRegularFile(gc)) {
            return "";
        }
        Properties properties = new Properties();
        try (var input = Files.newInputStream(gc)) {
            properties.load(input);
        } catch (IOException exception) {
            return "";
        }
        String value = properties.getProperty(key, "");
        return value == null ? "" : value.trim();
    }

    private static String status(Path file) {
        if (!Files.isRegularFile(file)) {
            return "";
        }
        Properties properties = new Properties();
        try (var input = Files.newInputStream(file)) {
            properties.load(input);
        } catch (IOException exception) {
            return "";
        }
        String status = properties.getProperty("status", "");
        return status == null ? "" : status.trim();
    }
}
