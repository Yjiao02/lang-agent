package org.example.kg.query;

import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.pipeline.NameNormalizer;
import org.example.kg.store.KgStore;
import org.example.kg.store.KgStores;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Queries the bibliographic graph only: papers, authors, venues, years.
 * Nothing here touches chemistry content.
 */
@Service
public class BiblioQueryService {

    private final KgStore store;

    public BiblioQueryService(KgStores stores) {
        this.store = stores.biblio();
    }

    public List<Map<String, Object>> papers() {
        return store.nodesByLabel("Paper").stream()
                .map(this::paperRow)
                .sorted(java.util.Comparator.comparing(
                        p -> String.valueOf(p.getOrDefault("year", ""))))
                .toList();
    }

    public Map<String, Object> paper(String paperId) {
        KgNode paper = store.node("Paper|" + paperId)
                .orElseThrow(() -> new IllegalArgumentException("unknown paper " + paperId));
        Map<String, Object> view = new LinkedHashMap<>(paper.props());
        view.put("paperId", paperId);
        view.put("authors", store.edgesFrom(paper.id()).stream()
                .filter(e -> e.type().equals("AUTHORED_BY"))
                .map(e -> store.node(e.toId()).map(KgNode::props).orElse(Map.of()))
                .toList());
        return view;
    }

    public Map<String, Object> authorPapers(String name) {
        String authorId = "Author|" + NameNormalizer.key("author", name);
        List<Map<String, Object>> papers = new ArrayList<>();
        for (KgEdge edge : store.edgesTo(authorId)) {
            if (edge.type().equals("AUTHORED_BY")) {
                store.node(edge.fromId()).ifPresent(n -> papers.add(paperRow(n)));
            }
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("author", name);
        view.put("papers", papers);
        return view;
    }

    public Map<String, Object> venuePapers(String name) {
        String venueId = "Venue|" + NameNormalizer.key("venue", name);
        List<Map<String, Object>> papers = new ArrayList<>();
        for (KgEdge edge : store.edgesTo(venueId)) {
            if (edge.type().equals("PUBLISHED_IN")) {
                store.node(edge.fromId()).ifPresent(n -> papers.add(paperRow(n)));
            }
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("venue", name);
        view.put("papers", papers);
        return view;
    }

    public Map<String, Object> stats() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("papers", store.nodesByLabel("Paper").size());
        view.put("authors", store.nodesByLabel("Author").size());
        view.put("venues", store.nodesByLabel("Venue").size());
        view.put("edges", store.edges().size());

        Map<String, Integer> byYear = new LinkedHashMap<>();
        for (KgNode paper : store.nodesByLabel("Paper")) {
            Object year = paper.props().get("year");
            byYear.merge(String.valueOf(year), 1, Integer::sum);
        }
        view.put("byYear", byYear);
        return view;
    }

    private Map<String, Object> paperRow(KgNode paper) {
        Map<String, Object> row = new LinkedHashMap<>(paper.props());
        row.put("paperId", paper.key());
        return row;
    }
}
