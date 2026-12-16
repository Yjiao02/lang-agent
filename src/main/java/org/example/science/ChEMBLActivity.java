package org.example.science;

public record ChEMBLActivity(
        String targetName,
        String standardType,
        String relation,
        String value,
        String units,
        Double pchemblValue,
        String organism,
        String assayId
) {
}
