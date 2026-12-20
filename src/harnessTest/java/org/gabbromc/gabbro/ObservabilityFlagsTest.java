package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ObservabilityFlagsTest {
    @AfterEach
    void reset() {
        ObservabilityFlags.resetForTests();
        System.clearProperty(ObservabilityFlags.LOOP_PROPERTY);
        System.clearProperty(ObservabilityFlags.PHASES_PROPERTY);
        System.clearProperty(ObservabilityFlags.PERIODIC_PROPERTY);
        System.clearProperty(ObservabilityFlags.REPORT_SECONDS_PROPERTY);
    }

    @Test
    void absentFlagsStayOffWithASixtySecondReportDefault() {
        ObservabilityFlags.Snapshot snapshot = ObservabilityFlags.parse(null, null, null, null);
        assertFalse(snapshot.loop());
        assertFalse(snapshot.phases());
        assertFalse(snapshot.periodic());
        assertFalse(snapshot.active());
        assertEquals(60L, snapshot.reportSeconds());
        assertEquals(
                "GABBRO_OBS_CONFIG loop=false phases=false periodic=false reportSeconds=60",
                snapshot.toLogLine());
    }

    @Test
    void explicitFlagsAreIndependent() {
        ObservabilityFlags.Snapshot snapshot = ObservabilityFlags.parse("true", "false", "true", "15");
        assertTrue(snapshot.loop());
        assertFalse(snapshot.phases());
        assertTrue(snapshot.periodic());
        assertTrue(snapshot.active());
        assertEquals(15L, snapshot.reportSeconds());
    }

    @Test
    void malformedValuesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> ObservabilityFlags.parse("TRUE", null, null, null));
        assertThrows(IllegalArgumentException.class, () -> ObservabilityFlags.parse(null, "1", null, null));
        assertThrows(IllegalArgumentException.class, () -> ObservabilityFlags.parse(null, null, "yes", null));
        assertThrows(IllegalArgumentException.class, () -> ObservabilityFlags.parse(null, null, null, "0"));
        assertThrows(IllegalArgumentException.class, () -> ObservabilityFlags.parse(null, null, null, "abc"));
        assertThrows(IllegalArgumentException.class, () -> ObservabilityFlags.parseFlag("", ObservabilityFlags.LOOP_PROPERTY));
    }

    @Test
    void selectionIsFrozen() {
        assertThrows(IllegalStateException.class, ObservabilityFlags::current);
        System.setProperty(ObservabilityFlags.PHASES_PROPERTY, "true");
        assertTrue(ObservabilityFlags.select().phases());
        System.setProperty(ObservabilityFlags.PHASES_PROPERTY, "false");
        assertTrue(ObservabilityFlags.current().phases());
        assertThrows(IllegalStateException.class, ObservabilityFlags::select);
    }
}
