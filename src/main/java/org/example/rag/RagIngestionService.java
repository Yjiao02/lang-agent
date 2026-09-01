package org.example.rag;

import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.DocumentSplitter;
import dev.langchain4j.data.document.loader.FileSystemDocumentLoader;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.example.config.RagProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads documents under {@code rag.documents-path}, splits them into
 * {@link TextSegment}s, embeds and stores them in the configured
 * {@link EmbeddingStore}. Runs once after startup so the embedded in-memory
 * store is populated; {@code POST /rag/ingest} re-runs it on demand.
 */
@Service
public class RagIngestionService {

    private static final Logger log = LoggerFactory.getLogger(RagIngestionService.class);

    private final EmbeddingModel embeddingModel;
    private final EmbeddingStore<TextSegment> embeddingStore;
    private final RagProperties ragProperties;
    private final DocumentSplitter splitter = DocumentSplitters.recursive(300, 50);

    public RagIngestionService(EmbeddingModel embeddingModel,
                               EmbeddingStore<TextSegment> embeddingStore,
                               RagProperties ragProperties) {
        this.embeddingModel = embeddingModel;
        this.embeddingStore = embeddingStore;
        this.ragProperties = ragProperties;
    }

    /**
     * Embed + store all documents under the configured path. Returns the number
     * of stored segments (0 when the path is missing or yields no text).
     */
    public int ingest() {
        Path dir = Path.of(ragProperties.documentsPath());
        if (!Files.isDirectory(dir)) {
            log.warn("RAG documents path '{}' is not a directory; skipping ingestion",
                    dir.toAbsolutePath());
            return 0;
        }
        List<Document> documents = FileSystemDocumentLoader.loadDocumentsRecursively(dir);
        List<TextSegment> segments = new ArrayList<>();
        for (Document document : documents) {
            segments.addAll(splitter.split(document));
        }
        if (segments.isEmpty()) {
            log.warn("RAG: no text segments extracted from {}", dir.toAbsolutePath());
            return 0;
        }
        List<Embedding> embeddings = embeddingModel.embedAll(segments).content();
        embeddingStore.addAll(embeddings, segments);
        log.info("RAG ingested {} document(s) -> {} segment(s) into '{}'",
                documents.size(), segments.size(), ragProperties.store());
        return segments.size();
    }

    /**
     * Auto-populate on startup so the embedded store has data. Guarded: a broken
     * embedding endpoint / Milvus must not prevent the app from booting.
     */
    @EventListener(ContextRefreshedEvent.class)
    public void ingestOnStartup() {
        try {
            ingest();
        } catch (Exception e) {
            log.warn("RAG startup ingestion failed: {}", e.getMessage());
        }
    }
}
