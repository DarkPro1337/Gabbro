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

    static boolean waitUntilDead(Process process, long timeoutMillis) {
        if (!alive(process)) {
            return true;
        }
        try {
            return process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return !process.isAlive();
        }
    }

    static boolean waitUntilDead(ProcessHandle handle, long timeoutMillis) {
        if (handle == null || !handle.isAlive()) {
            return true;
        }
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        try {
            while (handle.isAlive() && System.nanoTime() < deadline) {
                Thread.sleep(200L);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        return !handle.isAlive();
    }
}
