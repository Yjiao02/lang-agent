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
}
