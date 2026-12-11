package org.example.kg.controller;

import org.example.kg.auth.AuthRegistry;
import org.example.kg.config.KgProperties;
import org.example.kg.discover.DiscoveryService;
import org.example.kg.eval.KgEvalService;
import org.example.kg.field.FieldService;
import org.example.kg.field.FieldSessionService;
import org.example.kg.field.OaDownloadService;
import org.example.kg.llm.KgAssistant;
import org.example.kg.pipeline.KgIngestionService;
import org.example.kg.pipeline.KgJobRegistry;
import org.example.kg.query.BiblioQueryService;
import org.example.kg.query.GraphViewService;
import org.example.kg.query.KgQueryService;
import org.example.kg.solve.SolveService;
import org.example.kg.store.KgStores;
import org.example.kg.web.WebFetchLog;
import org.example.kg.web.WebIngestionService;
import org.example.kg.web.WebTextStore;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

/**
 * Two graph families plus a combined facade:
 *
 * <ul>
 *   <li>{@code /kg/biblio/*} — papers, authors, venues, years.</li>
 *   <li>{@code /kg/chem/*} — experiments, compounds, reaction types, contributions.</li>
 *   <li>{@code /kg/*} — convenience endpoints that join on paperId.</li>
 * </ul>
 */
@RestController
@RequestMapping("/kg")
public class KgController {

    private final KgIngestionService ingestion;
    private final KgJobRegistry jobs;
    private final KgQueryService queries;
    private final BiblioQueryService biblioQueries;
    private final GraphViewService biblioGraphView;
    private final GraphViewService chemGraphView;
    private final KgEvalService eval;
    private final KgAssistant kgAssistant;
    private final DiscoveryService discovery;
    private final SolveService solveService;
    private final FieldService fieldService;
    private final FieldSessionService fieldSessions;
    private final OaDownloadService oaDownload;
    private final AuthRegistry authRegistry;
    private final WebIngestionService webIngestion;
    private final WebTextStore webTextStore;
    private final WebFetchLog webFetchLog;
    private final KgProperties props;

    public KgController(KgIngestionService ingestion,
                        KgJobRegistry jobs,
                        KgQueryService queries,
                        BiblioQueryService biblioQueries,
                        KgStores stores,
                        KgEvalService eval,
                        KgAssistant kgAssistant,
                        DiscoveryService discovery,
                        SolveService solveService,
                        FieldService fieldService,
                        FieldSessionService fieldSessions,
                        OaDownloadService oaDownload,
                        AuthRegistry authRegistry,
                        WebIngestionService webIngestion,
                        WebTextStore webTextStore,
                        WebFetchLog webFetchLog,
                        KgProperties props) {
        this.ingestion = ingestion;
        this.jobs = jobs;
        this.queries = queries;
        this.biblioQueries = biblioQueries;
        this.biblioGraphView = new GraphViewService(stores.biblio());
        this.chemGraphView = new GraphViewService(stores.chem());
        this.eval = eval;
        this.kgAssistant = kgAssistant;
        this.discovery = discovery;
        this.solveService = solveService;
        this.fieldService = fieldService;
        this.fieldSessions = fieldSessions;
        this.oaDownload = oaDownload;
        this.authRegistry = authRegistry;
        this.webIngestion = webIngestion;
        this.webTextStore = webTextStore;
        this.webFetchLog = webFetchLog;
        this.props = props;
    }

    // ---------- ingestion ----------

    @PostMapping("/ingest")
    public Map<String, String> ingest(@RequestParam(required = false) String dir,
                                      @RequestParam(required = false) String filter) {
        String target = dir == null || dir.isBlank() ? props.literaturePath() : dir;
        return Map.of("jobId", ingestion.ingestDirectory(target, filter));
    }

    @GetMapping("/jobs")
    public Map<String, Object> job(@RequestParam String jobId) {
        return jobs.view(jobId);
    }

    // ---------- combined facade ----------

    @GetMapping("/paper")
    public Map<String, Object> paper(@RequestParam String paperId) {
        return queries.paperDetail(paperId);
    }

    @GetMapping("/substrate")
    public Map<String, Object> substrate(@RequestParam String name) {
        return queries.substrateReactions(name);
    }

    @GetMapping("/compound")
    public Map<String, Object> compound(@RequestParam String name,
                                        @RequestParam(required = false) String paperId) {
        return queries.compoundExperiments(name, paperId);
    }

