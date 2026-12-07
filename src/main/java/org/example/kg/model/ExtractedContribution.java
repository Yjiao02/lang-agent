package org.example.kg.model;

import java.util.List;

public record ExtractedContribution(
        String localId,
        String type,
        String statement,
        String aboutKind,
        String aboutName,
        String aboutDefinition,
        List<String> supportedBy,
        Evidence evidence
) {

    public ExtractedContribution {
        supportedBy = supportedBy == null ? List.of() : List.copyOf(supportedBy);
    }
}
