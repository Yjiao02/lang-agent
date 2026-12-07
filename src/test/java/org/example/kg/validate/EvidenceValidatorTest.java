package org.example.kg.validate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EvidenceValidatorTest {

    private static final String PAGE = """
            The coupling of 4-bromoacetophenone with the boronic ester
            gave the desired product 1a in 87% yield (isolated).
            """;

    @Test
    void acceptsVerbatimQuoteAcrossLineBreaks() {
        assertTrue(EvidenceValidator.quoteLocatable(
                "gave the desired product 1a in 87% yield", PAGE));
    }

    @Test
    void acceptsQuoteWithEllipsis() {
        assertTrue(EvidenceValidator.quoteLocatable(
                "The coupling of 4-bromoacetophenone ... gave the desired product 1a", PAGE));
    }

    @Test
    void rejectsFabricatedQuote() {
        assertFalse(EvidenceValidator.quoteLocatable(
                "the reaction proceeded in quantitative yield with no side products", PAGE));
    }

    @Test
    void rejectsTooShortQuote() {
        assertFalse(EvidenceValidator.quoteLocatable("87%", PAGE));
    }
}