    @GetMapping("/reaction-type")
    public Map<String, Object> reactionType(@RequestParam String name) {
        return queries.reactionTypeSummary(name);
    }

    @GetMapping("/graph")
    public Map<String, Object> graph(@RequestParam String paperId,
                                     @RequestParam(defaultValue = "1") int depth) {
        return chemGraphView.paperGraph(paperId, depth);
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return queries.stats();
    }

    @GetMapping("/ask")
    public Map<String, String> ask(@RequestParam String question) {
        return Map.of("answer", kgAssistant.chat(question));
    }

    @PostMapping("/eval")
    public Map<String, Object> evaluate(@RequestParam(required = false) String goldPath) throws IOException {
        String target = goldPath == null || goldPath.isBlank() ? props.goldPath() : goldPath;
        return eval.evaluate(Path.of(target));
    }

    // ---------- bibliographic graph ----------

    @GetMapping("/biblio/paper")
    public Map<String, Object> biblioPaper(@RequestParam String paperId) {
        return biblioQueries.paper(paperId);
    }

    @GetMapping("/biblio/papers")
    public java.util.List<Map<String, Object>> biblioPapers() {
        return biblioQueries.papers();
    }

    @GetMapping("/biblio/network")
    public Map<String, Object> biblioNetwork() {
        return biblioGraphView.wholeGraph();
    }

    @GetMapping("/biblio/author")
    public Map<String, Object> biblioAuthor(@RequestParam String name) {
        return biblioQueries.authorPapers(name);
    }

    @GetMapping("/biblio/venue")
    public Map<String, Object> biblioVenue(@RequestParam String name) {
        return biblioQueries.venuePapers(name);
    }

    @GetMapping("/biblio/stats")
    public Map<String, Object> biblioStats() {
        return biblioQueries.stats();
    }

    @GetMapping("/biblio/graph")
    public Map<String, Object> biblioGraph(@RequestParam String paperId,
                                           @RequestParam(defaultValue = "1") int depth) {
        return biblioGraphView.paperGraph(paperId, depth);
    }

    // ---------- chemistry graph ----------

    @GetMapping("/chem/paper")
    public Map<String, Object> chemPaper(@RequestParam String paperId) {
        Map<String, Object> view = new java.util.LinkedHashMap<>();
        view.put("experiments", queries.experiments(paperId));
        view.put("contributions", queries.contributions(paperId));
        return view;
    }

    @GetMapping("/chem/compound")
    public Map<String, Object> chemCompound(@RequestParam String name,
                                            @RequestParam(required = false) String paperId) {
        return queries.compoundExperiments(name, paperId);
    }

    @GetMapping("/chem/reaction-type")
    public Map<String, Object> chemReactionType(@RequestParam String name) {
        return queries.reactionTypeSummary(name);
    }

    @GetMapping("/chem/stats")
    public Map<String, Object> chemStats() {
        return queries.stats().entrySet().stream()
                .filter(e -> e.getKey().startsWith("chem."))
                .collect(java.util.stream.Collectors.toMap(
                        Map.Entry::getKey, Map.Entry::getValue,
                        (a, b) -> b, java.util.LinkedHashMap::new));
    }

    @GetMapping("/chem/graph")
    public Map<String, Object> chemGraph(@RequestParam String paperId,
                                         @RequestParam(defaultValue = "1") int depth) {
        return chemGraphView.paperGraph(paperId, depth);
    }

    /** Whole chemistry graph across all papers: shared entities appear once. */
    @GetMapping("/chem/network")
    public Map<String, Object> chemNetwork() {
        return chemGraphView.wholeGraph();
    }

    // ---------- idea layer ----------

    @GetMapping("/idea/network")
    public Map<String, Object> ideaNetwork() {
        return queries.ideaNetwork();
    }

    @GetMapping("/problems")
    public java.util.List<Map<String, Object>> problems() {
        return queries.problems();
    }

    @GetMapping("/audit")
    public Map<String, Object> audit() {
        return queries.audit();
    }

    @GetMapping("/discover")
    public Map<String, Object> discover() {
        return discovery.discover();
    }

    @GetMapping("/solve")
    public Map<String, Object> solve(@RequestParam String question) {
        return solveService.solve(question);
    }
    @PostMapping("/field/build")
    public Map<String, Object> buildField(
            @RequestParam String topic,
            @RequestParam(defaultValue = "200") int max,
            @RequestParam(required = false) Integer yearFrom) {
        return fieldService.build(topic, Math.min(Math.max(max, 1), 500), yearFrom);
    }

