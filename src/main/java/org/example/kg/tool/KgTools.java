package org.example.kg.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.query.BiblioQueryService;
import org.example.kg.query.KgQueryService;
import org.example.kg.store.KgStore;
import org.example.kg.store.KgStores;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Read-only tools over the two graphs. Bibliographic questions (authors,
 * venues, years) go to the biblio graph; chemistry questions go to the chem
 * graph. Tools return compact text, not raw JSON, to keep prompts small.
 */
@Component("kgTools")
public class KgTools {

    private static final int MAX_EXPERIMENTS = 20;

    private final KgQueryService queries;
    private final BiblioQueryService biblioQueries;
    private final KgStore biblio;
    private final KgStore chem;

    public KgTools(KgQueryService queries, BiblioQueryService biblioQueries, KgStores stores) {
        this.queries = queries;
        this.biblioQueries = biblioQueries;
        this.biblio = stores.biblio();
        this.chem = stores.chem();
    }

    @Tool("Show graph size. Keys are prefixed biblio.* (papers, authors, venues) "
            + "and chem.* (experiments, molecules, reaction types, contributions, evidence).")
    public String kgStats() {
        return queries.stats().entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining(", "));
    }

    @Tool("Search papers by title keyword in the bibliographic graph. "
            + "Returns paperId, title, year, venue.")
    public String searchPapers(@P("title keyword, e.g. DiploPhos or Suzuki") String keyword) {
        String needle = keyword == null ? "" : keyword.toLowerCase(java.util.Locale.ROOT);
        List<KgNode> hits = biblio.nodesByLabel("Paper").stream()
                .filter(n -> String.valueOf(n.props().getOrDefault("title", ""))
                        .toLowerCase(java.util.Locale.ROOT).contains(needle))
                .toList();
        if (hits.isEmpty()) {
            return "no paper matches '" + keyword + "'";
        }
        return hits.stream()
                .map(n -> n.key() + " | " + n.props().getOrDefault("title", "")
                        + " | " + n.props().getOrDefault("year", "?")
                        + " | " + n.props().getOrDefault("venue", "?"))
                .collect(Collectors.joining("\n"));
    }

    @Tool("Bibliographic record for one paper: title, year, venue, authors. "
            + "Use this for questions about who wrote or where it was published.")
    public String biblioPaper(@P("paperId such as doi:10.1021/acscatal.6c05422") String paperId) {
        Map<String, Object> paper;
        try {
            paper = biblioQueries.paper(paperId);
        } catch (IllegalArgumentException e) {
            return "paper not found in bibliographic graph: " + paperId;
        }
        return "paperId=" + paperId
                + " | title=" + paper.getOrDefault("title", "")
                + " | year=" + paper.getOrDefault("year", "?")
                + " | venue=" + paper.getOrDefault("venue", "?")
                + "\nauthors: " + paper.get("authors");
    }

    @Tool("List all papers written by an author, from the bibliographic graph.")
    public String papersByAuthor(@P("author name as printed, e.g. Abigail G. Doyle") String author) {
        Map<String, Object> result = biblioQueries.authorPapers(author);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> papers = (List<Map<String, Object>>) result.get("papers");
        if (papers.isEmpty()) {
            return "no papers found for author '" + author + "'";
        }
        return papers.stream()
                .map(p -> p.get("paperId") + " | " + p.getOrDefault("title", "")
                        + " | " + p.getOrDefault("year", "?")
                        + " | " + p.getOrDefault("venue", "?"))
                .collect(Collectors.joining("\n"));
    }

    @Tool("List all papers published in a venue, from the bibliographic graph.")
    public String papersByVenue(@P("venue name, e.g. JACS or ACS Catal.") String venue) {
        Map<String, Object> result = biblioQueries.venuePapers(venue);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> papers = (List<Map<String, Object>>) result.get("papers");
        if (papers.isEmpty()) {
            return "no papers found for venue '" + venue + "'";
        }
        return papers.stream()
                .map(p -> p.get("paperId") + " | " + p.getOrDefault("title", "")
                        + " | " + p.getOrDefault("year", "?"))
                .collect(Collectors.joining("\n"));
    }

    @Tool("Chemistry record for one paper: contributions and a compact experiment list "
            + "(id, yield, roles).")
    public String paperDetail(@P("paperId such as doi:10.1021/acscatal.6c05422") String paperId) {
        Map<String, Object> detail;
        try {
            detail = queries.paperDetail(paperId);
        } catch (IllegalArgumentException e) {
            return "paper not found in chemistry graph: " + paperId;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> paper = (Map<String, Object>) detail.get("paper");
        StringBuilder sb = new StringBuilder();
        sb.append("paperId=").append(paperId)
                .append(" | title=").append(paper.getOrDefault("title", ""))
                .append(" | year=").append(paper.getOrDefault("year", "?"))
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
        Optional<KgNode> experiment = chem.node("Experiment|" + experimentId);
        if (experiment.isEmpty()) {
            return "experiment not found: " + experimentId;
        }
        List<String> evidence = new ArrayList<>();
        for (KgEdge edge : chem.edgesFrom(experiment.get().id())) {
            if (!edge.type().equals("EVIDENCE")) {
                continue;
            }
            chem.node(edge.toId()).ifPresent(n -> evidence.add(
                    "page " + n.props().get("page") + " | " + n.props().get("quote")
                            + " | validated=" + n.props().get("validated")));
        }
        return evidence.isEmpty() ? "no evidence stored for " + experimentId
                : String.join("\n", evidence);
    }
}
