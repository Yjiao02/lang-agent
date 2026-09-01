package org.example.config;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.inmemory.InMemoryEmbeddingStore;
import dev.langchain4j.store.embedding.milvus.MilvusEmbeddingStore;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provides the RAG {@link EmbeddingStore}. The langchain4j spring starter
 * auto-configures an {@link org.springframework.context.annotation.ConditionalOnMissingBean
 * InMemoryEmbeddingStore} by default and derives a {@code ContentRetriever} from this bean
 * plus the auto-configured {@link dev.langchain4j.model.embedding.EmbeddingModel}.
 *
 * <p>{@code rag.store=in-memory} (default) — embedded, no server required.
 * {@code rag.store=milvus} — a running Milvus instance on {@code rag.milvus-host:port};
 * {@code rag.dimension} must then equal the embedding model's output dimension.</p>
 */
@Configuration
@EnableConfigurationProperties(RagProperties.class)
public class RagConfiguration {

    @Bean
    EmbeddingStore<TextSegment> embeddingStore(RagProperties rag) {
        if (rag.milvus()) {
            return MilvusEmbeddingStore.builder()
                    .host(rag.milvusHost())
                    .port(rag.milvusPort())
                    .collectionName(rag.collectionName())
                    .dimension(rag.dimension())
                    .build();
        }
        return new InMemoryEmbeddingStore<>();
    }
}
