package org.example.kg.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Attempt log for browser-based full-text reads. Successful reads are recorded
 * too, but only failures are surfaced: those are the papers the user may need
 * to supply as PDF or retry later.
 *
 * <p>Append-only JSONL so a failed run never loses earlier history; the latest
 * record per paper wins.</p>
 */
@Service
public class WebFetchLog {

    private static final Logger log = LoggerFactory.getLogger(WebFetchLog.class);
    private static final Path LOG = Path.of("data/kg/webtext/fetch-log.jsonl");

    private final ObjectMapper mapper = new ObjectMapper();
    private final Map<String, Map<String, Object>> latest = new ConcurrentHashMap<>();
    private final Path logFile;

    public WebFetchLog() {
        this(LOG);
    }

    WebFetchLog(Path logFile) {
        this.logFile = logFile;
        load();
    }

    public synchronized void record(String paperId, String title, String url,
                                    String status, String reason) {
        if (paperId == null || paperId.isBlank()) {
            return;
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("paperId", paperId);
        row.put("title", title == null ? "" : title);
        row.put("url", url == null ? "" : url);
        row.put("status", status == null || status.isBlank() ? "ERROR" : status);
        row.put("reason", reason == null ? "" : reason);
        row.put("at", Instant.now().toString());
        latest.put(paperId, row);
        append(row);
    }

    public List<Map<String, Object>> failures() {
        return latest.values().stream()
                .filter(row -> !"FETCHED".equals(row.get("status")))
                .sorted(Comparator.comparing(
                        (Map<String, Object> row) -> String.valueOf(row.get("at"))).reversed())
                .toList();
    }

    public Map<String, Object> report() {
        long fetched = latest.values().stream()
                .filter(row -> "FETCHED".equals(row.get("status")))
                .count();
        List<Map<String, Object>> failures = failures();
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("attempted", latest.size());
        view.put("fetched", fetched);
        view.put("failed", failures.size());
        view.put("items", failures);
        view.put("guidance", List.of(
                "这些文献没有读到全文，已跳过。",
                "可以：① 把 PDF 放进 literature/ 后调用 POST /kg/ingest?dir=literature；"
                        + "② 稍后重新打开页面再读一次（登录态或网络恢复后可能成功）。",
                "补齐后重新跑抽取即可，图谱会按 paperId 合并，不会产生重复节点。"));
        return view;
    }

    private void append(Map<String, Object> row) {
        try {
            Files.createDirectories(logFile.getParent());
            Files.writeString(logFile, mapper.writeValueAsString(row) + System.lineSeparator(),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception e) {
            log.warn("cannot append fetch log: {}", e.getMessage());
        }
    }

    private void load() {
        if (logFile == null || !Files.exists(logFile)) {
            return;
        }
        try {
            for (String line : Files.readAllLines(logFile, StandardCharsets.UTF_8)) {
                if (line.isBlank()) {
                    continue;
                }
                JsonNode node = mapper.readTree(line);
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("paperId", node.path("paperId").asText(""));
                row.put("title", node.path("title").asText(""));
                row.put("url", node.path("url").asText(""));
                row.put("status", node.path("status").asText("ERROR"));
                row.put("reason", node.path("reason").asText(""));
                row.put("at", node.path("at").asText(""));
                if (!String.valueOf(row.get("paperId")).isBlank()) {
                    latest.put(String.valueOf(row.get("paperId")), row);
                }
            }
        } catch (Exception e) {
            log.warn("cannot read fetch log: {}", e.getMessage());
        }
    }

    /** Visible for tests. */
    List<Map<String, Object>> all() {
        return new ArrayList<>(latest.values());
    }
}
