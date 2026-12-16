package org.example.science;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ChEMBL REST client for molecule lookup and curated target bioactivity.
 */
@Component
public class ChEMBLClient {

    private static final Logger log = LoggerFactory.getLogger(ChEMBLClient.class);
    private static final String BASE_URL = "https://www.ebi.ac.uk";

    private final RestClient http;
    private final Map<String, List<ChEMBLMolecule>> moleculeCache = new ConcurrentHashMap<>();
    private final Map<String, List<ChEMBLActivity>> activityCache = new ConcurrentHashMap<>();

    public ChEMBLClient() {
        this(RestClient.builder().baseUrl(BASE_URL).build());
    }

    ChEMBLClient(RestClient http) {
        this.http = http;
    }

    public List<ChEMBLMolecule> searchMolecules(String query, int limit) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        int safeLimit = Math.min(Math.max(limit, 1), 10);
        String key = query.trim().toLowerCase(Locale.ROOT) + "|" + safeLimit;
        return moleculeCache.computeIfAbsent(key, ignored -> fetchMolecules(query.trim(), safeLimit));
    }

    public Optional<ChEMBLMolecule> findBestMolecule(String query) {
        List<ChEMBLMolecule> molecules = searchMolecules(query, 5);
        if (molecules.isEmpty()) {
            return Optional.empty();
        }
        String needle = query == null ? "" : query.trim();
        return molecules.stream()
                .filter(m -> needle.equalsIgnoreCase(m.preferredName()))
                .findFirst()
                .or(() -> molecules.stream().findFirst());
    }

    public List<ChEMBLActivity> activities(String chemblId, int limit) {
        if (chemblId == null || chemblId.isBlank()) {
            return List.of();
        }
        int safeLimit = Math.min(Math.max(limit, 1), 50);
        String key = chemblId.trim() + "|" + safeLimit;
        return activityCache.computeIfAbsent(key, ignored -> fetchActivities(chemblId.trim(), safeLimit));
    }

    private List<ChEMBLMolecule> fetchMolecules(String query, int limit) {
        try {
            JsonNode root = http.get()
                    .uri(uri -> uri
                            .path("/chembl/api/data/molecule/search.json")
                            .queryParam("q", query)
                            .queryParam("limit", limit)
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null) {
                return List.of();
            }
            List<ChEMBLMolecule> rows = new ArrayList<>();
            for (JsonNode node : root.path("molecules")) {
                String id = node.path("molecule_chembl_id").asText("");
                if (id.isBlank()) {
                    continue;
                }
                rows.add(new ChEMBLMolecule(
                        id,
                        node.path("pref_name").asText(""),
                        node.path("molecule_type").asText(""),
                        node.path("max_phase").asText(""),
                        node.path("first_approval").isNumber()
                                ? node.path("first_approval").asInt() : null,
                        node.path("molecule_structures")
                                .path("canonical_smiles").asText("")));
            }
            return List.copyOf(rows);
        } catch (Exception e) {
            log.warn("ChEMBL molecule search failed for '{}': {}", query, e.getMessage());
            return List.of();
        }
    }

    private List<ChEMBLActivity> fetchActivities(String chemblId, int limit) {
        try {
            JsonNode root = http.get()
                    .uri(uri -> uri
                            .path("/chembl/api/data/activity.json")
                            .queryParam("molecule_chembl_id", chemblId)
                            .queryParam("limit", limit)
                            .build())
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null) {
                return List.of();
            }
            List<ChEMBLActivity> rows = new ArrayList<>();
            for (JsonNode node : root.path("activities")) {
                rows.add(new ChEMBLActivity(
                        node.path("target_pref_name").asText(""),
                        node.path("standard_type").asText(""),
                        node.path("standard_relation").asText(""),
                        node.path("standard_value").asText(""),
                        node.path("standard_units").asText(""),
                        numberOrNull(node.path("pchembl_value")),
                        node.path("assay_organism").asText(""),
                        node.path("assay_chembl_id").asText("")));
            }
            rows.sort(Comparator
                    .comparing((ChEMBLActivity a) -> a.pchemblValue() == null ? -1.0 : a.pchemblValue())
                    .reversed());
            return List.copyOf(rows);
        } catch (Exception e) {
            log.warn("ChEMBL activity lookup failed for '{}': {}", chemblId, e.getMessage());
            return List.of();
        }
    }

    private static Double numberOrNull(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull() || !node.isNumber()) {
            return null;
        }
        return node.asDouble();
    }
}
