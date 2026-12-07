package org.example.kg.validate;

import org.example.kg.model.ExtractedExperiment;

import java.util.ArrayList;
import java.util.List;

public final class NumericValidator {

    private NumericValidator() {
    }

    public static List<String> validate(ExtractedExperiment experiment) {
        List<String> errors = new ArrayList<>();
        if (experiment.substrate() == null || experiment.substrate().isBlank()) {
            errors.add("missing substrate");
        }
        if (experiment.yieldPct() != null
                && (experiment.yieldPct() < 0 || experiment.yieldPct() > 100)) {
            errors.add("yield out of range: " + experiment.yieldPct());
        }
        if (experiment.eePct() != null
                && (experiment.eePct() < -100 || experiment.eePct() > 100)) {
            errors.add("ee out of range: " + experiment.eePct());
        }
        if (experiment.temperatureC() != null
                && (experiment.temperatureC() < -100 || experiment.temperatureC() > 400)) {
            errors.add("temperature out of range: " + experiment.temperatureC());
        }
        if (experiment.timeH() != null
                && (experiment.timeH() <= 0 || experiment.timeH() > 1000)) {
            errors.add("time out of range: " + experiment.timeH());
        }
        return errors;
    }
}
