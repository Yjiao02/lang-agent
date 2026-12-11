package org.example.kg.pipeline;

import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.model.PaperMeta;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Literature-metadata graph: who wrote what, where, when. Everything here is
 * rule-derived from the PDF's front page, so it can be rebuilt without any
 * LLM call and is never affected by chemistry extraction failures.
 */
public class BiblioAssembler {

    public KgBatch assemble(String paperId, PaperMeta meta) {
        List<KgNode> nodes = new ArrayList<>();
        List<KgEdge> edges = new ArrayList<>();

        String paperNode = "Paper|" + paperId;
        nodes.add(KgNode.of("Paper", paperId, map(
                "title", meta.title(),
                "year", meta.year(),
                "venue", meta.venue(),
                "doi", meta.doi(),
                "inCorpus", true)));

        if (notBlank(meta.venue())) {
            String venueKey = NameNormalizer.key("venue", meta.venue());
            nodes.add(KgNode.of("Venue", venueKey, map("name", meta.venue().strip())));
            edges.add(KgEdge.of(paperNode, "PUBLISHED_IN", "Venue|" + venueKey));
        }

        for (String author : meta.authors()) {
            if (!notBlank(author)) {
                continue;
            }
            String authorKey = NameNormalizer.key("author", author);
            nodes.add(KgNode.of("Author", authorKey, map("name", author.strip())));
            edges.add(KgEdge.of(paperNode, "AUTHORED_BY", "Author|" + authorKey));
        }

        return new KgBatch(nodes, edges);
    }

    private static Map<String, Object> map(Object... keyValues) {
        Map<String, Object> props = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            if (keyValues[i + 1] != null) {
                props.put((String) keyValues[i], keyValues[i + 1]);
            }
        }
        return props;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
