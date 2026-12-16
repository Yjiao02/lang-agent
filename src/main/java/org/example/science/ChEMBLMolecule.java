package org.example.science;

public record ChEMBLMolecule(
        String chemblId,
        String preferredName,
        String moleculeType,
        String maxPhase,
        Integer firstApproval,
        String canonicalSmiles
) {
}
