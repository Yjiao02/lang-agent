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
import java.util.Optional;

/**
 * Minimal OpenAlex client: works search + abstract reconstruction, cached on
 * disk so repeated solve calls never re-hit the API.
 *
 * <p>OpenAlex returns abstracts as an inverted index; {@link #abstractOf}
 * rebuilds the sentence. No API key is required, but responses are cached so
 * a burst of questions stays well inside the polite pool.</p>
 */
@Component
public class OpenAlexClient implements LiteratureSearch, FieldSearch {

    private static final Logger log = LoggerFactory.getLogger(OpenAlexClient.class);
    private static final Path CACHE_DIR = Path.of("data/kg/openalex");

    private final RestClient http = RestClient.builder().baseUrl("https://api.openalex.org").build();
    private final ObjectMapper mapper = new ObjectMapper();
    private final String apiKey;

    public OpenAlexClient(@Value("${kg.openalex-key:}") String apiKey) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
    }

    @Override
    public int order() {
        return 0;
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
                log.warn("openalex cache read failed: {}", e.getMessage());
            }
        }
        try {
            JsonNode root = http.get()
                    .uri(builder -> {
                        builder.path("/works")
                                .queryParam("search", query)
                                .queryParam("per-page", Math.min(limit, 25));
                        if (!apiKey.isBlank()) {
                            builder.queryParam("api_key", apiKey);
                        }
                        return builder.build();
                    })
                    .retrieve()
                    .body(JsonNode.class);
            List<LiteratureWork> works = new ArrayList<>();
            if (root != null) {
                root.path("results").forEach(node -> works.add(toWork(node)));
            }
            writeCache(cacheFile, works);
            return works;
        } catch (Exception e) {
            log.warn("openalex search failed for '{}': {}", query, e.getMessage());
            return List.of();
        }
    }

    /**
     * One page of a field corpus. Uses OpenAlex cursor pagination so a topic
     * can be walked to a reproducible boundary (max papers enforced by caller).
     */
    @Override
    public FieldPage page(String topic, Integer yearFrom, String cursor, int perPage) {
        String filter = "type:article"
                + (yearFrom == null ? "" : ",from_publication_date:" + yearFrom + "-01-01");
        try {
            JsonNode root = http.get()
                    .uri(builder -> {
                        builder.path("/works")
                                .queryParam("search", topic)
                                .queryParam("filter", filter)
                                .queryParam("per-page", Math.min(perPage, 200))
                                .queryParam("cursor",
                                        cursor == null || cursor.isBlank() ? "*" : cursor);
                        if (!apiKey.isBlank()) {
                            builder.queryParam("api_key", apiKey);
                        }
                        return builder.build();
                    })
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null) {
                return new FieldPage(List.of(), null, 0);
            }
            List<FieldPaper> papers = new ArrayList<>();
            root.path("results").forEach(node -> papers.add(toFieldPaper(node)));
            JsonNode next = root.path("meta").path("next_cursor");
            String nextCursor = next.isMissingNode() || next.isNull() ? null : next.asText();
            int total = root.path("meta").path("count").asInt(papers.size());
            return new FieldPage(papers, nextCursor, total);
        } catch (Exception e) {
            log.warn("openalex field page failed for '{}': {}", topic, e.getMessage());
            return new FieldPage(List.of(), null, 0);
        }
    }

    private FieldPaper toFieldPaper(JsonNode node) {
        List<String> authors = new ArrayList<>();
        node.path("authorships").forEach(a ->
                authors.add(a.path("author").path("display_name").asText("")));
        List<String> references = new ArrayList<>();
        node.path("referenced_works").forEach(ref ->
                references.add(ref.asText("").replace("https://openalex.org/", "")));
        String doi = node.path("doi").asText("");
        if (doi.startsWith("https://doi.org/")) {
            doi = doi.substring("https://doi.org/".length());
        }
        return new FieldPaper(
                node.path("id").asText("").replace("https://openalex.org/", ""),
                doi,
                node.path("title").asText(""),
                node.path("publication_year").isNumber() ? node.path("publication_year").asInt() : null,
                node.path("cited_by_count").isNumber() ? node.path("cited_by_count").asInt() : null,
                node.path("primary_location").path("source").path("display_name").asText(""),
                authors,
                abstractOf(node.path("abstract_inverted_index")),
                node.path("open_access").path("oa_url").asText(""),
                node.path("best_oa_location").path("pdf_url").asText(""),
                references);
    }

    /** Fetch one work by DOI, used to turn a seed paper into field candidates. */
    public Optional<FieldPaper> workByDoi(String doi) {
        String normalized = doi == null ? ""
                : doi.replace("https://doi.org/", "").trim();
        if (normalized.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode root = http.get()
                    .uri(builder -> {
                        builder.path("/works")
                                .queryParam("filter", "doi:" + normalized)
                                .queryParam("per-page", 1);
                        if (!apiKey.isBlank()) {
                            builder.queryParam("api_key", apiKey);
                        }
                        return builder.build();
                    })
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null) {
                return Optional.empty();
            }
            JsonNode results = root.path("results");
            if (!results.isArray() || results.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(toFieldPaper(results.get(0)));
        } catch (Exception e) {
            log.warn("openalex doi lookup failed for '{}': {}", normalized, e.getMessage());
            return Optional.empty();
        }
    }

    private LiteratureWork toWork(JsonNode node) {
        List<String> authors = new ArrayList<>();
        node.path("authorships").forEach(a ->
                authors.add(a.path("author").path("display_name").asText("")));
        String venue = node.path("primary_location").path("source").path("display_name").asText("");
        String doi = node.path("doi").asText("");
        if (doi.startsWith("https://doi.org/")) {
            doi = doi.substring("https://doi.org/".length());
        }
        return new LiteratureWork(
                "openalex",
                node.path("id").asText(""),
                doi,
                node.path("title").asText(""),
                node.path("publication_year").isNumber() ? node.path("publication_year").asInt() : null,
                node.path("cited_by_count").isNumber() ? node.path("cited_by_count").asInt() : null,
                venue,
                authors,
                abstractOf(node.path("abstract_inverted_index")));
    }

    /** Rebuild an abstract from OpenAlex's inverted index. */
    static String abstractOf(JsonNode index) {
        if (index == null || !index.isObject()) {
            return "";
        }
        java.util.Map<Integer, String> words = new java.util.TreeMap<>();
        index.fields().forEachRemaining(entry -> entry.getValue()
                .forEach(position -> words.put(position.asInt(), entry.getKey())));
        return String.join(" ", words.values());
    }

    private List<LiteratureWork> readCache(Path file) throws IOException {
        JsonNode root = mapper.readTree(file.toFile());
        List<LiteratureWork> works = new ArrayList<>();
        if (root.isArray()) {
            root.forEach(node -> works.add(new LiteratureWork(
                    node.path("source").asText("openalex"),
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
            log.warn("openalex cache write failed: {}", e.getMessage());
        }
    }

    private static String sha1(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            return HexFormat.of().formatHex(
                    digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
