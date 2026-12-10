package org.example.kg.external;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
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
 * Google Scholar, via the open-source {@code scholarly} project wrapped in
 * {@code chem-service/scholar_service.py}.
 *
 * <p>Disabled by default: Google Scholar has no official API, and many networks
 * cannot reach it at all. When enabled, this client makes at most one request
 * per solve call, caches successful responses, and silently returns an empty
 * list on failure so the workflow falls back to OpenAlex/Crossref.</p>
 */
@Component
@ConditionalOnProperty(name = "kg.scholar-enabled", havingValue = "true")
public class ScholarClient implements LiteratureSearch {

    private static final Logger log = LoggerFactory.getLogger(ScholarClient.class);
    private static final Path CACHE_DIR = Path.of("data/kg/scholar");

    private static final long BACKOFF_MILLIS = 60_000;

    private final RestClient http;
    private final ObjectMapper mapper = new ObjectMapper();
    private volatile long skipUntil = 0;

    public ScholarClient(@Value("${kg.scholar-url:http://localhost:8099}") String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(3000);
        factory.setReadTimeout(8000);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @Override
    public int order() {
        return 2;
    }

    @Override
    public List<LiteratureWork> search(String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        if (System.currentTimeMillis() < skipUntil) {
            return List.of();
        }
        Path cacheFile = CACHE_DIR.resolve(sha1(query + "|" + limit) + ".json");
        if (Files.exists(cacheFile)) {
            try {
                return readCache(cacheFile);
            } catch (IOException e) {
                log.warn("scholar cache read failed: {}", e.getMessage());
            }
        }
        try {
            JsonNode root = http.get()
                    .uri(builder -> builder.path("/scholar/search")
                            .queryParam("q", query)
                            .queryParam("limit", Math.min(limit, 8))
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null) {
                return List.of();
            }
            JsonNode error = root.path("error");
            if (!error.isMissingNode() && !error.isNull()
                    && !error.asText("").isBlank()) {
                log.warn("scholar sidecar error: {}", error.asText());
                return List.of();
            }
            List<LiteratureWork> works = new ArrayList<>();
            root.path("results").forEach(node -> works.add(toWork(node)));
            writeCache(cacheFile, works);
            skipUntil = 0;
            return works;
        } catch (Exception e) {
            skipUntil = System.currentTimeMillis() + BACKOFF_MILLIS;
            log.warn("scholar unavailable, skipping for 60s: {}", e.getMessage());
            return List.of();
        }
    }

    static LiteratureWork toWork(JsonNode node) {
        List<String> authors = new ArrayList<>();
        node.path("authors").forEach(author -> authors.add(author.asText("")));
        return new LiteratureWork(
                "google-scholar",
                node.path("url").asText(""),
                "",
                node.path("title").asText(""),
                node.path("year").isNumber() ? node.path("year").asInt() : null,
                node.path("citedBy").isNumber() ? node.path("citedBy").asInt() : null,
                node.path("venue").asText(""),
                authors,
                node.path("abstract").asText(""));
    }

    private List<LiteratureWork> readCache(Path file) throws IOException {
        JsonNode root = mapper.readTree(file.toFile());
        List<LiteratureWork> works = new ArrayList<>();
        if (root.isArray()) {
            root.forEach(node -> works.add(new LiteratureWork(
                    node.path("source").asText("google-scholar"),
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
            log.warn("scholar cache write failed: {}", e.getMessage());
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
