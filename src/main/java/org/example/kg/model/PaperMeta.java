package org.example.kg.model;

import java.util.List;

public record PaperMeta(String title, List<String> authors, String venue, Integer year, String doi) {

    public PaperMeta {
        authors = authors == null ? List.of() : List.copyOf(authors);
    }
}
