package org.example.kg.web;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WebFetchLogTest {

    @TempDir
    Path tempDir;

    @Test
    void recordsAttemptsAndSurvivesReload() {
        Path file = tempDir.resolve("fetch-log.jsonl");
        WebFetchLog log = new WebFetchLog(file);
        log.record("doi:10.1/a", "A", "u", "FETCHED", "stored");
        log.record("doi:10.1/b", "B", "u", "BLOCKED", "paywall");
        log.record("doi:10.1/c", "C", "u", "NO_HTML", "too short");

        Map<String, Object> report = log.report();
        assertEquals(3, report.get("attempted"));
        assertEquals(1L, report.get("fetched"));
        assertEquals(2, report.get("failed"));
        assertEquals(2, ((List<?>) report.get("items")).size());
        assertEquals(3, ((List<?>) report.get("guidance")).size());

        WebFetchLog reloaded = new WebFetchLog(file);
        assertEquals(2, reloaded.failures().size());
        assertEquals("BLOCKED", reloaded.failures().stream()
                .map(row -> row.get("status"))
                .filter("BLOCKED"::equals)
                .findFirst().orElse(""));
    }
}
