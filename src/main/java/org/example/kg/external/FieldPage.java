package org.example.kg.external;

import java.util.List;

public record FieldPage(List<FieldPaper> papers, String nextCursor, int total) {

    public FieldPage {
        papers = papers == null ? List.of() : List.copyOf(papers);
    }
}
