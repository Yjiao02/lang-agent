package org.example.kg.tool;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.example.kg.external.LiteratureWork;
import org.example.kg.external.ScholarClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Discovery tools for literature and patents. The Google Scholar connector
 * currently uses the optional scholarly sidecar and therefore covers scholarly
 * publications, not bulk patent scraping. Patent UI browsing belongs to an
 * external authenticated-browser tool pack.
 */
@Component("literatureDiscoveryTools")
public class LiteratureDiscoveryTools {

    private static final int MAX_ABSTRACT_CHARS = 360;

    private final ScholarClient scholar;

    @Autowired
    public LiteratureDiscoveryTools(ObjectProvider<ScholarClient> scholarProvider) {
        this(scholarProvider.getIfAvailable());
    }

    LiteratureDiscoveryTools(ScholarClient scholar) {
        this.scholar = scholar;
    }

    @Tool(name = "searchGoogleScholar", value = {
            "Discover scholarly publications through the optional Google Scholar sidecar.",
            "Returns title, authors, year, venue, citation count, link, and abstract snippet.",
            "Keep result counts small. This tool does not search patents or fetch full text;",
            "use a browser or patent-source capability for patent records."
    })
    public String searchGoogleScholar(
            @P("Focused scholarly search query") String query,
            @P("Maximum results, 1-8") int maxResults) {
        if (query == null || query.isBlank()) {
            return "query is required";
        }
        if (scholar == null) {
            return "Google Scholar sidecar is disabled (kg.scholar-enabled=false).";
        }
        int limit = Math.min(Math.max(maxResults, 1), 8);
        List<LiteratureWork> results = scholar.search(query.trim(), limit);
        if (results.isEmpty()) {
            return "Google Scholar returned no results for '" + query.trim()
                    + "' (no matches, sidecar offline, or Scholar blocked the request).";
        }
        StringBuilder out = new StringBuilder();
        out.append("source=Google Scholar\n")
                .append("query=").append(query.trim()).append("\n")
                .append("results:\n");
        int index = 1;
        for (LiteratureWork work : results.stream().limit(limit).toList()) {
            out.append("- [S").append(index++).append("] ")
                    .append(work.title())
                    .append(" | year=").append(work.year() == null ? "?" : work.year())
                    .append(" | venue=").append(work.venue())
                    .append(" | citedBy=").append(work.citedBy() == null ? "?" : work.citedBy())
                    .append("\n")
                    .append("  authors=").append(String.join(", ", work.authors())).append("\n")
                    .append("  link=").append(work.externalId()).append("\n");
            if (work.abstractText() != null && !work.abstractText().isBlank()) {
                out.append("  abstract=").append(snippet(work.abstractText())).append("\n");
            }
        }
        return out.toString().trim();
    }

    private static String snippet(String text) {
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= MAX_ABSTRACT_CHARS
                ? clean
                : clean.substring(0, MAX_ABSTRACT_CHARS) + "…";
    }
}
