package org.example.kg.controller;

import org.example.kg.config.KgProperties;
import org.example.kg.eval.KgEvalService;
import org.example.kg.llm.KgAssistant;
import org.example.kg.pipeline.KgIngestionService;
import org.example.kg.pipeline.KgJobRegistry;
import org.example.kg.query.GraphViewService;
import org.example.kg.query.KgQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

@RestController
@RequestMapping("/kg")
public class KgController {

    private final KgIngestionService ingestion;
    private final KgJobRegistry jobs;
    private final KgQueryService queries;
    private final GraphViewService graphView;
    private final KgEvalService eval;
    private final KgAssistant kgAssistant;
    private final KgProperties props;

    public KgController(KgIngestionService ingestion,
                        KgJobRegistry jobs,
                        KgQueryService queries,
                        GraphViewService graphView,
                        KgEvalService eval,
                        KgAssistant kgAssistant,
                        KgProperties props) {
        this.ingestion = ingestion;
        this.jobs = jobs;
        this.queries = queries;
        this.graphView = graphView;
        this.eval = eval;
        this.kgAssistant = kgAssistant;
        this.props = props;
    }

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
        return graphView.paperGraph(paperId, depth);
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
}
