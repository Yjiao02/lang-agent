package org.example.kg.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.query.KgQueryService;
import org.example.kg.store.KgStore;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Read-only tools over the literature graph. Every tool returns compact text
 * (not raw JSON) so the answering model sees the key facts and IDs without
 * blowing up the prompt on a 17-experiment paper.
 */
@Component("kgTools")
public class KgTools {

    private static final int MAX_EXPERIMENTS = 20;

    private final KgQueryService queries;
    private final KgStore store;

    public KgTools(KgQueryService queries, KgStore store) {
        this.queries = queries;
        this.store = store;
    }

    @Tool("Show knowledge-graph size: papers, experiments, contributions, molecules, reaction types, evidence.")
    public String kgStats() {
        Map<String, Object> stats = queries.stats();
        return stats.entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining(", "));
    }

    @Tool("Search papers by title keyword. Returns paperId, title, year and primary goal.")
    public String searchPapers(@P("title keyword, e.g. DiploPhos or Suzuki") String keyword) {
        String needle = keyword == null ? "" : keyword.toLowerCase(Locale.ROOT);
        List<KgNode> hits = store.nodesByLabel("Paper").stream()
                .filter(n -> String.valueOf(n.props().getOrDefault("title", ""))
                        .toLowerCase(Locale.ROOT).contains(needle))
                .toList();
        if (hits.isEmpty()) {
            return "no paper matches '" + keyword + "'";
        }
        return hits.stream()
                .map(n -> n.key() + " | " + n.props().getOrDefault("title", "")
                        + " | " + n.props().getOrDefault("year", "?")
                        + " | " + n.props().getOrDefault("primaryGoal", "?"))
                .collect(Collectors.joining("\n"));
    }

    @Tool("Get one paper: metadata, contributions, and a compact experiment list (id, yield, roles).")
    public String paperDetail(@P("paperId such as doi:10.1021/acscatal.6c05422") String paperId) {
        Map<String, Object> detail;
        try {
            detail = queries.paperDetail(paperId);
        } catch (IllegalArgumentException e) {
            return "paper not found: " + paperId;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> paper = (Map<String, Object>) detail.get("paper");
        StringBuilder sb = new StringBuilder();
        sb.append("paperId=").append(paperId)
                .append(" | title=").append(paper.getOrDefault("title", ""))
                .append(" | year=").append(paper.getOrDefault("year", "?"))
                .append(" | venue=").append(paper.getOrDefault("venue", "?"))
                .append(" | primaryGoal=").append(paper.getOrDefault("primaryGoal", "?"))
                .append("\ncontributions:\n");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> contributions = (List<Map<String, Object>>) detail.get("contributions");
        for (Map<String, Object> contribution : contributions) {
            sb.append("- ").append(contribution.get("id"))
                    .append(" [").append(contribution.get("type")).append("] ")
                    .append(contribution.get("statement")).append("\n");
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> experiments = (List<Map<String, Object>>) detail.get("experiments");
        sb.append("experiments (").append(experiments.size()).append("):\n");
        for (Map<String, Object> experiment : experiments.stream().limit(MAX_EXPERIMENTS).toList()) {
            sb.append("- ").append(experiment.get("id"))
                    .append(" | yield=").append(experiment.get("yieldPct"))
                    .append(" | ee=").append(experiment.get("eePct"))
                    .append(" | ").append(experiment.get("roles")).append("\n");
        }
        if (experiments.size() > MAX_EXPERIMENTS) {
            sb.append("... ").append(experiments.size() - MAX_EXPERIMENTS).append(" more\n");
        }
        return sb.toString();
    }

    @Tool("Find experiments involving a compound. For paper-local labels (1a, 3k, L24) pass paperId; "
            + "for named compounds (DiploPhos, K3PO4) paperId may be omitted.")
    public String findCompound(@P("compound name or paper label") String name,
                               @P("paperId, optional for named compounds") String paperId) {
        Map<String, Object> result = queries.compoundExperiments(name, paperId);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> experiments = (List<Map<String, Object>>) result.get("experiments");
        if (experiments.isEmpty()) {
            return String.valueOf(result.getOrDefault("note",
                    "no experiment contains '" + name + "'"));
        }
        return experiments.stream()
                .map(row -> {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> p = (Map<String, Object>) row.getOrDefault("paper", Map.of());
                    return row.get("id") + " | role=" + row.get("role")
                            + " | yield=" + row.get("yieldPct")
                            + " | ee=" + row.get("eePct")
                            + " | paper=" + p.getOrDefault("title", "");
                })
                .collect(Collectors.joining("\n"));
    }

    @Tool("Summarise a reaction type: experiment count, yield min/avg/max.")
    public String reactionTypeSummary(@P("reaction type name") String name) {
        Map<String, Object> summary = queries.reactionTypeSummary(name);
        if (((Number) summary.get("experiments")).intValue() == 0) {
            return "no experiments reported for reaction type '" + name + "'";
        }
        return "reactionType=" + summary.get("reactionType")
                + " | experiments=" + summary.get("experiments")
                + " | yieldCount=" + summary.get("yieldCount")
                + " | min=" + summary.get("yieldMin")
                + " | avg=" + summary.get("yieldAvg")
                + " | max=" + summary.get("yieldMax");
    }

    @Tool("Get the evidence quote and page behind one experiment id.")
    public String experimentEvidence(@P("experiment id like doi:...#E3") String experimentId) {
        Optional<KgNode> experiment = store.node("Experiment|" + experimentId);
        if (experiment.isEmpty()) {
            return "experiment not found: " + experimentId;
        }
        List<String> evidence = new ArrayList<>();
        for (KgEdge edge : store.edgesFrom(experiment.get().id())) {
            if (!edge.type().equals("EVIDENCE")) {
                continue;
            }
            store.node(edge.toId()).ifPresent(n -> evidence.add(
                    "page " + n.props().get("page") + " | " + n.props().get("quote")
                            + " | validated=" + n.props().get("validated")));
        }
        return evidence.isEmpty() ? "no evidence stored for " + experimentId
                : String.join("\n", evidence);
    }
}
