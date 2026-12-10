package org.example.kg.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "kg")
public record KgProperties(
        String literaturePath,
        String biblioStorePath,
        String chemStorePath,
        String cachePath,
        String goldPath,
        Integer maxPages,
        Double minConfidence
) {

    public String literaturePath() {
        return literaturePath == null ? "literature" : literaturePath;
    }

    /** Bibliographic graph: papers, authors, venues, citations. */
    public String biblioStorePath() {
        return biblioStorePath == null ? "data/kg/biblio.json" : biblioStorePath;
    }

    /** Chemistry graph: experiments, molecules, reactions, contributions, evidence. */
    public String chemStorePath() {
        return chemStorePath == null ? "data/kg/chem.json" : chemStorePath;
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
