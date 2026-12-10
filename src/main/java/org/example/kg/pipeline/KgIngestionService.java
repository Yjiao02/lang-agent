package org.example.kg.pipeline;

import org.example.kg.analyze.Skill;
import org.example.kg.analyze.SkillPlanner;
import org.example.kg.llm.LlmExtractionClient;
import org.example.kg.model.ExtractedContribution;
import org.example.kg.model.ExtractedExperiment;
import org.example.kg.model.PageText;
import org.example.kg.model.PaperInsights;
import org.example.kg.model.PaperMeta;
import org.example.kg.model.PaperProfile;
import org.example.kg.parse.PdfPageLoader;
import org.example.kg.store.KgStores;
import org.example.kg.validate.NumericValidator;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

@Service
public class KgIngestionService {

    private final PdfPageLoader loader;
    private final LlmExtractionClient llm;
    private final BiblioAssembler biblioAssembler;
    private final ChemAssembler chemAssembler;
    private final KgStores stores;
    private final KgJobRegistry jobs;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    public KgIngestionService(PdfPageLoader loader,
                              LlmExtractionClient llm,
                              BiblioAssembler biblioAssembler,
                              ChemAssembler chemAssembler,
                              KgStores stores,
                              KgJobRegistry jobs) {
        this.loader = loader;
        this.llm = llm;
        this.biblioAssembler = biblioAssembler;
        this.chemAssembler = chemAssembler;
        this.stores = stores;
        this.jobs = jobs;
    }

    public String ingestDirectory(String dir, String filter) {
        String jobId = jobs.create();
        executor.execute(() -> runJob(jobId, Path.of(dir), filter));
        return jobId;
    }

    private void runJob(String jobId, Path dir, String filter) {
        List<Path> pdfs;
        try (Stream<Path> stream = Files.list(dir)) {
            pdfs = stream
                    .filter(p -> p.toString().toLowerCase().endsWith(".pdf"))
                    .filter(p -> filter == null || filter.isBlank()
                            || p.getFileName().toString().contains(filter))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            jobs.setTotal(jobId, 1);
            jobs.record(jobId, Map.of("error", "cannot list " + dir + ": " + e.getMessage()), true);
            jobs.finish(jobId);
            return;
        }

        jobs.setTotal(jobId, pdfs.size());
        for (Path pdf : pdfs) {
            try {
                Map<String, Object> outcome = ingestOne(pdf);
                jobs.record(jobId, outcome, false);
            } catch (Exception e) {
                Map<String, Object> failure = new LinkedHashMap<>();
                failure.put("file", pdf.getFileName().toString());
                failure.put("error", e.getClass().getSimpleName() + ": " + e.getMessage());
                jobs.record(jobId, failure, true);
            }
        }
        jobs.finish(jobId);
    }

    /**
     * Bibliographic write happens first and on its own. If chemistry
     * extraction then times out or returns junk, the paper still exists in
     * the literature graph and can be re-processed later.
     */
    public Map<String, Object> ingestOne(Path pdf) {
        List<PageText> pages = loader.load(pdf.toFile());
        String docId = sha1(pdf);

        PaperMeta meta = llm.extractMetadata(docId, pages);
        String paperId = meta.doi() != null && !meta.doi().isBlank()
                ? "doi:" + meta.doi() : "sha:" + docId;

        stores.biblio().upsert(biblioAssembler.assemble(paperId, meta));

        PaperProfile profile = llm.analyzePurpose(docId, pages);
        List<Skill> skills = SkillPlanner.plan(profile);

        List<ExtractedExperiment> experiments = skills.contains(Skill.EXPERIMENTS)
                ? llm.extractExperiments(docId, pages) : List.of();

        List<ExtractedExperiment> valid = experiments.stream()
                .filter(e -> NumericValidator.validate(e).isEmpty())
                .toList();

        List<ExtractedContribution> contributions = skills.contains(Skill.CONTRIBUTION)
                ? llm.extractContributions(docId, pages, valid)
                : List.of();

        PaperInsights insights = llm.extractInsights(docId,
                insightContext(meta, valid, contributions), pages);

        Map<Integer, String> pageTexts = new LinkedHashMap<>();
        pages.forEach(p -> pageTexts.put(p.page(), p.text()));

        stores.chem().upsert(chemAssembler.assemble(
                paperId, meta, profile, valid, contributions, insights, pageTexts));

        Map<String, Object> outcome = new LinkedHashMap<>();
        outcome.put("paperId", paperId);
        outcome.put("file", pdf.getFileName().toString());
        outcome.put("paperType", profile.paperType());
        outcome.put("primaryGoal", profile.primaryGoal());
        outcome.put("purposeConfidence", profile.confidence());
        outcome.put("skills", skills.stream().map(Enum::name).toList());
        outcome.put("experiments", valid.size());
        outcome.put("experimentsRejected", experiments.size() - valid.size());
        outcome.put("contributions", contributions.size());
        return outcome;
    }

    private static String insightContext(PaperMeta meta,
                                         List<ExtractedExperiment> experiments,
                                         List<ExtractedContribution> contributions) {
        StringBuilder sb = new StringBuilder();
        sb.append("[PAPER] ").append(meta.title()).append("\n\n");

        sb.append("[KNOWN REACTION TYPES]\n");
        java.util.Set<String> reactionNames = new java.util.LinkedHashSet<>();
        experiments.stream()
                .map(ExtractedExperiment::reactionType)
                .filter(java.util.Objects::nonNull)
                .forEach(reactionNames::add);
        contributions.stream()
                .filter(c -> "REACTION_TYPE".equals(c.aboutKind()))
                .forEach(c -> reactionNames.add(c.aboutName()));
        reactionNames.forEach(name -> sb.append("- ").append(name).append("\n"));

        sb.append("\n[KNOWN EXPERIMENTS]\n");
        experiments.forEach(e -> sb.append("- ").append(e.localId())
                .append(" | yield=").append(e.yieldPct())
                .append(" | ee=").append(e.eePct())
                .append(" | substrate=").append(e.substrate())
                .append("\n"));

        sb.append("\n[KNOWN CONCEPTS]\n");
        contributions.stream()
                .filter(c -> "CONCEPT".equals(c.aboutKind()))
                .forEach(c -> sb.append("- ").append(c.aboutName()).append("\n"));

        sb.append("\n[KNOWN METHODS]\n");
        contributions.stream()
                .filter(c -> "METHOD".equals(c.aboutKind()))
                .forEach(c -> sb.append("- ").append(c.aboutName()).append("\n"));

        return sb.toString();
    }

    static String sha1(Path file) {        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-1");
            byte[] hash = digest.digest(Files.readAllBytes(file));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new IllegalStateException("cannot hash " + file, e);
        }
    }
}
