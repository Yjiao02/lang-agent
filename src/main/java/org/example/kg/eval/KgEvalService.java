package org.example.kg.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.pipeline.NameNormalizer;
import org.example.kg.store.KgStore;
import org.example.kg.store.KgStores;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Compares the graph against a human-checked gold file.
 *
 * <p>Two metrics are reported separately because ACS scope labels (1a, 1f)
 * usually name the <em>product</em>, and a paper often reports "the model
 * reaction in 87% yield" without repeating the label next to the number.
 * Text-only extraction can therefore get the number right while missing the
 * label: {@code yieldAccuracy} measures the number, {@code compoundAccuracy}
 * measures number + label.</p>
 */
@Service
public class KgEvalService {

    private static final double YIELD_TOLERANCE = 5.0;

    private final KgStore store;
    private final ObjectMapper mapper = new ObjectMapper();

    public KgEvalService(KgStores stores) {
        this.store = stores.chem();
    }

    public Map<String, Object> evaluate(Path goldPath) throws IOException {
        List<JsonNode> goldRows = new ArrayList<>();
        for (String line : Files.readAllLines(goldPath, StandardCharsets.UTF_8)) {
            if (!line.isBlank()) {
                goldRows.add(mapper.readTree(line));
            }
        }

        List<KgNode> experiments = store.nodesByLabel("Experiment");
        int yieldMatched = 0;
        int compoundMatched = 0;
        List<Map<String, Object>> misses = new ArrayList<>();

        for (JsonNode row : goldRows) {
            String paperId = row.path("paperId").asText();
            double goldYield = row.path("yieldPct").asDouble();
            String goldCompound = row.path("compound").asText("");

            List<KgNode> paperExperiments = experiments.stream()
                    .filter(e -> e.id().startsWith("Experiment|" + paperId + "#"))
                    .toList();

            Optional<KgNode> yieldHit = paperExperiments.stream()
                    .filter(e -> withinTolerance(e, goldYield))
                    .findFirst();
            boolean compoundHit = paperExperiments.stream()
                    .filter(e -> withinTolerance(e, goldYield))
                    .anyMatch(e -> compoundMatches(e, goldCompound));

            if (yieldHit.isPresent()) {
                yieldMatched++;
            }
            if (compoundHit) {
                compoundMatched++;
            }
            if (!yieldHit.isPresent() || !compoundHit) {
                Map<String, Object> miss = new LinkedHashMap<>();
                miss.put("paperId", paperId);
                miss.put("compound", goldCompound);
                miss.put("yieldPct", goldYield);
                miss.put("yieldMatched", yieldHit.isPresent());
                miss.put("compoundMatched", compoundHit);
                misses.add(miss);
            }
        }

        long evidence = store.nodesByLabel("Evidence").size();
        long validated = store.nodesByLabel("Evidence").stream()
                .filter(n -> Boolean.TRUE.equals(n.props().get("validated")))
                .count();
        long withYield = experiments.stream()
                .filter(e -> e.props().get("yieldPct") instanceof Number)
                .count();
        long withCompound = experiments.stream().filter(e -> !compoundRoles(e).isEmpty()).count();

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("goldRows", goldRows.size());
        report.put("yieldMatched", yieldMatched);
        report.put("compoundMatched", compoundMatched);
        report.put("yieldAccuracy", ratio(yieldMatched, goldRows.size()));
        report.put("compoundAccuracy", ratio(compoundMatched, goldRows.size()));
        report.put("predictedExperiments", experiments.size());
        report.put("experimentsWithYield", withYield);
        report.put("experimentsWithCompound", withCompound);
        report.put("evidenceNodes", evidence);
        report.put("evidenceValidated", validated);
        report.put("evidenceValidatedRate", ratio(validated, evidence));
        report.put("papers", store.nodesByLabel("Paper").size());
        report.put("contributions", store.nodesByLabel("Contribution").size());
        report.put("molecules", store.nodesByLabel("Molecule").size());
        report.put("reactionTypes", store.nodesByLabel("ReactionType").size());
        report.put("misses", misses);
        return report;
    }

    private boolean withinTolerance(KgNode experiment, double goldYield) {
        Object value = experiment.props().get("yieldPct");
        return value instanceof Number number
                && Math.abs(number.doubleValue() - goldYield) <= YIELD_TOLERANCE;
    }

    private boolean compoundMatches(KgNode experiment, String goldCompound) {
        if (goldCompound == null || goldCompound.isBlank()) {
            return false;
        }
        return compoundRoles(experiment).stream()
                .anyMatch(predicted -> substrateMatch(predicted, goldCompound));
    }

    private List<String> compoundRoles(KgNode experiment) {
        List<String> names = new ArrayList<>();
        for (KgEdge edge : store.edgesFrom(experiment.id())) {
            if (!edge.type().equals("HAS_ROLE")) {
                continue;
            }
            String role = String.valueOf(edge.props().get("role"));
            if (!role.equals("SUBSTRATE") && !role.equals("PRODUCT")) {
                continue;
            }
            store.node(edge.toId())
                    .ifPresent(n -> names.add(String.valueOf(n.props().get("name"))));
        }
        return names;
    }

    static boolean substrateMatch(String predicted, String gold) {
        if (predicted == null || gold == null) {
            return false;
        }
        String p = NameNormalizer.normalize(predicted);
        String g = NameNormalizer.normalize(gold);
        if (p.equals(g)) {
            return true;
        }
        return Pattern.compile("(^|\\W)" + Pattern.quote(g) + "(\\W|$)").matcher(p).find();
    }

    private static double ratio(long numerator, long denominator) {
        return denominator == 0 ? 0.0 : (double) numerator / denominator;
    }
}
