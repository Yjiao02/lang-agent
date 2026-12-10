package org.example.kg.query;

import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.store.KgStore;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds a vis-network subgraph from one store. The caller chooses the store,
 * which keeps the bibliographic and chemistry graphs from bleeding together.
 */
public class GraphViewService {

    private static final int MAX_NODES = 200;

    private final KgStore store;

    public GraphViewService(KgStore store) {
        this.store = store;
    }

    public Map<String, Object> wholeGraph() {
        List<Map<String, Object>> nodes = new ArrayList<>();
        for (KgNode node : store.nodesByLabel("Paper")) {
            nodes.add(nodeRow(node));
        }
        for (String label : List.of("Author", "Venue", "Experiment", "Molecule",
                "ReactionType", "Method", "Concept", "Contribution", "Evidence")) {
            for (KgNode node : store.nodesByLabel(label)) {
                nodes.add(nodeRow(node));
            }
        }

        List<Map<String, Object>> edges = new ArrayList<>();
        for (KgEdge edge : store.edges()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("from", edge.fromId());
            row.put("to", edge.toId());
            row.put("type", edge.type());
            row.put("props", edge.props());
            edges.add(row);
        }

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("nodes", nodes);
        view.put("edges", edges);
        return view;
    }

    private Map<String, Object> nodeRow(KgNode node) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", node.id());
        row.put("label", node.label());
        row.put("key", node.key());
        row.put("props", node.props());
        return row;
    }

    public Map<String, Object> paperGraph(String paperId, int depth) {
        String start = "Paper|" + paperId;
        if (store.node(start).isEmpty()) {
            return Map.of("paperId", paperId, "error", "unknown paper in this graph");
        }

        Set<String> visited = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        Deque<Integer> levels = new ArrayDeque<>();
        queue.add(start);
        levels.add(0);

        while (!queue.isEmpty() && visited.size() < MAX_NODES) {
            String current = queue.poll();
            int level = levels.poll();
            if (!visited.add(current) || level >= depth) {
                continue;
            }
            List<KgEdge> neighbours = new ArrayList<>(store.edgesFrom(current));
            neighbours.addAll(store.edgesTo(current));
            for (KgEdge edge : neighbours) {
                String next = edge.fromId().equals(current) ? edge.toId() : edge.fromId();
                queue.add(next);
                levels.add(level + 1);
            }
        }

        List<Map<String, Object>> nodes = new ArrayList<>();
        for (String id : visited) {
            store.node(id).ifPresent(node -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", node.id());
                row.put("label", node.label());
                row.put("key", node.key());
                row.put("props", node.props());
                nodes.add(row);
            });
        }

        List<Map<String, Object>> edges = new ArrayList<>();
        for (KgEdge edge : store.edges()) {
            if (visited.contains(edge.fromId()) && visited.contains(edge.toId())) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("from", edge.fromId());
                row.put("to", edge.toId());
                row.put("type", edge.type());
                row.put("props", edge.props());
                edges.add(row);
            }
        }

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("paperId", paperId);
        view.put("depth", depth);
        view.put("nodes", nodes);
        view.put("edges", edges);
        return view;
    }
}
