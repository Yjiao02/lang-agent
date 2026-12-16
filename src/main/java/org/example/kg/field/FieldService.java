package org.example.kg.field;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.kg.external.FieldPage;
import org.example.kg.external.FieldPaper;
import org.example.kg.external.FieldSearch;
import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.pipeline.NameNormalizer;
import org.example.kg.store.KgStore;
import org.example.kg.store.KgStores;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Field-first corpus builder.
 *
 * <p>Given a topic, walks OpenAlex with cursor pagination to a reproducible
 * boundary (year filter + max papers), then writes the bibliographic graph:
 * Paper / Author / Venue plus CITES edges restricted to the collected set.
 * Chemistry extraction is deliberately not attempted here — most field papers
 * are metadata-only until a PDF is available.</p>
 */
@Service
public class FieldService {

    private static final Path DIR = Path.of("data/kg/field");
    private static final int PAGE_SIZE = 200;
    private static final int MAX_STORED_ABSTRACT_CHARS = 6000;

    private final FieldSearch search;
    private final KgStore biblio;
    private final Path dir;
    private final ObjectMapper mapper = new ObjectMapper();
    private volatile List<Map<String, Object>> lastPapers = List.of();
    private volatile String lastTopic = "";

    @Autowired
    public FieldService(FieldSearch search, KgStores stores) {
        this(search, stores, DIR);
    }

    FieldService(FieldSearch search, KgStores stores, Path dir) {
        this.search = search;
        this.biblio = stores.biblio();
        this.dir = dir;
    }

    public Map<String, Object> build(String topic, int maxPapers, Integer yearFrom) {
        return buildResult(topic, maxPapers, yearFrom).summary();
    }

    /**
     * Same work as {@link #build}, but also returns the exact paper rows for
     * this build so concurrent sessions never read another topic's last result.
     */
    public FieldBuildResult buildResult(String topic, int maxPapers, Integer yearFrom) {
        List<FieldPaper> papers = new ArrayList<>();
        Map<String, FieldPaper> unique = new LinkedHashMap<>();
        String cursor = "*";
        int total = 0;
        while (unique.size() < maxPapers && cursor != null) {
            FieldPage page = search.page(topic, yearFrom, cursor,
                    Math.min(PAGE_SIZE, Math.max(1, maxPapers - unique.size())));
            if (unique.isEmpty()) {
                total = page.total();
            }
            for (FieldPaper paper : page.papers()) {
                String key = !paper.doi().isBlank()
                        ? paper.doi().toLowerCase(java.util.Locale.ROOT)
                        : paper.openalexId();
                unique.putIfAbsent(key, paper);
            }
            if (page.papers().isEmpty()) {
                break;
            }
            cursor = page.nextCursor();
        }
        papers.addAll(unique.values().stream().limit(maxPapers).toList());

        KgBatch batch = toBatch(topic, papers);
        biblio.upsert(batch);

        Map<String, Object> summary = summarize(topic, yearFrom, papers, total, batch);
        List<Map<String, Object>> rows = papers.stream().map(this::paperRow).toList();
        writeManifest(topic, summary, rows);
        lastPapers = rows;
        lastTopic = topic;
        return new FieldBuildResult(summary, rows);
    }

    public Map<String, Object> papers(int limit) {
        List<Map<String, Object>> rows = lastPapers.stream().limit(limit).toList();
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("topic", lastTopic);
        view.put("count", rows.size());
        view.put("papers", rows);
        return view;
    }

    private KgBatch toBatch(String topic, List<FieldPaper> papers) {
        List<KgNode> nodes = new ArrayList<>();
        List<KgEdge> edges = new ArrayList<>();

        Map<String, String> keyByOpenAlex = new LinkedHashMap<>();
        for (FieldPaper paper : papers) {
            keyByOpenAlex.put(paper.openalexId(), paperKey(paper));
        }

        Set<String> seenVenues = new LinkedHashSet<>();
        Set<String> seenAuthors = new LinkedHashSet<>();
        String topicKey = NameNormalizer.key("topic", topic);
        nodes.add(KgNode.of("Topic", topicKey, Map.of("name", topic)));
        int citationEdges = 0;

        for (FieldPaper paper : papers) {
            String key = paperKey(paper);
            boolean local = biblio.node("Paper|" + key).isPresent();
            Map<String, Object> props = new LinkedHashMap<>();
            props.put("title", paper.title());
            props.put("year", paper.year());
            props.put("doi", paper.doi());
            props.put("field", topic);
            props.put("citedBy", paper.citedBy());
            props.put("hasAbstract", !paper.abstractText().isBlank());
            props.put("openalexId", paper.openalexId());
            props.put("authors", paper.authors().stream().limit(20).toList());
            if (!local) {
                props.put("inCorpus", false);
            }
            if (!paper.abstractText().isBlank()) {
                props.put("abstract", truncate(paper.abstractText(), MAX_STORED_ABSTRACT_CHARS));
            }
            if (!paper.oaUrl().isBlank()) {
                props.put("oaUrl", paper.oaUrl());
            }
            if (!paper.pdfUrl().isBlank()) {
                props.put("pdfUrl", paper.pdfUrl());
            }
            nodes.add(KgNode.of("Paper", key, props));
            edges.add(KgEdge.of("Paper|" + key, "IN_FIELD", "Topic|" + topicKey));

            if (!paper.venue().isBlank()) {
                String venueKey = NameNormalizer.key("venue", paper.venue());
                if (seenVenues.add(venueKey)) {
                    nodes.add(KgNode.of("Venue", venueKey, Map.of("name", paper.venue())));
                }
                edges.add(KgEdge.of("Paper|" + key, "PUBLISHED_IN", "Venue|" + venueKey));
            }
            for (String author : paper.authors()) {
                if (author == null || author.isBlank()) {
                    continue;
                }
                String authorKey = NameNormalizer.key("author", author);
                if (seenAuthors.add(authorKey)) {
                    nodes.add(KgNode.of("Author", authorKey, Map.of("name", author)));
                }
                edges.add(KgEdge.of("Paper|" + key, "AUTHORED_BY", "Author|" + authorKey));
            }

            for (String reference : paper.referencedWorks()) {
                String refKey = keyByOpenAlex.get(reference);
                if (refKey != null && !refKey.equals(key)) {
                    edges.add(KgEdge.of("Paper|" + key, "CITES", "Paper|" + refKey));
                    citationEdges++;
                }
            }
        }
        return new KgBatch(nodes, edges);
    }

