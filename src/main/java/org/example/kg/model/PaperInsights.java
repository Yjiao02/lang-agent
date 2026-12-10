package org.example.kg.model;

import java.util.List;

/**
 * The "idea layer" of one paper: the problems it attacks, the techniques it
 * uses, and the semantic links between concepts, methods, reactions and
 * experiments. Extraction is cached separately from experiments so the two
 * can be re-run independently.
 */
public record PaperInsights(List<ExtractedProblem> problems,
                            List<ExtractedTechnique> techniques,
                            List<InsightLink> links) {

    public PaperInsights {
        problems = problems == null ? List.of() : List.copyOf(problems);
        techniques = techniques == null ? List.of() : List.copyOf(techniques);
        links = links == null ? List.of() : List.copyOf(links);
    }

    public static PaperInsights empty() {
        return new PaperInsights(List.of(), List.of(), List.of());
    }
}
