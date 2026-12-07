package org.example.kg.model;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;

public record PaperProfile(
        String paperType,
        String primaryGoal,
        List<String> secondaryGoals,
        List<String> evidenceFormats,
        double confidence,
        String rationale
) {

    public PaperProfile {
        secondaryGoals = secondaryGoals == null ? List.of() : List.copyOf(secondaryGoals);
        evidenceFormats = evidenceFormats == null ? List.of() : List.copyOf(evidenceFormats);
    }

    public static PaperProfile from(JsonNode node) {
        return new PaperProfile(
                node.path("paperType").asText("RESEARCH"),
                node.path("primaryGoal").asText("NEW_METHOD"),
                texts(node.path("secondaryGoals")),
                texts(node.path("evidenceFormats")),
                node.path("confidence").asDouble(0.5),
                node.path("rationale").asText(""));
    }

    private static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        if (array.isArray()) {
            array.forEach(item -> values.add(item.asText()));
        }
        return values;
    }
}
