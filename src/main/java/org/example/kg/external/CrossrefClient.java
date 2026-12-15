package org.example.kg.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Crossref works search: official, no key, good DOI coverage. Abstracts are
 * often absent for chemistry publishers, so this source mainly contributes
 * bibliographic records and citation counts, not procedures.
 */
@Component
public class CrossrefClient implements LiteratureSearch {

    private static final Logger log = LoggerFactory.getLogger(CrossrefClient.class);
    private static final Path CACHE_DIR = Path.of("data/kg/crossref");

    private final RestClient http = RestClient.builder().baseUrl("https://api.crossref.org").build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final String mailto;

    public CrossrefClient(@Value("${kg.crossref-mailto:}") String mailto) {
        this.mailto = mailto == null ? "" : mailto.trim();
    }

    @Override
    public int order() {
        return 1;
    }

    @Override
    public List<LiteratureWork> search(String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        Path cacheFile = CACHE_DIR.resolve(sha1(query + "|" + limit) + ".json");
        if (Files.exists(cacheFile)) {
            try {
                return readCache(cacheFile);
            } catch (IOException e) {
                log.warn("crossref cache read failed: {}", e.getMessage());
            }
        }
        try {
            JsonNode root = http.get()
                    .uri(builder -> {
                        builder.path("/works")
                                .queryParam("query", query)
                                .queryParam("rows", Math.min(limit, 20))
                                .queryParam("select", "DOI,title,author,issued,container-title,"
                                        + "is-referenced-by-count,abstract");
                        if (!mailto.isBlank()) {
                            builder.queryParam("mailto", mailto);
                        }
                        return builder.build();
                    })
                    .retrieve()
                    .body(JsonNode.class);
            List<LiteratureWork> works = new ArrayList<>();
            if (root != null) {
                root.path("message").path("items").forEach(node -> works.add(toWork(node)));
            }
            writeCache(cacheFile, works);
            return works;
        } catch (Exception e) {
            log.warn("crossref search failed for '{}': {}", query, e.getMessage());
            return List.of();
        }
    }

    private LiteratureWork toWork(JsonNode node) {
        List<String> authors = new ArrayList<>();
        node.path("author").forEach(a -> {
            String given = a.path("given").asText("");
            String family = a.path("family").asText("");
            String name = (given + " " + family).trim();
            if (!name.isBlank()) {
                authors.add(name);
            }
        });
        JsonNode dateParts = node.path("issued").path("date-parts").path(0);
        Integer year = dateParts.path(0).isNumber() ? dateParts.path(0).asInt() : null;
        return new LiteratureWork(
                "crossref",
                node.path("DOI").asText(""),
                node.path("DOI").asText(""),
                node.path("title").path(0).asText(""),
                year,
                node.path("is-referenced-by-count").isNumber()
                        ? node.path("is-referenced-by-count").asInt() : null,
                node.path("container-title").path(0).asText(""),
                authors,
                stripTags(node.path("abstract").asText("")));
    }

    static String stripTags(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return text.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
    }

    private List<LiteratureWork> readCache(Path file) throws IOException {
        JsonNode root = mapper.readTree(file.toFile());
        List<LiteratureWork> works = new ArrayList<>();
        if (root.isArray()) {
            root.forEach(node -> works.add(new LiteratureWork(
                    node.path("source").asText("crossref"),
                    node.path("externalId").asText(""),
                    node.path("doi").asText(""),
                    node.path("title").asText(""),
                    node.path("year").isNumber() ? node.path("year").asInt() : null,
                    node.path("citedBy").isNumber() ? node.path("citedBy").asInt() : null,
                    node.path("venue").asText(""),
                    mapper.convertValue(node.path("authors"),
                            new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {
                            }),
                    node.path("abstractText").asText(""))));
        }
        return works;
    }

    private void writeCache(Path file, List<LiteratureWork> works) {
        try {
            Files.createDirectories(file.getParent());
            mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), works);
        } catch (IOException e) {
            log.warn("crossref cache write failed: {}", e.getMessage());
        }
    }

    private static String sha1(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
