package org.example.kg.external;

import java.util.List;

public record OpenAlexWork(
        String openalexId,
        String doi,
        String title,
        Integer year,
        Integer citedBy,
        String venue,
        List<String> authors,
        String abstractText
) {

    public OpenAlexWork {
        authors = authors == null ? List.of() : List.copyOf(authors);
    }
}
