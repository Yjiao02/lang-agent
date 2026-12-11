package org.example.kg.external;

import java.util.List;

/**
 * One paper in a field corpus: bibliographic metadata plus the references
 * needed to build a citation subgraph.
 */
public record FieldPaper(
        String openalexId,
        String doi,
        String title,
        Integer year,
        Integer citedBy,
        String venue,
        List<String> authors,
        String abstractText,
        String oaUrl,
        String pdfUrl,
        List<String> referencedWorks
) {

    public FieldPaper {
        authors = authors == null ? List.of() : List.copyOf(authors);
        referencedWorks = referencedWorks == null ? List.of() : List.copyOf(referencedWorks);
    }
}
