package org.example.kg.external;

import java.util.List;

/**
 * One literature result, normalized across sources so the solve workflow can
 * merge and de-duplicate them. {@code source} records where it came from
 * (openalex / crossref), which the UI shows.
 */
public record LiteratureWork(
        String source,
        String externalId,
        String doi,
        String title,
        Integer year,
        Integer citedBy,
        String venue,
        List<String> authors,
        String abstractText
) {

    public LiteratureWork {
        authors = authors == null ? List.of() : List.copyOf(authors);
    }
}