    private Map<String, Object> summarize(String topic, Integer yearFrom,
                                          List<FieldPaper> papers, int total, KgBatch batch) {
        Map<String, Integer> byYear = new java.util.TreeMap<>();
        Map<String, Integer> byVenue = new LinkedHashMap<>();
        long openAccess = 0;
        long withAbstract = 0;
        for (FieldPaper paper : papers) {
            if (paper.year() != null) {
                byYear.merge(String.valueOf(paper.year()), 1, Integer::sum);
            }
            if (!paper.venue().isBlank()) {
                byVenue.merge(paper.venue(), 1, Integer::sum);
            }
            if (!paper.oaUrl().isBlank()) {
                openAccess++;
            }
            if (!paper.abstractText().isBlank()) {
                withAbstract++;
            }
        }
        List<Map.Entry<String, Integer>> venues = byVenue.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                .limit(10)
                .toList();
        long citationEdges = batch.edges().stream()
                .filter(e -> e.type().equals("CITES"))
                .count();

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("topic", topic);
        summary.put("yearFrom", yearFrom);
        summary.put("papers", papers.size());
        summary.put("totalMatching", total);
        summary.put("openAccess", openAccess);
        summary.put("withAbstract", withAbstract);
        summary.put("citationEdges", citationEdges);
        summary.put("byYear", byYear);
        summary.put("topVenues", venues.stream().map(e ->
                Map.of("venue", e.getKey(), "papers", e.getValue())).toList());
        return summary;
    }

    private void writeManifest(String topic, Map<String, Object> summary,
                               List<Map<String, Object>> papers) {
        try {
            Files.createDirectories(dir);
            Map<String, Object> manifest = new LinkedHashMap<>(summary);
            manifest.put("items", papers);
            Path file = dir.resolve(slug(topic) + ".json");
            mapper.writerWithDefaultPrettyPrinter().writeValue(file.toFile(), manifest);
            summary.put("manifest", file.toString());
        } catch (Exception e) {
            summary.put("manifestError", e.getMessage());
        }
    }

    private Map<String, Object> paperRow(FieldPaper paper) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("paperId", paperKey(paper));
        row.put("title", paper.title());
        row.put("year", paper.year());
        row.put("venue", paper.venue());
        row.put("doi", paper.doi());
        row.put("citedBy", paper.citedBy());
        row.put("authors", paper.authors().stream().limit(5).toList());
        row.put("openAccess", !paper.oaUrl().isBlank() || !paper.pdfUrl().isBlank());
        row.put("oaUrl", paper.oaUrl());
        row.put("pdfUrl", paper.pdfUrl());
        row.put("hasAbstract", !paper.abstractText().isBlank());
        if (!paper.abstractText().isBlank()) {
            row.put("abstract", truncate(paper.abstractText(), MAX_STORED_ABSTRACT_CHARS));
        }
        return row;
    }

    private static String truncate(String text, int maxChars) {
        if (text == null || text.length() <= maxChars) {
            return text == null ? "" : text;
        }
        return text.substring(0, maxChars);
    }

    private static String paperKey(FieldPaper paper) {
        return !paper.doi().isBlank()
                ? "doi:" + paper.doi()
                : "openalex:" + paper.openalexId();
    }

    private static String slug(String topic) {
        String base = NameNormalizer.normalize(topic)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-|-$", "");
        if (base.length() > 40) {
            base = base.substring(0, 40);
        }
        return base.isBlank() ? "field" : base;
    }

    public record FieldBuildResult(Map<String, Object> summary,
                                   List<Map<String, Object>> papers) {

        public FieldBuildResult {
            papers = List.copyOf(papers);
        }
    }
}
