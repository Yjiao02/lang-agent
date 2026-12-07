package org.example.kg.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "kg")
public record KgProperties(
        String literaturePath,
        String storePath,
        String cachePath,
        String goldPath,
        Integer maxPages,
        Double minConfidence
) {

    public String literaturePath() {
        return literaturePath == null ? "literature" : literaturePath;
    }

    public String storePath() {
        return storePath == null ? "data/kg/graph.json" : storePath;
    }

    public String cachePath() {
        return cachePath == null ? "data/kg/cache" : cachePath;
    }

    public String goldPath() {
        return goldPath == null ? "data/gold/experiments.jsonl" : goldPath;
    }

    public Integer maxPages() {
        return maxPages == null ? 10 : maxPages;
    }

    public Double minConfidence() {
        return minConfidence == null ? 0.5 : minConfidence;
    }
}
