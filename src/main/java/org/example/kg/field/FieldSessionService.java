package org.example.kg.field;

import com.fasterxml.jackson.databind.JsonNode;
import org.example.kg.config.KgProperties;
import org.example.kg.external.FieldPaper;
import org.example.kg.external.OpenAlexClient;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.llm.FieldAssistant;
import org.example.kg.llm.FieldInferenceAgent;
import org.example.kg.llm.JsonExtractor;
import org.example.kg.model.PageText;
import org.example.kg.parse.PdfPageLoader;
import org.example.kg.store.KgStore;
import org.example.kg.store.KgStores;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * The interactive flow: seed (paper or topic) -> inferred field candidates ->
 * user confirms a query -> corpus built -> assistant answers about that corpus.
 *
 * <p>Confirmation is not cosmetic: the same paper can yield a broad field and a
 * narrow one, and the two queries return corpora that differ by an order of
 * magnitude. That is why candidates carry the query string, not just a label.</p>
 */
@Service
public class FieldSessionService {

    private static final int MAX_CONTEXT_PAPERS = 15;

    private final FieldInferenceAgent inference;
    private final FieldAssistant assistant;
    private final FieldService fieldService;
    private final OpenAlexClient openAlex;
    private final PdfPageLoader pdfLoader;
    private final JsonExtractor json;
    private final KgProperties props;
    private final KgStore biblio;
    private final KgStore chem;
    private final Map<String, FieldSession> sessions = new ConcurrentHashMap<>();

    public FieldSessionService(FieldInferenceAgent inference,
                               FieldAssistant assistant,
                               FieldService fieldService,
                               OpenAlexClient openAlex,
                               PdfPageLoader pdfLoader,
                               JsonExtractor json,
                               KgProperties props,
                               KgStores stores) {
        this.inference = inference;
        this.assistant = assistant;
        this.fieldService = fieldService;
        this.openAlex = openAlex;
        this.pdfLoader = pdfLoader;
        this.json = json;
        this.props = props;
        this.biblio = stores.biblio();
        this.chem = stores.chem();
    }

    public FieldSession fromTopic(String topic, int maxPapers, Integer yearFrom) {
        FieldSession session = new FieldSession(shortId(), "TOPIC", maxPapers, yearFrom);
        session.seedTitle(topic);
        session.candidates(infer("用户给出的领域：" + topic));
        sessions.put(session.id(), session);
        return session;
    }

    public FieldSession fromPaper(String doi, String fileName, int maxPapers, Integer yearFrom) {
        FieldSession session = new FieldSession(shortId(), "PAPER", maxPapers, yearFrom);
        try {
            if (doi != null && !doi.isBlank()) {
                Optional<FieldPaper> work = openAlex.workByDoi(doi);
                if (work.isEmpty()) {
                    session.error("DOI not found in OpenAlex: " + doi);
                    session.status(FieldSession.Status.FAILED);
                    sessions.put(session.id(), session);
                    return session;
                }
                FieldPaper paper = work.get();
                session.seedTitle(paper.title());
                session.seedDoi(paper.doi());
                session.candidates(infer("标题：" + paper.title()
                        + "\n摘要：" + paper.abstractText()));
            } else {
                String text = firstPages(fileName);
                session.seedTitle(firstLine(text));
                session.candidates(infer("论文开头：\n" + text));
            }
        } catch (Exception e) {
            session.error(e.getClass().getSimpleName() + ": " + e.getMessage());
            session.status(FieldSession.Status.FAILED);
        }
        sessions.put(session.id(), session);
        return session;
    }

    public FieldSession confirm(String id, String query) {
        FieldSession session = require(id);
        session.confirmedQuery(query);
        session.status(FieldSession.Status.BUILDING);
        try {
            Map<String, Object> summary = fieldService.build(
                    query, session.maxPapers(), session.yearFrom());
            session.summary(summary);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> papers =
                    (List<Map<String, Object>>) fieldService.papers(500).get("papers");
            session.papers(papers == null ? List.of() : papers);
            session.status(FieldSession.Status.READY);
        } catch (Exception e) {
            session.error(e.getClass().getSimpleName() + ": " + e.getMessage());
            session.status(FieldSession.Status.FAILED);
        }
        return session;
    }

