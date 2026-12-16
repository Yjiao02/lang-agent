package org.example.science;

public record PubChemCompound(
        Long cid,
        String iupacName,
        String molecularFormula,
        String molecularWeight,
        String canonicalSmiles,
        String isomericSmiles,
        String inchiKey
) {
}
