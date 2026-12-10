package org.example.kg.query;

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

class KgQueryServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void substrateQueryReadsChemistryGraph() {
        JsonFileKgStore chem = new JsonFileKgStore(tempDir.resolve("chem.json"));
        chem.upsert(new KgBatch(
                List.of(
                        KgNode.of("Paper", "doi:10.1/x", Map.of("title", "Paper X", "year", 2026)),
                        KgNode.of("Experiment", "doi:10.1/x#E1", Map.of("yieldPct", 87.0)),
                        KgNode.of("Molecule", "molecule:1a", Map.of("name", "1a"))),
                List.of(
                        KgEdge.of("Paper|doi:10.1/x", "REPORTS", "Experiment|doi:10.1/x#E1"),
                        KgEdge.of("Experiment|doi:10.1/x#E1", "HAS_ROLE",
                                "Molecule|molecule:1a", Map.of("role", "SUBSTRATE")))));

        JsonFileKgStore biblio = new JsonFileKgStore(tempDir.resolve("biblio.json"));
        KgQueryService queries = new KgQueryService(new KgStores(biblio, chem));

        Map<String, Object> result = queries.substrateReactions("1a");
        assertEquals(1, ((List<?>) result.get("reactions")).size());
    }

    @Test
    void paperDetailJoinsBiblioMetadataWithChemContent() {
        JsonFileKgStore chem = new JsonFileKgStore(tempDir.resolve("chem.json"));
        chem.upsert(new KgBatch(
                List.of(
                        KgNode.of("Paper", "doi:10.1/x", Map.of("title", "Paper X", "primaryGoal", "NEW_METHOD")),
                        KgNode.of("Experiment", "doi:10.1/x#E1", Map.of("yieldPct", 87.0))),
                List.of(KgEdge.of("Paper|doi:10.1/x", "REPORTS", "Experiment|doi:10.1/x#E1"))));

        JsonFileKgStore biblio = new JsonFileKgStore(tempDir.resolve("biblio.json"));
        biblio.upsert(new KgBatch(
                List.of(
                        KgNode.of("Paper", "doi:10.1/x", Map.of("title", "Paper X", "venue", "ACS Catal.", "year", 2026)),
                        KgNode.of("Author", "author:a. author", Map.of("name", "A. Author"))),
                List.of(KgEdge.of("Paper|doi:10.1/x", "AUTHORED_BY", "Author|author:a. author"))));

        Map<String, Object> detail = new KgQueryService(new KgStores(biblio, chem))
                .paperDetail("doi:10.1/x");

        @SuppressWarnings("unchecked")
        Map<String, Object> paper = (Map<String, Object>) detail.get("paper");
        assertEquals("ACS Catal.", paper.get("venue"));
        assertEquals("NEW_METHOD", paper.get("primaryGoal"));
        assertEquals(1, ((List<?>) detail.get("experiments")).size());
        assertEquals(1, ((List<?>) detail.get("authors")).size());
        assertTrue(((List<?>) detail.get("experiments")).size() == 1);
    }
}
