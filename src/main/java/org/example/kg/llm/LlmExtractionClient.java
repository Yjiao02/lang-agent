package org.example.kg.llm;

import com.fasterxml.jackson.databind.JsonNode;
import org.example.kg.config.KgProperties;
import org.example.kg.model.Evidence;
import org.example.kg.model.ExtractedContribution;
import org.example.kg.model.ExtractedExperiment;
import org.example.kg.model.ExtractedProblem;
import org.example.kg.model.ExtractedTechnique;
import org.example.kg.model.InsightLink;
import org.example.kg.model.PageText;
import org.example.kg.model.PaperInsights;
import org.example.kg.model.PaperMeta;
import org.example.kg.model.PaperProfile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Wraps the extraction agents: builds the page-marked input, caches the raw
 * JSON per document so iteration loops never re-bill the same call, and
 * retries once with the parser error appended when the model returns junk.
 */
public class LlmExtractionClient {

    private static final String PROMPT_VERSION = "v3";

    /**
     * Per-stage cache versions: bumping the contributions prompt must not
     * invalidate the expensive experiment extraction.
     */
    private static final java.util.Map<String, String> STAGE_VERSIONS = java.util.Map.of(
            "metadata", "v1",
            "purpose", "v1",
            "experiments", "v3",
            "contributions", "v2",
            "insights", "v1");

    private static final int MAX_PAGE_CHARS = 7000;

    private final MetadataAgent metadataAgent;
    private final PurposeAgent purposeAgent;
    private final ExperimentAgent experimentAgent;
    private final ContributionAgent contributionAgent;
    private final InsightAgent insightAgent;
    private final JsonExtractor json;
    private final KgProperties props;
    private final int maxPages;

    public LlmExtractionClient(MetadataAgent metadataAgent,
                               PurposeAgent purposeAgent,
                               ExperimentAgent experimentAgent,
                               ContributionAgent contributionAgent,
                               InsightAgent insightAgent,
                               JsonExtractor json,
                               KgProperties props,
                               int maxPages) {
        this.metadataAgent = metadataAgent;
        this.purposeAgent = purposeAgent;
        this.experimentAgent = experimentAgent;
        this.contributionAgent = contributionAgent;
        this.insightAgent = insightAgent;
        this.json = json;
        this.props = props;
        this.maxPages = maxPages;
    }

    public PaperMeta extractMetadata(String docId, List<PageText> pages) {
        JsonNode node = cachedCall(docId, "metadata", input -> metadataAgent.chat(input),
                render(pages, true));
        List<String> authors = new ArrayList<>();
        node.path("authors").forEach(a -> authors.add(a.asText()));
        return new PaperMeta(
                node.path("title").asText(""),
                authors,
                node.path("venue").asText(""),
                node.path("year").isNumber() ? node.path("year").asInt() : null,
                node.path("doi").asText(""));
    }

    public PaperProfile analyzePurpose(String docId, List<PageText> pages) {
        return PaperProfile.from(cachedCall(docId, "purpose", purposeAgent::chat,
                render(pages, true)));
    }

    public List<ExtractedExperiment> extractExperiments(String docId, List<PageText> pages) {
        JsonNode node = cachedCall(docId, "experiments", experimentAgent::chat,
                render(pages, false));
        List<ExtractedExperiment> experiments = new ArrayList<>();
        node.path("experiments").forEach(item -> experiments.add(parseExperiment(item)));
        return experiments;
    }

    public List<ExtractedContribution> extractContributions(String docId,
                                                           List<PageText> pages,
                                                           List<ExtractedExperiment> experiments) {
        StringBuilder input = new StringBuilder("[KNOWN EXPERIMENTS]\n");
        for (ExtractedExperiment experiment : experiments) {
            input.append("- ").append(experiment.localId())
                    .append(" | reaction=").append(experiment.reactionType())
                    .append(" | substrate=").append(experiment.substrate())
                    .append(" | yield=").append(experiment.yieldPct())
                    .append(" | ee=").append(experiment.eePct())
                    .append("\n");
        }
        input.append("\n[PAPER TEXT]\n").append(render(pages, false));
        JsonNode node = cachedCall(docId, "contributions", contributionAgent::chat, input.toString());
        List<ExtractedContribution> contributions = new ArrayList<>();
        node.path("contributions").forEach(item -> contributions.add(parseContribution(item)));
        return contributions;
    }

