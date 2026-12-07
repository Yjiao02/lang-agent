package org.example.kg.model;

public record ExtractedExperiment(
        String localId,
        String reactionType,
        String substrate,
        String product,
        String catalyst,
        String ligand,
        String base,
        String solvent,
        String additive,
        Double temperatureC,
        Double timeH,
        Double yieldPct,
        Double eePct,
        String outcomeStatus,
        Evidence evidence
) {
}
