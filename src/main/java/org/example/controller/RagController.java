package org.example.controller;

import org.example.aiservice.RagAssistant;
import org.example.rag.RagIngestionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import static org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE;

/**
 * Retrieval-augmented chat + ingestion endpoints.
 *
 * <ul>
 *   <li>{@code GET /rag?message=...} — ask over your ingested corpus.</li>
 *   <li>{@code GET /rag/stream?message=...} — same, SSE streaming.</li>
 *   <li>{@code POST /rag/ingest} — re-embed and store documents from {@code rag.documents-path}.</li>
 * </ul>
 */
@RestController
public class RagController {

    private final RagAssistant ragAssistant;
    private final RagIngestionService ragIngestionService;

    public RagController(RagAssistant ragAssistant, RagIngestionService ragIngestionService) {
        this.ragAssistant = ragAssistant;
        this.ragIngestionService = ragIngestionService;
    }

    @GetMapping("/rag")
    public String rag(@RequestParam("message") String message) {
        return ragAssistant.chat(message);
    }

    @GetMapping(value = "/rag/stream", produces = TEXT_EVENT_STREAM_VALUE)
    public Flux<String> ragStream(@RequestParam("message") String message) {
        return ragAssistant.chatStream(message);
    }

    @PostMapping("/rag/ingest")
    public String ingest() {
        int segments = ragIngestionService.ingest();
        return "Ingested " + segments + " segment(s).";
    }
}
