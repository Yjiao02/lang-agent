package org.example.kg.validate;

import org.example.kg.model.Evidence;
import org.example.kg.model.ExtractedExperiment;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NumericValidatorTest {

    private static ExtractedExperiment exp(Double yield, Double ee, Double temp, String substrate) {
        return new ExtractedExperiment("E1", "Suzuki", substrate, "1a", "Ni(COD)2",
                "DiploPhos", "K3PO4", "2-MeTHF", null, temp, 20.0, yield, ee, "POSITIVE",
                new Evidence(4, "RESULTS", "quote"));
    }

    @Test
    void validExperimentHasNoErrors() {
        assertTrue(NumericValidator.validate(exp(87.0, 83.0, 70.0, "4-bromoacetophenone")).isEmpty());
    }

    @Test
    void flagsImpossibleYield() {
        assertEquals(List.of("yield out of range: 120.0"),
                NumericValidator.validate(exp(120.0, null, 70.0, "1a")));
    }

    @Test
    void flagsMissingSubstrate() {
        assertTrue(NumericValidator.validate(exp(87.0, null, 70.0, " ")).contains("missing substrate"));
    }
}
