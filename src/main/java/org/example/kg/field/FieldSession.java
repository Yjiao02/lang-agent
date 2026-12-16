package org.example.kg.field;


import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One interactive field-building session. The state machine is deliberately
 * small: infer candidates -> wait for the user to confirm a query -> build the
 * corpus -> answer questions about it.
 */
public class FieldSession {

    public enum Status {
        AWAITING_CONFIRMATION, BUILDING, READY, FAILED
    }

    private final String id;
    private final String source;
    private final int maxPapers;
    private final Integer yearFrom;
    private final Instant createdAt = Instant.now();
    private volatile Status status = Status.AWAITING_CONFIRMATION;
    private volatile String seedTitle = "";
    private volatile String seedDoi = "";
    private volatile String confirmedQuery = "";
    private volatile String error;
    private final List<FieldCandidate> candidates = new ArrayList<>();
    private volatile Map<String, Object> summary = Map.of();
    private volatile List<Map<String, Object>> papers = List.of();

    public FieldSession(String id, String source, int maxPapers, Integer yearFrom) {
        this.id = id;
        this.source = source;
        this.maxPapers = maxPapers;
        this.yearFrom = yearFrom;
    }

    public int maxPapers() {
        return maxPapers;
    }

    public Integer yearFrom() {
        return yearFrom;
    }

    public String id() {
        return id;
    }

    public String source() {
        return source;
    }

    public Status status() {
        return status;
    }

    public void status(Status value) {
        this.status = value;
    }

    public String seedTitle() {
        return seedTitle;
    }

    public void seedTitle(String value) {
        this.seedTitle = value == null ? "" : value;
    }

    public String seedDoi() {
        return seedDoi;
    }

    public void seedDoi(String value) {
        this.seedDoi = value == null ? "" : value;
    }

    public String confirmedQuery() {
        return confirmedQuery;
    }

    public void confirmedQuery(String value) {
        this.confirmedQuery = value == null ? "" : value;
    }

    public String error() {
        return error;
    }

    public void error(String value) {
        this.error = value;
    }

    public List<FieldCandidate> candidates() {
        return candidates;
    }

    public void candidates(List<FieldCandidate> value) {
        candidates.clear();
        candidates.addAll(value);
    }

    public Map<String, Object> summary() {
        return summary;
    }

    public void summary(Map<String, Object> value) {
        this.summary = value;
    }

    public List<Map<String, Object>> papers() {
        return papers;
    }

    public void papers(List<Map<String, Object>> value) {
        this.papers = value;
    }

    public Map<String, Object> view() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", id);
        view.put("source", source);
        view.put("maxPapers", maxPapers);
        view.put("yearFrom", yearFrom);
        view.put("createdAt", createdAt.toString());
        view.put("status", status.name());
        view.put("seedTitle", seedTitle);
        view.put("seedDoi", seedDoi);
        view.put("candidates", candidates);
        view.put("confirmedQuery", confirmedQuery);
        view.put("summary", summary);
        view.put("paperCount", papers.size());
        view.put("papers", papers.stream().limit(50).map(FieldSession::withoutAbstract).toList());
        if (error != null) {
            view.put("error", error);
        }
        return view;
    }

    private static Map<String, Object> withoutAbstract(Map<String, Object> paper) {
        Map<String, Object> row = new LinkedHashMap<>(paper);
        row.remove("abstract");
        return row;
    }
}
