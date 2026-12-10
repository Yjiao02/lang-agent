package org.example.kg.query;

import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.pipeline.NameNormalizer;
import org.example.kg.store.KgStore;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class KgQueryService {

    private final KgStore store;

    public KgQueryService(KgStore store) {
        this.store = store;
    }

    public Map<String, Object> paperDetail(String paperId) {
        KgNode paper = store.node("Paper|" + paperId)
                .orElseThrow(() -> new IllegalArgumentException("unknown paper " + paperId));

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("paper", paper.props());

        List<Map<String, Object>> experiments = new ArrayList<>();
        for (KgEdge edge : store.edgesFrom(paper.id())) {
            if (edge.type().equals("REPORTS")) {
                store.node(edge.toId()).ifPresent(node -> experiments.add(experimentView(node)));
            }
        }
        view.put("experiments", experiments);

        List<Map<String, Object>> contributions = new ArrayList<>();
        for (KgEdge edge : store.edgesFrom(paper.id())) {
            if (edge.type().equals("PROPOSES")) {
                store.node(edge.toId()).ifPresent(node -> {
                    Map<String, Object> contribution = new LinkedHashMap<>(node.props());
                    contribution.put("id", node.key());
                    contribution.put("targets", store.edgesFrom(node.id()).stream()
                            .filter(e -> e.type().equals("ABOUT"))
                            .map(KgEdge::toId)
                            .toList());
                    contribution.put("supportedBy", store.edgesFrom(node.id()).stream()
                            .filter(e -> e.type().equals("SUPPORTED_BY"))
                            .map(KgEdge::toId)
                            .toList());
                    contributions.add(contribution);
                });
            }
        }
        view.put("contributions", contributions);

        view.put("authors", store.edgesFrom(paper.id()).stream()
                .filter(e -> e.type().equals("AUTHORED_BY"))
                .map(e -> store.node(e.toId()).map(KgNode::props).orElse(Map.<String, Object>of()))
                .toList());
        return view;
    }

    public Map<String, Object> substrateReactions(String name) {
        String moleculeId = "Molecule|" + NameNormalizer.key("molecule", name);
        List<Map<String, Object>> reactions = new ArrayList<>();
        for (KgEdge edge : store.edgesTo(moleculeId)) {
            if (!edge.type().equals("HAS_ROLE") || !"SUBSTRATE".equals(edge.props().get("role"))) {
                continue;
            }
            store.node(edge.fromId()).ifPresent(experiment -> {
                Map<String, Object> row = experimentView(experiment);
                row.put("paper", paperOf(experiment).map(KgNode::props)
                        .orElse(Map.<String, Object>of()));
                reactions.add(row);
            });
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("substrate", name);
        view.put("reactions", reactions);
        return view;
    }

    public Map<String, Object> compoundExperiments(String name, String paperId) {
        String moleculeId = paperId != null && !paperId.isBlank()
                ? "Molecule|" + NameNormalizer.moleculeKey(paperId, name)
                : "Molecule|" + NameNormalizer.key("molecule", name);
        List<Map<String, Object>> rows = new ArrayList<>();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (KgEdge edge : store.edgesTo(moleculeId)) {
            if (!edge.type().equals("HAS_ROLE")) {
                continue;
            }
            store.node(edge.fromId()).ifPresent(experiment -> {
                if (!seen.add(experiment.id())) {
                    return;
                }
                Map<String, Object> row = experimentView(experiment);
                row.put("role", edge.props().get("role"));
                row.put("paper", paperOf(experiment).map(KgNode::props)
                        .orElse(Map.<String, Object>of()));
                rows.add(row);
            });
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("compound", name);
        view.put("paperId", paperId);
        if (rows.isEmpty() && paperId == null && NameNormalizer.isLocalLabel(name)) {
            view.put("note", "paper-local label; pass paperId to scope it");
        }
        view.put("experiments", rows);
        return view;
    }

    public Map<String, Object> reactionTypeSummary(String name) {
        String typeId = "ReactionType|" + NameNormalizer.key("rt", name);
        List<Double> yields = new ArrayList<>();
        List<Map<String, Object>> experiments = new ArrayList<>();
        for (KgEdge edge : store.edgesTo(typeId)) {
            if (!edge.type().equals("HAS_TYPE")) {
                continue;
            }
            store.node(edge.fromId()).ifPresent(node -> {
                experiments.add(experimentView(node));
                Object value = node.props().get("yieldPct");
                if (value instanceof Number number) {
                    yields.add(number.doubleValue());
                }
            });
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("reactionType", name);
        view.put("experiments", experiments.size());
        view.put("yieldCount", yields.size());
        view.put("yieldMin", yields.stream().min(Comparator.naturalOrder()).orElse(null));
        view.put("yieldMax", yields.stream().max(Comparator.naturalOrder()).orElse(null));
        view.put("yieldAvg", yields.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN));
        view.put("rows", experiments);
        return view;
    }

    public Map<String, Object> stats() {
        Map<String, Object> view = new LinkedHashMap<>();
        for (String label : List.of("Paper", "Author", "Venue", "Experiment", "Molecule",
                "ReactionType", "Method", "Concept", "Contribution", "Evidence")) {
            view.put(label, store.nodesByLabel(label).size());
        }
        view.put("edges", store.edges().size());
        view.put("evidenceValidated", store.nodesByLabel("Evidence").stream()
                .filter(n -> Boolean.TRUE.equals(n.props().get("validated")))
                .count());
        return view;
    }

    private Map<String, Object> experimentView(KgNode experiment) {
        Map<String, Object> row = new LinkedHashMap<>(experiment.props());
        row.put("id", experiment.key());
        Map<String, String> roles = new LinkedHashMap<>();
        for (KgEdge edge : store.edgesFrom(experiment.id())) {
            if (edge.type().equals("HAS_ROLE")) {
                String role = String.valueOf(edge.props().get("role"));
                store.node(edge.toId())
                        .ifPresent(n -> roles.put(role, String.valueOf(n.props().get("name"))));
            }
        }
        row.put("roles", roles);
        return row;
    }

    private Optional<KgNode> paperOf(KgNode experiment) {
        return store.edgesTo(experiment.id()).stream()
                .filter(e -> e.type().equals("REPORTS"))
                .findFirst()
                .flatMap(e -> store.node(e.fromId()));
    }
}