    /**
     * Idea layer: problems, techniques and semantic links. The header carries
     * the already-extracted entity names so the model can only reference nodes
     * that exist in this paper's batch.
     */
    public PaperInsights extractInsights(String docId, String header, List<PageText> pages) {
        String input = header + "\n\n[PAPER TEXT]\n" + render(pages, false);
        JsonNode node = cachedCall(docId, "insights", insightAgent::chat, input);

        List<ExtractedProblem> problems = new ArrayList<>();
        node.path("problems").forEach(item -> problems.add(new ExtractedProblem(
                item.path("name").asText(""),
                item.path("description").asText(""),
                item.path("status").asText("OPEN"),
                evidence(item.path("evidence")))));

        List<ExtractedTechnique> techniques = new ArrayList<>();
        node.path("techniques").forEach(item -> techniques.add(new ExtractedTechnique(
                item.path("name").asText(""),
                item.path("category").asText("OTHER"))));

        List<InsightLink> links = new ArrayList<>();
        node.path("links").forEach(item -> links.add(new InsightLink(
                item.path("fromKind").asText(""),
                item.path("fromName").asText(""),
                item.path("relation").asText(""),
                item.path("toKind").asText(""),
                item.path("toName").asText(""))));

        return new PaperInsights(problems, techniques, links);
    }

    private JsonNode cachedCall(String docId, String stage, Function<String, String> call, String input) {
        Path cacheFile = Path.of(props.cachePath(), docId,
                stage + "-" + STAGE_VERSIONS.getOrDefault(stage, PROMPT_VERSION) + ".json");
        if (Files.exists(cacheFile)) {
            try {
                return json.parse(Files.readString(cacheFile, StandardCharsets.UTF_8));
            } catch (IOException | RuntimeException ignored) {
                // fall through to a fresh call
            }
        }
        String raw = call.apply(input);
        JsonNode parsed;
        try {
            parsed = json.parse(raw);
        } catch (JsonExtractor.JsonParseException first) {
            String repaired = call.apply(input + "\n\n上一条输出无法解析为 JSON：" + first.getMessage()
                    + "\n请只输出一个合法 JSON 对象，不要输出任何其他文字。");
            parsed = json.parse(repaired);
        }
        try {
            Files.createDirectories(cacheFile.getParent());
            Files.writeString(cacheFile, parsed.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("failed to write cache " + cacheFile, e);
        }
        return parsed;
    }

    private ExtractedExperiment parseExperiment(JsonNode node) {
        return new ExtractedExperiment(
                node.path("localId").asText(""),
                textOrNull(node, "reactionType"),
                textOrNull(node, "substrate"),
                textOrNull(node, "product"),
                textOrNull(node, "catalyst"),
                textOrNull(node, "ligand"),
                textOrNull(node, "base"),
                textOrNull(node, "solvent"),
                textOrNull(node, "additive"),
                numberOrNull(node, "temperatureC"),
                numberOrNull(node, "timeH"),
                numberOrNull(node, "yieldPct"),
                numberOrNull(node, "eePct"),
                node.path("outcomeStatus").asText("POSITIVE"),
                evidence(node.path("evidence")));
    }

    private ExtractedContribution parseContribution(JsonNode node) {
        List<String> supportedBy = new ArrayList<>();
        node.path("supportedBy").forEach(id -> supportedBy.add(id.asText()));
        return new ExtractedContribution(
                node.path("localId").asText(""),
                node.path("type").asText("NEW_METHOD"),
                node.path("statement").asText(""),
                node.path("aboutKind").asText("METHOD"),
                node.path("aboutName").asText(""),
                node.path("aboutDefinition").asText(""),
                supportedBy,
                evidence(node.path("evidence")));
    }

    private static Evidence evidence(JsonNode node) {
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        return new Evidence(node.path("page").asInt(0),
                node.path("section").asText(""),
                node.path("quote").asText(""));
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }

    private static Double numberOrNull(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isNumber() ? value.asDouble() : null;
    }

    private List<PageText> headTail(List<PageText> pages) {
        if (pages.size() <= 2) {
            return pages;
        }
        List<PageText> selected = new ArrayList<>();
        selected.add(pages.get(0));
        selected.add(pages.get(pages.size() - 1));
        return selected;
    }

    private List<PageText> window(List<PageText> pages) {
        return pages.subList(0, Math.min(maxPages, pages.size()));
    }

    private String render(List<PageText> pages, boolean headTailOnly) {
        List<PageText> selected = headTailOnly ? headTail(pages) : window(pages);
        StringBuilder sb = new StringBuilder();
        for (PageText page : selected) {
            String text = page.text();
            if (text.length() > MAX_PAGE_CHARS) {
                text = text.substring(0, MAX_PAGE_CHARS);
            }
            sb.append("[PAGE ").append(page.page())
                    .append(" | SECTION: ").append(page.section()).append("]\n")
                    .append(text).append("\n\n");
        }
        return sb.toString();
    }
}
