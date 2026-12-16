package org.example.science;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Minimal PubChem PUG REST client for compound identity, structure, and
 * physicochemical properties. This is not a general biomedical literature
 * search client.
 */
@Component
public class PubChemClient {

    private static final Logger log = LoggerFactory.getLogger(PubChemClient.class);
    private static final String BASE_URL = "https://pubchem.ncbi.nlm.nih.gov";

    private final RestClient http;
    private final Map<String, Optional<PubChemCompound>> cache = new ConcurrentHashMap<>();

    public PubChemClient() {
        this(RestClient.builder().baseUrl(BASE_URL).build());
    }

    PubChemClient(RestClient http) {
        this.http = http;
    }

    public Optional<PubChemCompound> findCompound(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        String key = name.trim().toLowerCase(Locale.ROOT);
        return cache.computeIfAbsent(key, ignored -> fetch(name.trim()));
    }

    private Optional<PubChemCompound> fetch(String name) {
        try {
            JsonNode root = http.get()
                    .uri(uri -> uri
                            .path("/rest/pug/compound/name/{name}/property/"
                                    + "IUPACName,MolecularFormula,MolecularWeight,"
                                    + "CanonicalSMILES,IsomericSMILES,InChIKey/JSON")
                            .build(name))
                    .retrieve()
                    .body(JsonNode.class);
            if (root == null) {
                return Optional.empty();
            }
            JsonNode properties = root.path("PropertyTable").path("Properties").path(0);
            if (properties.isMissingNode() || !properties.has("CID")) {
                return Optional.empty();
            }
            return Optional.of(new PubChemCompound(
                    properties.path("CID").asLong(),
                    text(properties, "IUPACName"),
                    text(properties, "MolecularFormula"),
                    text(properties, "MolecularWeight"),
                    text(properties, "CanonicalSMILES"),
                    text(properties, "IsomericSMILES"),
                    text(properties, "InChIKey")));
        } catch (Exception e) {
            log.warn("PubChem lookup failed for '{}': {}", name, e.getMessage());
            return Optional.empty();
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? "" : value.asText("");
    }
}
