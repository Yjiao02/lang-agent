package org.example.kg.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Stores browser-extracted HTML full text on disk.
 *
 * <p>Storage is opt-in and location is chosen by the user before the first
 * ingestion: the settings file starts absent, and {@link #configured()} is false
 * until {@link #update} is called. The UI asks on first launch; the API refuses
 * to ingest web text until a choice has been recorded.</p>
 */
@Service
public class WebTextStore {

    private static final Logger log = LoggerFactory.getLogger(WebTextStore.class);
    private static final Path SETTINGS = Path.of("data/kg/settings.json");
    private static final String DEFAULT_PATH = "data/kg/webtext";

    private final ObjectMapper mapper = new ObjectMapper();
    private volatile Boolean enabled;
    private volatile String path;

    public WebTextStore() {
        load();
    }

    public boolean configured() {
        return enabled != null && path != null;
    }

    public boolean enabled() {
        return Boolean.TRUE.equals(enabled);
    }

    public String path() {
        return path == null ? DEFAULT_PATH : path;
    }

    public synchronized Map<String, Object> settings() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("configured", configured());
        view.put("enabled", enabled());
        view.put("path", path());
        view.put("defaultPath", DEFAULT_PATH);
        view.put("files", countFiles());
        return view;
    }

    public synchronized Map<String, Object> update(boolean enabled, String path) {
        this.enabled = enabled;
        this.path = path == null || path.isBlank() ? DEFAULT_PATH : path.trim();
        persist();
        if (enabled) {
            try {
                Files.createDirectories(Path.of(this.path));
            } catch (Exception e) {
                log.warn("cannot create web text dir {}: {}", this.path, e.getMessage());
            }
        }
        return settings();
    }

    /** Persist raw article text; returns the file path, or null when disabled. */
    public synchronized String save(String paperId, String title, String url, String text) {
        if (!enabled()) {
            return null;
        }
        try {
            Path dir = Path.of(path());
            Files.createDirectories(dir);
            String name = safe(paperId) + ".md";
            String header = "# " + (title == null ? "" : title)
                    + "\n\n- paperId: " + paperId
                    + "\n- url: " + url
                    + "\n- storedAt: " + Instant.now()
                    + "\n\n---\n\n";
            Path file = dir.resolve(name);
            Files.writeString(file, header + text, StandardCharsets.UTF_8);
            return file.toString();
        } catch (Exception e) {
            log.warn("failed to store web text for {}: {}", paperId, e.getMessage());
            return null;
        }
    }

    public Map<String, Object> list() {
        Path dir = Path.of(path());
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("path", dir.toString());
        view.put("exists", Files.isDirectory(dir));
        List<Map<String, Object>> files = List.of();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> stream = Files.list(dir)) {
                files = stream.filter(Files::isRegularFile).map(file -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("file", file.getFileName().toString());
                    try {
                        row.put("bytes", Files.size(file));
                        row.put("modified", Files.getLastModifiedTime(file).toInstant().toString());
                    } catch (Exception ignored) {
                        // keep partial row
                    }
                    return row;
                }).toList();
            } catch (Exception e) {
                log.warn("cannot list {}: {}", dir, e.getMessage());
            }
        }
        view.put("count", files.size());
        view.put("files", files);
        return view;
    }

    private void load() {
        if (!Files.exists(SETTINGS)) {
            return;
        }
        try {
            JsonNode node = mapper.readTree(SETTINGS.toFile());
            if (node.has("enabled")) {
                enabled = node.path("enabled").asBoolean(true);
            }
            if (node.has("path")) {
                path = node.path("path").asText(DEFAULT_PATH);
            }
        } catch (Exception e) {
            log.warn("cannot read {}: {}", SETTINGS, e.getMessage());
        }
    }

    private void persist() {
        try {
            Files.createDirectories(SETTINGS.getParent());
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("enabled", enabled);
            data.put("path", path);
            mapper.writerWithDefaultPrettyPrinter().writeValue(SETTINGS.toFile(), data);
        } catch (Exception e) {
            log.warn("cannot write {}: {}", SETTINGS, e.getMessage());
        }
    }

    private long countFiles() {
        Path dir = Path.of(path());
        if (!Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(Files::isRegularFile).count();
        } catch (Exception e) {
            return 0;
        }
    }

    private static String safe(String paperId) {
        return paperId.replace("doi:", "").replace("web:", "")
                .replaceAll("[^A-Za-z0-9._-]+", "_");
    }
}
