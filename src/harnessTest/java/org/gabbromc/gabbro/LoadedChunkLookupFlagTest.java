package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LoadedChunkLookupFlagTest {
    @AfterEach
    void resetSelection() {
        LoadedChunkLookupFlag.resetForTests();
        System.clearProperty(LoadedChunkLookupFlag.PROPERTY);
    }

    @Test
    void absentAndExplicitFalseStayOff() {
        assertFalse(LoadedChunkLookupFlag.parse(null));
        assertFalse(LoadedChunkLookupFlag.parse("false"));
        assertFalse(LoadedChunkLookupFlag.selected("0", "no"));
        assertFalse(LoadedChunkLookupFlag.selected("true", null));
    }

    @Test
    void explicitTrueIsOn() {
        assertTrue(LoadedChunkLookupFlag.parse("true"));
        assertTrue(LoadedChunkLookupFlag.selected("true", "yes"));
        assertFalse(LoadedChunkLookupFlag.selected("false", "yes"));
    }

    @Test
    void malformedValuesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> LoadedChunkLookupFlag.parse(""));
        assertThrows(IllegalArgumentException.class, () -> LoadedChunkLookupFlag.parse("TRUE"));
        assertThrows(IllegalArgumentException.class, () -> LoadedChunkLookupFlag.parse("1"));
        assertThrows(IllegalArgumentException.class, () -> LoadedChunkLookupFlag.parse("yes"));
        assertThrows(IllegalArgumentException.class, () -> LoadedChunkLookupFlag.selected("true", "maybe"));
        assertThrows(IllegalArgumentException.class, () -> LoadedChunkLookupFlag.selected("0", "yes"));
    }

    @Test
    void selectionIsFrozenForBothConfigurations() {
        assertThrows(IllegalStateException.class, LoadedChunkLookupFlag::enabled);

        System.setProperty(LoadedChunkLookupFlag.PROPERTY, "true");
        assertTrue(LoadedChunkLookupFlag.select());
        System.setProperty(LoadedChunkLookupFlag.PROPERTY, "false");
        assertTrue(LoadedChunkLookupFlag.enabled());
        assertThrows(IllegalStateException.class, LoadedChunkLookupFlag::select);

        LoadedChunkLookupFlag.resetForTests();
        System.setProperty(LoadedChunkLookupFlag.PROPERTY, "false");
        assertFalse(LoadedChunkLookupFlag.select());
        System.clearProperty(LoadedChunkLookupFlag.PROPERTY);
        assertFalse(LoadedChunkLookupFlag.enabled());
        assertEquals(LoadedChunkLookupFlag.ID, "loaded-chunk-lookup");
    }
}
