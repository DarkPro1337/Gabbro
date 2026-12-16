package org.gabbromc.gabbro;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class SectionBlockReadFlagTest {
    @AfterEach
    void resetSelection() {
        SectionBlockReadFlag.resetForTests();
        LoadedChunkLookupFlag.resetForTests();
        System.clearProperty(SectionBlockReadFlag.PROPERTY);
        System.clearProperty(LoadedChunkLookupFlag.PROPERTY);
    }

    @Test
    void absentAndExplicitFalseStayOff() {
        assertFalse(SectionBlockReadFlag.parse(null));
        assertFalse(SectionBlockReadFlag.parse("false"));
        assertEquals("section-block-read", SectionBlockReadFlag.ID);
        assertEquals("gabbro.optimization.section-block-read", SectionBlockReadFlag.PROPERTY);
    }

    @Test
    void explicitTrueIsOnAndMalformedValuesAreRejected() {
        assertTrue(SectionBlockReadFlag.parse("true"));
        assertThrows(IllegalArgumentException.class, () -> SectionBlockReadFlag.parse(""));
        assertThrows(IllegalArgumentException.class, () -> SectionBlockReadFlag.parse("TRUE"));
        assertThrows(IllegalArgumentException.class, () -> SectionBlockReadFlag.parse("1"));
    }

    @Test
    void selectionIsFrozenAndIndependentOfTheLookupFlag() {
        assertThrows(IllegalStateException.class, SectionBlockReadFlag::enabled);

        System.setProperty(SectionBlockReadFlag.PROPERTY, "true");
        System.setProperty(LoadedChunkLookupFlag.PROPERTY, "false");
        assertTrue(SectionBlockReadFlag.select());
        assertFalse(LoadedChunkLookupFlag.select());
        System.setProperty(SectionBlockReadFlag.PROPERTY, "false");
        assertTrue(SectionBlockReadFlag.enabled());
        assertFalse(LoadedChunkLookupFlag.enabled());
        assertThrows(IllegalStateException.class, SectionBlockReadFlag::select);

        SectionBlockReadFlag.resetForTests();
        LoadedChunkLookupFlag.resetForTests();
        System.setProperty(SectionBlockReadFlag.PROPERTY, "false");
        System.setProperty(LoadedChunkLookupFlag.PROPERTY, "true");
        assertFalse(SectionBlockReadFlag.select());
        assertTrue(LoadedChunkLookupFlag.select());
        assertFalse(SectionBlockReadFlag.enabled());
        assertTrue(LoadedChunkLookupFlag.enabled());
    }
}
