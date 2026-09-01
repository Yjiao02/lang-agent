package org.example.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RAG settings: doc source location + vector store backend.
 * Defaults to an embedded in-memory store so RAG runs with zero infrastructure.
 */
@ConfigurationProperties(prefix = "rag")
public record RagProperties(
        String store,
        String documentsPath,
        String milvusHost,
        Integer milvusPort,
        String collectionName,
        Integer dimension
) {

    public String store() {
        return store == null ? "in-memory" : store;
    }

    public String documentsPath() {
        return documentsPath == null ? "docs" : documentsPath;
    }

    public String milvusHost() {
        return milvusHost == null ? "localhost" : milvusHost;
    }

    public Integer milvusPort() {
        return milvusPort == null ? 19530 : milvusPort;
    }

    public String collectionName() {
        return collectionName == null ? "rag_collection" : collectionName;
    }

    public boolean milvus() {
        return "milvus".equalsIgnoreCase(store());
    }
}
