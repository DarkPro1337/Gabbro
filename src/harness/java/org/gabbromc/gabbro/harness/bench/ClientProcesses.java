package org.gabbromc.gabbro.harness.bench;

import java.nio.file.Path;

/**
 * Exit status for the Prism process this driver started, and identification of the owned game.
 * A game process known only by pid does not expose an exit code.
 */
final class ClientProcesses {
    static final String UNAVAILABLE = "unavailable";

    private ClientProcesses() {
    }

    static String exitStatus(Process process) {
        if (process == null || process.isAlive()) {
            return UNAVAILABLE;
        }
        try {
            return Integer.toString(process.exitValue());
        } catch (IllegalThreadStateException exception) {
            return UNAVAILABLE;
        }
    }

    static boolean observed(String status) {
        return status != null && !status.isBlank() && !UNAVAILABLE.equals(status);
    }

    static String gameExit(String prismLog) {
        String marker = "Process exited with code ";
        int at = prismLog == null ? -1 : prismLog.lastIndexOf(marker);
        if (at < 0) {
            return UNAVAILABLE;
        }
        int start = at + marker.length();
        int end = start;
        while (end < prismLog.length() && Character.isDigit(prismLog.charAt(end))) {
            end++;
        }
        if (end == start) {
            return UNAVAILABLE;
        }
        return prismLog.substring(start, end);
    }

    static Selection selectGame(ProcessHandle reported, Path instanceDir, Process launcher) {
        boolean stale = false;
        ProcessHandle game = null;
        if (reported != null && reported.isAlive()) {
            if (ClientBenchmark.ownedClient(reported, instanceDir, launcher)) {
                game = reported;
            } else {
                stale = true;
            }
        }
        if (game == null && launcher != null) {
            String instance = instanceDir.toString();
            game = launcher.descendants()
                    .filter(ProcessHandle::isAlive)
                    .filter(child -> matchesInstance(child, instance))
                    .findFirst()
                    .orElse(null);
        }
        return new Selection(game, stale);
    }

    private static boolean matchesInstance(ProcessHandle handle, String instance) {
        String command = handle.info().commandLine().orElse("");
        return command.contains(instance) || command.contains("gabbro.testkit");
    }

    static final class Selection {
        final ProcessHandle game;
        final boolean stale;

        Selection(ProcessHandle game, boolean stale) {
            this.game = game;
            this.stale = stale;
        }
    }
}
