package org.example.aiservice;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;
import reactor.core.publisher.Flux;

/**
 * Retrieval-augmented assistant. The auto-configured {@code ContentRetriever}
 * bean (built from the RAG {@link dev.langchain4j.store.embedding.EmbeddingStore}
 * + the configured {@link dev.langchain4j.model.embedding.EmbeddingModel}) is wired
 * in explicitly so retrieval augmentation is applied to these methods only.
 */
@AiService(
        wiringMode = AiServiceWiringMode.EXPLICIT,
        chatModel = "openAiChatModel",
        streamingChatModel = "openAiStreamingChatModel",
        contentRetriever = "contentRetriever")
public interface RagAssistant {

    @SystemMessage(fromResource = "prompts/rag.md")
    String chat(String userMessage);

    @SystemMessage(fromResource = "prompts/rag.md")
    Flux<String> chatStream(String userMessage);
}
