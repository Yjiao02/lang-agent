package org.example.kg.query;

import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.pipeline.NameNormalizer;
import org.example.kg.store.KgStore;
import org.example.kg.store.KgStores;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Combined read model over two graphs. Chemistry facts come from the chem
 * graph; title/year/venue/authors are overlaid from the bibliographic graph so
 * callers do not have to know about the split.
 */
@Service
public class KgQueryService {

    private final KgStore biblio;
    private final KgStore chem;

    public KgQueryService(KgStores stores) {
        this.biblio = stores.biblio();
        this.chem = stores.chem();
    }

    public Map<String, Object> paperDetail(String paperId) {
        KgNode chemPaper = chem.node("Paper|" + paperId).orElse(null);
        KgNode biblioPaper = biblio.node("Paper|" + paperId).orElse(null);
        if (chemPaper == null && biblioPaper == null) {
            throw new IllegalArgumentException("unknown paper " + paperId);
        }

        Map<String, Object> props = new LinkedHashMap<>();
        if (chemPaper != null) {
            props.putAll(chemPaper.props());
        }
        if (biblioPaper != null) {
            props.putAll(biblioPaper.props());
        }

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("paper", props);
        view.put("paperId", paperId);
        view.put("contributions", contributions(paperId));
        view.put("experiments", experiments(paperId));
        view.put("authors", authors(paperId));
        return view;
    }

    public List<Map<String, Object>> authors(String paperId) {
        return biblio.edgesFrom("Paper|" + paperId).stream()
                .filter(e -> e.type().equals("AUTHORED_BY"))
                .map(e -> biblio.node(e.toId()).map(KgNode::props).orElse(Map.<String, Object>of()))
                .toList();
    }

    public List<Map<String, Object>> experiments(String paperId) {
        List<Map<String, Object>> experiments = new ArrayList<>();
        for (KgEdge edge : chem.edgesFrom("Paper|" + paperId)) {
            if (edge.type().equals("REPORTS")) {
                chem.node(edge.toId()).ifPresent(node -> experiments.add(experimentView(node)));
            }
        }
        return experiments;
    }

    public List<Map<String, Object>> contributions(String paperId) {
        List<Map<String, Object>> contributions = new ArrayList<>();
        for (KgEdge edge : chem.edgesFrom("Paper|" + paperId)) {
            if (edge.type().equals("PROPOSES")) {
                chem.node(edge.toId()).ifPresent(node -> {
                    Map<String, Object> contribution = new LinkedHashMap<>(node.props());
                    contribution.put("id", node.key());
                    contribution.put("targets", chem.edgesFrom(node.id()).stream()
                            .filter(e -> e.type().equals("ABOUT"))
                            .map(KgEdge::toId)
                            .toList());
                    contribution.put("supportedBy", chem.edgesFrom(node.id()).stream()
                            .filter(e -> e.type().equals("SUPPORTED_BY"))
                            .map(KgEdge::toId)
                            .toList());
                    contributions.add(contribution);
                });
            }
        }
        return contributions;
    }

    public Map<String, Object> substrateReactions(String name) {
        String moleculeId = "Molecule|" + NameNormalizer.key("molecule", name);
        List<Map<String, Object>> reactions = new ArrayList<>();
        for (KgEdge edge : chem.edgesTo(moleculeId)) {
            if (!edge.type().equals("HAS_ROLE") || !"SUBSTRATE".equals(edge.props().get("role"))) {
                continue;
            }
            chem.node(edge.fromId()).ifPresent(experiment -> {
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
        for (KgEdge edge : chem.edgesTo(moleculeId)) {
            if (!edge.type().equals("HAS_ROLE")) {
                continue;
            }
            chem.node(edge.fromId()).ifPresent(experiment -> {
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
        java.util.Set<String> typeIds = new java.util.LinkedHashSet<>();
        typeIds.add(typeId);
        for (KgEdge edge : chem.edgesTo(typeId)) {
            if (edge.type().equals("SPECIALIZES")) {
                typeIds.add(edge.fromId());
            }
        }

        List<Double> yields = new ArrayList<>();
        List<Map<String, Object>> experiments = new ArrayList<>();
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        for (String id : typeIds) {
            for (KgEdge edge : chem.edgesTo(id)) {
                if (!edge.type().equals("HAS_TYPE")) {
                    continue;
                }
                chem.node(edge.fromId()).ifPresent(node -> {
                    if (!seen.add(node.id())) {
                        return;
                    }
                    experiments.add(experimentView(node));
                    Object value = node.props().get("yieldPct");
                    if (value instanceof Number number) {
                        yields.add(number.doubleValue());
                    }
                });
            }
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("reactionType", name);
        view.put("experiments", experiments.size());
        view.put("specializations", typeIds.size() - 1);
        view.put("yieldCount", yields.size());
        view.put("yieldMin", yields.stream().min(Comparator.naturalOrder()).orElse(null));
        view.put("yieldMax", yields.stream().max(Comparator.naturalOrder()).orElse(null));
        view.put("yieldAvg", yields.stream().mapToDouble(Double::doubleValue).average().orElse(Double.NaN));
        view.put("rows", experiments);
        return view;
    }

    /**
     * Flat, prefixed counts so a single tool call can answer "how big is the
     * graph" without the caller knowing about the two-store split.
     */
    public Map<String, Object> stats() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("biblio.papers", biblio.nodesByLabel("Paper").size());
        view.put("biblio.authors", biblio.nodesByLabel("Author").size());
        view.put("biblio.venues", biblio.nodesByLabel("Venue").size());
        view.put("biblio.edges", biblio.edges().size());

        view.put("chem.papers", chem.nodesByLabel("Paper").size());
        for (String label : List.of("Experiment", "Molecule", "ReactionType",
                "Method", "Concept", "Contribution", "Evidence")) {
            view.put("chem." + decapitalize(label), chem.nodesByLabel(label).size());
        }
        view.put("chem.edges", chem.edges().size());
        view.put("chem.evidenceValidated", chem.nodesByLabel("Evidence").stream()
                .filter(n -> Boolean.TRUE.equals(n.props().get("validated")))
                .count());
        return view;
    }

    private static String decapitalize(String value) {
        if (value.equals("Evidence")) {
            return "evidence";
        }
        return Character.toLowerCase(value.charAt(0)) + value.substring(1) + "s";
    }

    private Map<String, Object> experimentView(KgNode experiment) {
        Map<String, Object> row = new LinkedHashMap<>(experiment.props());
        row.put("id", experiment.key());
        Map<String, String> roles = new LinkedHashMap<>();
        for (KgEdge edge : chem.edgesFrom(experiment.id())) {
            if (edge.type().equals("HAS_ROLE")) {
                String role = String.valueOf(edge.props().get("role"));
                chem.node(edge.toId())
                        .ifPresent(n -> roles.put(role, String.valueOf(n.props().get("name"))));
            }
        }
        row.put("roles", roles);
        return row;
    }

    private Optional<KgNode> paperOf(KgNode experiment) {
        return chem.edgesTo(experiment.id()).stream()
                .filter(e -> e.type().equals("REPORTS"))
                .findFirst()
                .flatMap(e -> chem.node(e.fromId()));
    }
}
