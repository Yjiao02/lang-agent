package org.example.kg.solve;

import org.example.kg.external.LiteratureSearch;
import org.example.kg.external.LiteratureWork;
import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.store.JsonFileKgStore;
import org.example.kg.store.KgStores;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SolveServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void aggregatesLocalConditionsAndKeepsExternalSeparate() {
        JsonFileKgStore chem = new JsonFileKgStore(tempDir.resolve("chem.json"));
        chem.upsert(new KgBatch(
                List.of(
                        KgNode.of("Paper", "doi:10.1/x", Map.of("title", "Paper X", "year", 2026)),
                        KgNode.of("ReactionType", "rt:ni-catalyzed suzuki-miyaura coupling",
                                Map.of("name", "Ni-catalyzed Suzuki-Miyaura coupling")),
                        KgNode.of("Experiment", "doi:10.1/x#E1", Map.of("yieldPct", 87.0, "temperatureC", 70.0, "timeH", 20.0)),
                        KgNode.of("Experiment", "doi:10.1/x#E2", Map.of("yieldPct", 83.0, "temperatureC", 70.0, "timeH", 20.0)),
                        KgNode.of("Molecule", "molecule:diplophos", Map.of("name", "DiploPhos"))),
                List.of(
                        KgEdge.of("Paper|doi:10.1/x", "REPORTS", "Experiment|doi:10.1/x#E1"),
                        KgEdge.of("Paper|doi:10.1/x", "REPORTS", "Experiment|doi:10.1/x#E2"),
                        KgEdge.of("Experiment|doi:10.1/x#E1", "HAS_TYPE",
                                "ReactionType|rt:ni-catalyzed suzuki-miyaura coupling"),
                        KgEdge.of("Experiment|doi:10.1/x#E2", "HAS_TYPE",
                                "ReactionType|rt:ni-catalyzed suzuki-miyaura coupling"),
                        KgEdge.of("Experiment|doi:10.1/x#E1", "HAS_ROLE",
                                "Molecule|molecule:diplophos", Map.of("role", "LIGAND")),
                        KgEdge.of("Experiment|doi:10.1/x#E2", "HAS_ROLE",
                                "Molecule|molecule:diplophos", Map.of("role", "LIGAND")))));

        JsonFileKgStore biblio = new JsonFileKgStore(tempDir.resolve("biblio.json"));
        LiteratureSearch literature = (query, limit) -> List.of(new LiteratureWork(
                "openalex", "https://openalex.org/W1", "10.1/abc", "External paper", 2025, 42,
                "JACS", List.of("A. Author"), "An abstract about Suzuki coupling."));

        Map<String, Object> result = new SolveService(new KgStores(biblio, chem), List.of(literature))
                .solve("How to improve Ni-catalyzed Suzuki coupling?");

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> options = (List<Map<String, Object>>) result.get("options");
        assertEquals(1, options.size(), "both experiments share one condition signature");
        assertEquals(2, ((Number) options.get(0).get("experiments")).intValue());
        assertEquals(85.0, ((Number) options.get(0).get("yieldMedian")).doubleValue());

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> external = (List<Map<String, Object>>) result.get("external");
        assertEquals(1, external.size());
        assertTrue(String.valueOf(external.get(0).get("title")).contains("External"));
        assertTrue(String.valueOf(result.get("searchQuery")).contains("Suzuki"));
    }
}