    @GetMapping("/field/papers")
    public Map<String, Object> fieldPapers(@RequestParam(defaultValue = "100") int limit) {
        return fieldService.papers(Math.min(Math.max(limit, 1), 500));
    }
    // ---------- interactive field sessions ----------

    @PostMapping("/session/topic")
    public Map<String, Object> sessionFromTopic(
            @RequestParam String topic,
            @RequestParam(defaultValue = "100") int max,
            @RequestParam(required = false) Integer yearFrom) {
        return fieldSessions.fromTopic(topic, Math.min(Math.max(max, 1), 500), yearFrom).view();
    }

    @PostMapping("/session/paper")
    public Map<String, Object> sessionFromPaper(
            @RequestParam(required = false) String doi,
            @RequestParam(required = false, name = "path") String fileName,
            @RequestParam(defaultValue = "100") int max,
            @RequestParam(required = false) Integer yearFrom) {
        return fieldSessions.fromPaper(doi, fileName,
                Math.min(Math.max(max, 1), 500), yearFrom).view();
    }

    @GetMapping("/session/{id}")
    public Map<String, Object> session(@PathVariable String id) {
        return fieldSessions.find(id)
                .map(session -> session.view())
                .orElse(Map.of("error", "unknown session " + id));
    }

    @PostMapping("/session/{id}/confirm")
    public Map<String, Object> confirmSession(@PathVariable String id,
                                              @RequestParam String query) {
        return fieldSessions.confirm(id, query).view();
    }

    @PostMapping("/session/{id}/ask")
    public Map<String, String> askSession(@PathVariable String id,
                                          @RequestParam String question) {
        return Map.of("answer", fieldSessions.ask(id, question));
    }
    @GetMapping("/session/{id}/graph")
    public Map<String, Object> sessionGraph(@PathVariable String id) {
        return fieldSessions.graph(id);
    }
    @PostMapping("/session/{id}/download")
    public Map<String, Object> downloadSession(@PathVariable String id,
                                               @RequestParam(defaultValue = "10") int limit) {
        return oaDownload.download(id, Math.min(Math.max(limit, 1), 30));
    }

    @GetMapping("/session/{id}/download-list")
    public Map<String, Object> downloadList(@PathVariable String id) {
        return oaDownload.list(id);
    }
    @GetMapping("/auth/sources")
    public java.util.List<AuthRegistry.Status> authSources() {
        return authRegistry.statuses();
    }
    /**
     * Accepts article text extracted by the user's browser. text/plain avoids a
     * CORS preflight, so a page can post with mode:'no-cors'.
     */
    @GetMapping("/settings/webtext")
    public Map<String, Object> webTextSettings() {
        return webTextStore.settings();
    }

    @PostMapping("/settings/webtext")
    public Map<String, Object> updateWebTextSettings(
            @RequestParam(defaultValue = "true") boolean enabled,
            @RequestParam(required = false) String path) {
        return webTextStore.update(enabled, path);
    }

    @GetMapping("/web/texts")
    public Map<String, Object> webTexts() {
        return webTextStore.list();
    }
    @PostMapping(value = "/web/report", consumes = "text/plain")
    public Map<String, Object> webReport(@RequestBody String body) throws IOException {
        com.fasterxml.jackson.databind.JsonNode node =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);
        webFetchLog.record(
                node.path("paperId").asText(""),
                node.path("title").asText(""),
                node.path("url").asText(""),
                node.path("status").asText("ERROR"),
                node.path("reason").asText(""));
        return Map.of("recorded", true);
    }

    @GetMapping("/web/failures")
    public Map<String, Object> webFailures() {
        return webFetchLog.report();
    }

    @PostMapping(value = "/web/ingest", consumes = "text/plain")
    public Map<String, Object> webIngest(@RequestBody String body) throws IOException {
        com.fasterxml.jackson.databind.JsonNode node =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);
        return webIngestion.ingest(
                node.path("doi").asText(null),
                node.path("title").asText(""),
                node.path("url").asText(""),
                node.path("text").asText(""));
    }

    @PostMapping("/session/{id}/ingest")
    public Map<String, String> ingestSession(@PathVariable String id) {
        String jobId = ingestion.ingestDirectory("literature/field-" + id, null);
        return Map.of("jobId", jobId, "dir", "literature/field-" + id);
    }
}
