package org.gabbromc.gabbro;

/**
 * Clocks used by observability. Durations use {@link #nanoTime()}. Wall-clock fields use
 * {@link #currentTimeMillis()} and exist only so a record can be lined up with a log timestamp.
 * The two clocks are not interchangeable.
 */
public interface ObservabilityClock {
    long nanoTime();

    long currentTimeMillis();

    ObservabilityClock SYSTEM = new ObservabilityClock() {
        @Override
        public long nanoTime() {
            return System.nanoTime();
        }

        @Override
        public long currentTimeMillis() {
            return System.currentTimeMillis();
        }
    };
}
