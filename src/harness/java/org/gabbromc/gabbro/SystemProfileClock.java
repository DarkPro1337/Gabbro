package org.gabbromc.gabbro;

import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;

final class SystemProfileClock implements ProfileClock {
    private final RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();

    @Override
    public long nanoTime() {
        return System.nanoTime();
    }

    @Override
    public long uptimeMillis() {
        return runtime.getUptime();
    }
}
