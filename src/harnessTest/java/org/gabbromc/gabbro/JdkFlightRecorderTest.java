package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JdkFlightRecorderTest {
    @TempDir
    Path directory;

    @Test
    void profileConfigurationWritesAReadableRecording() throws Exception {
        Path recording = directory.resolve("recording.jfr");
        FlightRecorder flight = JdkFlightRecorder.open("diagnostic");
        try {
            flight.prepare(recording);
            flight.start();
            Thread.sleep(200L);
            flight.stop();
        } finally {
            flight.close();
        }
        byte[] header = Files.readAllBytes(recording);
        assertTrue(header.length > 4);
        assertEquals('F', header[0]);
        assertEquals('L', header[1]);
        assertEquals('R', header[2]);
        assertEquals(0, header[3]);

        String executable = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? "jfr.exe" : "jfr";
        Path tool = Path.of(System.getProperty("java.home"), "bin", executable);
        Process process = new ProcessBuilder(tool.toString(), "summary", recording.toString())
                .redirectErrorStream(true)
                .start();
        StringBuilder output = new StringBuilder();
        Thread reader = new Thread(() -> {
            try {
                output.append(new String(process.getInputStream().readAllBytes()));
            } catch (java.io.IOException exception) {
                output.append(exception.getMessage());
            }
        });
        reader.setDaemon(true);
        reader.start();
        assertTrue(process.waitFor(30, TimeUnit.SECONDS), output.toString());
        reader.join(5_000L);
        assertEquals(0, process.exitValue(), output.toString());
        assertTrue(output.toString().contains("Duration") || output.toString().contains("events"), output.toString());
    }
}
