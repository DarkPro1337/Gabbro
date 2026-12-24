package org.gabbromc.gabbro.harness.bench;

import org.gabbromc.gabbro.harness.RunChecks;

/**
 * Decides whether one TestKit run may be published as completed.
 * A forced process exit is not a graceful shutdown.
 */
final class ClientRunChecks {
    static final String MOD_VERSION = "0.0.1-SNAPSHOT";
    static final String GAME_VERSION = "8.0.1";

    private ClientRunChecks() {
    }

    static String reason(Input input) {
        if (input.failure != null && !input.failure.isBlank()) {
            return token(input.failure);
        }
        if (!input.exiting) {
            return "client-disconnect";
        }
        if (!input.clientCompleted) {
            return "client-complete";
        }
        if (!input.serverDisconnect) {
            return "server-disconnect";
        }
        if (input.clientForced || !input.clientDead) {
            return "client-exit";
        }
        if (input.clientExitObserved && input.clientExitCode != 0) {
            return "client-exit";
        }
        if (input.launcherExitObserved && input.launcherExitCode != 0) {
            return "client-exit";
        }
        if (input.serverForced || !input.serverGraceful || input.serverExitCode != 0) {
            return "server-shutdown";
        }
        try {
            RunChecks.requireGabbroRun(
                    Integer.toString(input.serverExitCode),
                    input.serverLog,
                    "127.0.0.1",
                    ClientBenchmark.PORT,
                    MOD_VERSION,
                    GAME_VERSION,
                    loadedChunkRequest(input.requestedLoadedChunkLookup));
            BenchEvents.requireOrder(input.serverLog, 1, true);
        } catch (RuntimeException exception) {
            String message = exception.getMessage() == null ? "" : exception.getMessage();
            if (message.contains("exit code")) {
                return "server-exit";
            }
            if (message.contains("window") || message.contains("Benchmark line")) {
                return "server-window";
            }
            if (message.contains("Shutdown") || message.contains("ready, Stopping")) {
                return "server-shutdown";
            }
            if (message.contains("loaded-chunk") || message.contains("Loaded-chunk")) {
                return "optimization";
            }
            if (message.contains("generation") || message.contains("Chunk generation")) {
                return "generation";
            }
            return "server-lifecycle";
        }
        if (input.benchLine == null || input.benchLine.isBlank()) {
            return "server-window";
        }
        if (input.profile && (input.profileProblem != null && !input.profileProblem.isBlank())) {
            return "jfr";
        }
        if (input.startupRecording) {
            return "jfr";
        }
        if (input.generated) {
            return "generation";
        }
        if (input.optimizationProblem != null && !input.optimizationProblem.isBlank()) {
            return "optimization";
        }
        if (!input.serverLogPresent || !input.clientLogPresent) {
            return "evidence";
        }
        if (input.configProblem != null && !input.configProblem.isBlank()) {
            return "client-config";
        }
        if (input.headlessProblem != null && !input.headlessProblem.isBlank()) {
            return token(input.headlessProblem);
        }
        return "";
    }

    static boolean serverSawDisconnect(String log) {
        return log != null && log.contains("lost connection: disconnect.quitting");
    }

    /**
     * Absent matches the server default, which is disabled. The strict checker only accepts
     * {@code true} or {@code false}, and the log must show that same value.
     */
    static String loadedChunkRequest(String requested) {
        if ("true".equals(requested)) {
            return "true";
        }
        if ("false".equals(requested) || "absent".equals(requested) || requested == null || requested.isBlank()) {
            return "false";
        }
        throw new IllegalArgumentException("loaded-chunk lookup request is not true, false, or absent");
    }

    private static String token(String failure) {
        String cleaned = failure.toLowerCase().replace('_', '-');
        int space = cleaned.indexOf(' ');
        if (space > 0) {
            cleaned = cleaned.substring(0, space);
        }
        if (cleaned.matches("[a-z][a-z0-9-]{0,40}")) {
            return cleaned;
        }
        return "failed";
    }

    static final class Input {
        String failure = "";
        boolean exiting;
        boolean clientCompleted;
        boolean serverDisconnect;
        boolean clientForced;
        boolean clientDead;
        boolean clientExitObserved;
        int clientExitCode = -1;
        boolean launcherExitObserved;
        int launcherExitCode = -1;
        boolean serverForced;
        boolean serverGraceful;
        int serverExitCode = -1;
        String serverLog = "";
        String benchLine;
        boolean profile;
        String profileProblem = "";
        boolean startupRecording;
        boolean generated;
        String optimizationProblem = "";
        boolean serverLogPresent;
        boolean clientLogPresent;
        String configProblem = "";
        String requestedLoadedChunkLookup = "false";
        String headlessProblem = "";
    }
}
