package org.example.kg.pipeline;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class NameNormalizerTest {

    @Test
    void normalizesCaseWhitespaceAndTrailingPunctuation() {
        assertEquals("molecule:k3po4", NameNormalizer.key("molecule", " K3PO4. "));
    }

    @Test
    void unifiesHyphenVariants() {
        assertEquals(NameNormalizer.key("rt", "Ni-catalyzed coupling"),
                NameNormalizer.key("rt", "Ni–catalyzed  coupling"));
    }

    @Test
    void keepsDifferentNamesApart() {
        assertNotEquals(NameNormalizer.key("molecule", "DiploPhos"),
                NameNormalizer.key("molecule", "dppb"));
    }

    @Test
    void scopesPaperLocalLabels() {
        assertEquals("molecule:doi:x#1a", NameNormalizer.moleculeKey("doi:x", "1a"));
        assertNotEquals(NameNormalizer.moleculeKey("doi:x", "1a"),
                NameNormalizer.moleculeKey("doi:y", "1a"));
        assertEquals("molecule:doi:x#l24", NameNormalizer.moleculeKey("doi:x", "L24"));
    }

    @Test
    void keepsWellKnownCompoundsGlobal() {
        assertEquals("molecule:diplophos", NameNormalizer.moleculeKey("doi:x", "DiploPhos"));
        assertEquals("molecule:k3po4", NameNormalizer.moleculeKey("doi:x", "K3PO4"));
        assertEquals("molecule:ni(cod)2", NameNormalizer.moleculeKey("doi:x", "Ni(COD)2"));
    }
}