    public String ask(String id, String question) {
        FieldSession session = require(id);
        if (session.status() != FieldSession.Status.READY) {
            return "领域尚未构建完成（当前状态：" + session.status() + "）。";
        }
        return assistant.chat(context(session) + "\n\n[QUESTION]\n" + question);
    }

    /**
     * Field subgraph: the collected papers, their venues, shared authors
     * (>= 2 papers in the set) and citation edges inside the set. Papers that
     * also exist in the chemistry graph are marked hasFullText so the viewer
     * can show which nodes have experiment-level depth.
     */
    public Map<String, Object> graph(String id) {
        FieldSession session = require(id);
        List<String> paperIds = session.papers().stream()
                .map(p -> String.valueOf(p.get("paperId")))
                .filter(pid -> biblio.node("Paper|" + pid).isPresent())
                .limit(300)
                .toList();
        java.util.Set<String> idSet = new java.util.LinkedHashSet<>(paperIds);

        Map<String, Integer> authorPapers = new java.util.LinkedHashMap<>();
        for (String pid : paperIds) {
            for (KgEdge edge : biblio.edgesFrom("Paper|" + pid)) {
                if (edge.type().equals("AUTHORED_BY")) {
                    authorPapers.merge(edge.toId(), 1, Integer::sum);
                }
            }
        }

        Map<String, Map<String, Object>> nodes = new java.util.LinkedHashMap<>();
        java.util.Set<String> edges = new java.util.LinkedHashSet<>();
        List<Map<String, Object>> edgeRows = new ArrayList<>();

        for (String pid : paperIds) {
            String paperNodeId = "Paper|" + pid;
            KgNode paper = biblio.node(paperNodeId).orElse(null);
            if (paper == null) {
                continue;
            }
            Map<String, Object> props = new java.util.LinkedHashMap<>(paper.props());
            props.put("hasFullText", chem.node(paperNodeId).isPresent());
            nodes.putIfAbsent(paperNodeId, nodeRow(paperNodeId, "Paper", paper.key(), props));

            for (KgEdge edge : biblio.edgesFrom(paperNodeId)) {
                switch (edge.type()) {
                    case "PUBLISHED_IN" -> {
                        biblio.node(edge.toId()).ifPresent(venue ->
                                nodes.putIfAbsent(venue.id(), nodeRow(venue.id(), "Venue",
                                        venue.key(), venue.props())));
                        addEdge(edges, edgeRows, paperNodeId, edge.type(), edge.toId());
                    }
                    case "AUTHORED_BY" -> {
                        if (authorPapers.getOrDefault(edge.toId(), 0) < 2) {
                            continue;
                        }
                        biblio.node(edge.toId()).ifPresent(author ->
                                nodes.putIfAbsent(author.id(), nodeRow(author.id(), "Author",
                                        author.key(), author.props())));
                        addEdge(edges, edgeRows, paperNodeId, edge.type(), edge.toId());
                    }
                    case "CITES" -> {
                        String target = edge.toId().replace("Paper|", "");
                        if (idSet.contains(target)) {
                            addEdge(edges, edgeRows, paperNodeId, edge.type(), edge.toId());
                        }
                    }
                    default -> {
                    }
                }
            }
        }

        Map<String, Object> view = new java.util.LinkedHashMap<>();
        view.put("sessionId", id);
        view.put("topic", session.confirmedQuery());
        view.put("seed", session.seedTitle());
        view.put("nodes", new ArrayList<>(nodes.values()));
        view.put("edges", edgeRows);
        return view;
    }

    private static Map<String, Object> nodeRow(String id, String label, String key,
                                               Map<String, Object> props) {
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("id", id);
        row.put("label", label);
        row.put("key", key);
        row.put("props", props);
        return row;
    }

