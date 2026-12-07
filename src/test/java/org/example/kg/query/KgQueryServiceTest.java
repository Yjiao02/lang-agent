package org.example.kg.query;

import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.store.JsonFileKgStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KgQueryServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void substrateQueryReturnsYieldAndPaper() {
        JsonFileKgStore store = new JsonFileKgStore(tempDir.resolve("graph.json"));
        store.upsert(new KgBatch(
                List.of(
                        KgNode.of("Paper", "doi:10.1/x", Map.of("title", "Paper X", "year", 2026)),
                        KgNode.of("Experiment", "doi:10.1/x#E1", Map.of("yieldPct", 87.0)),
                        KgNode.of("Molecule", "molecule:1a", Map.of("name", "1a"))),
                List.of(
                        KgEdge.of("Paper|doi:10.1/x", "REPORTS", "Experiment|doi:10.1/x#E1"),
                        KgEdge.of("Experiment|doi:10.1/x#E1", "HAS_ROLE",
                                "Molecule|molecule:1a", Map.of("role", "SUBSTRATE")))));

        Map<String, Object> result = new KgQueryService(store).substrateReactions("1a");
        assertEquals(1, ((List<?>) result.get("reactions")).size());
    }
}
