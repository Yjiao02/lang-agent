package org.example.kg.pipeline;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReactionTypeNormalizerTest {

    private final ReactionTypeNormalizer normalizer = new ReactionTypeNormalizer();

    @Test
    void stripsCategorySuffixes() {
        assertEquals("alkyl sulfinimidation",
                normalizer.sanitize("alkyl sulfinimidation optimization").orElseThrow());
        assertEquals("kinetic resolution",
                normalizer.sanitize("kinetic resolution study").orElseThrow());
    }

    @Test
    void dropsNonReactionCategories() {
        assertTrue(normalizer.sanitize("counterion effect study").isEmpty());
        assertTrue(normalizer.sanitize("mechanistic control experiment").isEmpty());
        assertTrue(normalizer.sanitize("sulfinimidate ester derivatization").isEmpty());
        assertTrue(normalizer.sanitize("optimization").isEmpty());
    }

    @Test
    void mapsDifferentPapersToSameFamily() {
        String first = normalizer.familyOf("Ni-catalyzed Suzuki–Miyaura coupling").orElseThrow();
        String second = normalizer
                .familyOf("Ni-catalyzed acyl-aziridine cross-electrophile coupling").orElseThrow();
        assertEquals("Ni-catalyzed cross-coupling", first);
        assertEquals(first, second, "both papers must meet on the same family node");
    }

    @Test
    void mapsSulfinimidation() {
        assertEquals("sulfinimidation",
                normalizer.familyOf("alkyl sulfinimidation").orElseThrow());
    }

    @Test
    void unknownReactionHasNoFamily() {
        assertTrue(normalizer.familyOf("some proprietary transformation").isEmpty());
    }
}