    private static void addEdge(java.util.Set<String> seen, List<Map<String, Object>> rows,
                                String from, String type, String to) {
        String key = from + "->" + type + "->" + to;
        if (!seen.add(key)) {
            return;
        }
        Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("from", from);
        row.put("type", type);
        row.put("to", to);
        rows.add(row);
    }

    public Optional<FieldSession> find(String id) {
        return Optional.ofNullable(sessions.get(id));
    }

    private FieldSession require(String id) {
        FieldSession session = sessions.get(id);
        if (session == null) {
            throw new IllegalArgumentException("unknown session " + id);
        }
        return session;
    }

    private List<FieldCandidate> infer(String input) {
        try {
            JsonNode node = json.parse(inference.chat(input));
            List<FieldCandidate> candidates = new ArrayList<>();
            node.path("candidates").forEach(item -> candidates.add(new FieldCandidate(
                    item.path("label").asText(""),
                    item.path("query").asText(""),
                    item.path("rationale").asText(""),
                    item.path("confidence").asDouble(0.5))));
            if (candidates.isEmpty()) {
                return List.of(new FieldCandidate("原始输入", input, "inference returned nothing", 0.3));
            }
            return candidates;
        } catch (Exception e) {
            return List.of(new FieldCandidate("原始输入", input,
                    "inference failed: " + e.getMessage(), 0.3));
        }
    }

    private String context(FieldSession session) {
        Map<String, Object> summary = session.summary();
        StringBuilder sb = new StringBuilder();
        sb.append("[FIELD] ").append(session.seedTitle()).append("\n");
        sb.append("[QUERY] ").append(session.confirmedQuery()).append("\n");
        sb.append("[PAPERS] ").append(summary.getOrDefault("papers", "?"))
                .append(" collected, ")
                .append(summary.getOrDefault("totalMatching", "?"))
                .append(" matching in OpenAlex\n");
        session.papers().stream()
                .filter(p -> p.get("year") != null)
                .map(p -> String.valueOf(p.get("year")))
                .min(Comparator.naturalOrder())
                .ifPresent(min -> sb.append("[YEARS] from ").append(min).append("\n"));

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> venues = (List<Map<String, Object>>)
                summary.getOrDefault("topVenues", List.of());
        if (!venues.isEmpty()) {
            sb.append("[VENUES] ").append(venues.stream()
                    .map(v -> v.get("venue") + " (" + v.get("papers") + ")")
                    .collect(Collectors.joining(", "))).append("\n");
        }

        sb.append("[REPRESENTATIVE]\n");
        List<Map<String, Object>> top = session.papers().stream()
                .sorted(Comparator.comparingInt(p ->
                        -((Number) p.getOrDefault("citedBy", 0)).intValue()))
                .limit(MAX_CONTEXT_PAPERS)
                .toList();
        for (Map<String, Object> paper : top) {
            sb.append("- ").append(paper.getOrDefault("title", ""))
                    .append(" | ").append(paper.getOrDefault("year", "?"))
                    .append(" | ").append(paper.getOrDefault("venue", "?"))
                    .append(" | ").append(paper.getOrDefault("doi", paper.get("paperId")))
                    .append(" | cited ").append(paper.getOrDefault("citedBy", "?"))
                    .append("\n");
        }
        return sb.toString();
    }

    private String firstPages(String fileName) throws Exception {
        Path dir = Path.of(props.literaturePath()).toAbsolutePath().normalize();
        Path file = dir.resolve(fileName).normalize();
        if (!file.startsWith(dir) || !Files.exists(file)) {
            throw new IllegalArgumentException("file not found under literature: " + fileName);
        }
        List<PageText> pages = pdfLoader.load(file.toFile());
        StringBuilder sb = new StringBuilder();
        for (PageText page : pages.subList(0, Math.min(3, pages.size()))) {
            sb.append(page.text()).append("\n");
        }
        String text = sb.toString();
        return text.length() > 6000 ? text.substring(0, 6000) : text;
    }

    private static String firstLine(String text) {
        for (String line : text.split("\\R")) {
            if (!line.isBlank()) {
                return line.length() > 120 ? line.substring(0, 119) + "…" : line.strip();
            }
        }
        return "";
    }

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
