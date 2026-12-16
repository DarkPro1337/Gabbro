package org.gabbromc.gabbro.harness.differential;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.gabbromc.gabbro.SectionBlockReadPoints;
import org.junit.jupiter.api.Test;

class SectionBlockReadCaseTest {
    @Test
    void theCaseComparesBothFlagsAndExpectsOutOfBoundsZero() {
        CaseDefinition definition = SectionBlockReadCases.reads();
        assertEquals("section-block-read", definition.id);
        assertEquals(2, definition.repetitions);
        assertEquals(2, definition.configurations.size());
        assertEquals("false", definition.configurations.get(0).optimization);
        assertEquals("true", definition.configurations.get(1).optimization);
        assertFalse(definition.configurations.get(0).serverProperties.contains("loaded-chunk-lookup"));
        assertTrue(definition.configurations.get(0).serverProperties.contains("section-block-read=false"));
        assertTrue(definition.configurations.get(1).serverProperties.contains("section-block-read=true"));
        assertEquals("0", definition.expected.get("scenario " + SectionBlockReadPoints.key(0, -1, 0)));
        assertEquals("0", definition.expected.get("scenario " + SectionBlockReadPoints.key(0, 256, 0)));
        assertEquals("0", definition.expected.get("scenario " + SectionBlockReadPoints.key(0, Integer.MIN_VALUE, 0)));
        assertFalse(definition.expected.containsKey("scenario " + SectionBlockReadPoints.key(0, 16, 0)));
        assertTrue(definition.compared.contains("scenario " + SectionBlockReadPoints.DELEGATE_KEY));
        assertTrue(definition.compared.contains("scenario " + SectionBlockReadPoints.SPAWN_CHUNK_KEY));
    }
}
