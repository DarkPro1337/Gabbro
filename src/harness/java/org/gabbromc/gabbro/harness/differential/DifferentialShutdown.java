package org.gabbromc.gabbro.harness.differential;

import java.nio.file.Path;
import org.gabbromc.gabbro.harness.RunChecks;

/**
 * Accepts a differential server execution only after the smoke shutdown checks.
 * Exit code 0 and {@code Saving chunks} are not enough: the pinned server can exit 0
 * after a shutdown exception, and {@code Saving chunks} can appear before a later save failure.
 */
public final class DifferentialShutdown {
    private DifferentialShutdown() {
    }

    public static final class Result {
        public final Attempt.Execution execution;
        public final String detail;

        Result(Attempt.Execution execution, String detail) {
            this.execution = execution;
            this.detail = detail == null ? "" : detail;
        }

        public boolean completed() {
            return execution == Attempt.Execution.COMPLETED;
        }
    }

    public static Result inspect(int exitCode, String log, boolean gabbro, String host, String port, Path logFile) {
        String where = logFile == null ? "the server log" : logFile.toString();
        if (exitCode != 0) {
            return new Result(Attempt.Execution.FAILED, "exit " + exitCode + " log " + where);
        }
        String text = log == null ? "" : log;
        if (!text.contains("Done (") || !text.contains("Saving chunks")) {
            return new Result(Attempt.Execution.INCOMPLETE, "server finished without a ready save log " + where);
        }
        try {
            RunChecks.requireDifferentialRun(Integer.toString(exitCode), text, host, port, gabbro);
            return new Result(Attempt.Execution.COMPLETED, "");
        } catch (RuntimeException exception) {
            String message = exception.getMessage() == null ? exception.toString() : exception.getMessage();
            return new Result(classify(message), message + " log " + where);
        }
    }

    private static Attempt.Execution classify(String message) {
        if (message.contains("not in order")
                || message.contains("missing ready line")
                || message.contains("server log is empty")) {
            return Attempt.Execution.INCOMPLETE;
        }
        return Attempt.Execution.FAILED;
    }
}
