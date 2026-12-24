package org.gabbromc.gabbro.harness.bench;

import java.nio.file.Path;
import java.util.List;

/**
 * One server process for a differential case. The launch, ready wait, stop, and process teardown
 * are {@link ServerLaunch}. This type does not measure MSPT and does not open a benchmark window.
 */
public final class ServerSessions {
    private ServerSessions() {
    }

    public static final class Result {
        public final int exitCode;
        public final String logText;
        public final Path logFile;

        Result(int exitCode, String logText, Path logFile) {
            this.exitCode = exitCode;
            this.logText = logText;
            this.logFile = logFile;
        }
    }

    public static Result run(Path workDir, List<String> command, List<String> lines, List<String> markers)
            throws InterruptedException {
        ServerLaunch.Observation observation = ServerLaunch.runConsole(workDir, command, lines, markers);
        return new Result(observation.exitCode, observation.logText, observation.logFile);
    }
}
