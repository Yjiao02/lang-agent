package org.example.kg.web;

import org.example.kg.llm.LlmExtractionClient;
import org.example.kg.model.ExtractedContribution;
import org.example.kg.model.ExtractedExperiment;
import org.example.kg.model.KgBatch;
import org.example.kg.model.KgNode;
import org.example.kg.model.PageText;
import org.example.kg.model.PaperInsights;
import org.example.kg.model.PaperMeta;
import org.example.kg.model.PaperProfile;
import org.example.kg.pipeline.BiblioAssembler;
import org.example.kg.pipeline.ChemAssembler;
import org.example.kg.pipeline.KgIngestionService;
import org.example.kg.store.KgStores;
import org.example.kg.validate.NumericValidator;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ingests an article that the user's browser already opened: the page posts its
 * extracted text here, and the same extraction chain as PDF ingestion runs.
 *
 * <p>No file is downloaded. This keeps disk clean and avoids the rate limits
 * that hit bulk PDF fetching, while still using the user's authorized session
 * to read content they can already access.</p>
 */
@Service
public class WebIngestionService {

    private static final int CHUNK_CHARS = 2500;

    private final KgStores stores;
    private final LlmExtractionClient llm;
    private final BiblioAssembler biblioAssembler;
    private final ChemAssembler chemAssembler;
    private final WebTextStore webTextStore;
    private final WebFetchLog fetchLog;

    public WebIngestionService(KgStores stores,
                               LlmExtractionClient llm,
                               BiblioAssembler biblioAssembler,
                               ChemAssembler chemAssembler,
                               WebTextStore webTextStore,
                               WebFetchLog fetchLog) {
        this.stores = stores;
        this.llm = llm;
        this.biblioAssembler = biblioAssembler;
        this.chemAssembler = chemAssembler;
        this.webTextStore = webTextStore;
        this.fetchLog = fetchLog;
    }

    public Map<String, Object> ingest(String doi, String title, String url, String text) {
        if (!webTextStore.configured()) {
            throw new IllegalStateException(
                    "web text storage not configured; POST /kg/settings/webtext first");
        }
        if (text == null || text.length() < 2000) {
            throw new IllegalArgumentException("text too short: " + (text == null ? 0 : text.length()));
        }
        String docId = sha1(url == null ? text.substring(0, 500) : url);
        String cleanDoi = doi == null ? "" : doi.replace("https://doi.org/", "").trim();
        String paperId = cleanDoi.isBlank() ? "web:" + docId : "doi:" + cleanDoi;

        List<PageText> pages = WebTextSplitter.split(text, CHUNK_CHARS);
        PaperMeta meta = new PaperMeta(
                title == null ? "" : title,
                List.of(),
                "",
                null,
                cleanDoi.isBlank() ? null : cleanDoi);

        stores.biblio().upsert(biblioAssembler.assemble(paperId, meta));
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("url", url);
        extra.put("source", "web");
        stores.biblio().upsert(new KgBatch(
                List.of(KgNode.of("Paper", paperId, extra)), List.of()));

        String storedPath = webTextStore.save(paperId, meta.title(), url, text);
        fetchLog.record(paperId, meta.title(), url, "FETCHED",
                storedPath == null ? "storage disabled" : "stored: " + storedPath);

        PaperProfile profile = llm.analyzePurpose(docId, pages);
        List<ExtractedExperiment> experiments = llm.extractExperiments(docId, pages);
        List<ExtractedExperiment> valid = experiments.stream()
                .filter(e -> NumericValidator.validate(e).isEmpty())
                .toList();
        List<ExtractedContribution> contributions =
                llm.extractContributions(docId, pages, valid);
        PaperInsights insights = llm.extractInsights(docId,
                KgIngestionService.insightContext(meta, valid, contributions), pages);

        Map<Integer, String> pageTexts = new LinkedHashMap<>();
        pages.forEach(p -> pageTexts.put(p.page(), p.text()));

        stores.chem().upsert(chemAssembler.assemble(
                paperId, meta, profile, valid, contributions, insights, pageTexts));

        Map<String, Object> outcome = new LinkedHashMap<>();
        outcome.put("paperId", paperId);
        outcome.put("title", meta.title());
        outcome.put("url", url);
        outcome.put("pages", pages.size());
        outcome.put("primaryGoal", profile.primaryGoal());
        outcome.put("experiments", valid.size());
        outcome.put("experimentsRejected", experiments.size() - valid.size());
        outcome.put("contributions", contributions.size());
        outcome.put("storedTextPath", storedPath);
        return outcome;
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
