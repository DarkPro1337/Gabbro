package org.gabbromc.gabbro.harness.bench;

import java.util.concurrent.TimeUnit;

/**
 * Stops a process this driver started. It does not search for other Java or Prism processes.
 */
final class OwnedProcess {
    private OwnedProcess() {
    }

    static void destroy(Process process) {
        if (process == null || !process.isAlive()) {
            return;
        }
        process.descendants().forEach(child -> child.destroy());
        process.destroy();
        try {
            if (!process.waitFor(8, TimeUnit.SECONDS)) {
                process.descendants().forEach(child -> child.destroyForcibly());
                process.destroyForcibly();
                process.waitFor(8, TimeUnit.SECONDS);
            }
        } catch (InterruptedException exception) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }

    static boolean alive(Process process) {
        return process != null && process.isAlive();
    }
}
