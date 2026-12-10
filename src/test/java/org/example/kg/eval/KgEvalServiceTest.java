package org.example.kg.eval;

import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.store.JsonFileKgStore;
import org.example.kg.store.KgStores;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KgEvalServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void matchesYieldAndCompoundSeparately() throws Exception {
        JsonFileKgStore store = new JsonFileKgStore(tempDir.resolve("graph.json"));
        store.upsert(new KgBatch(
                List.of(
                        KgNode.of("Experiment", "doi:10.1/x#E1", Map.of("yieldPct", 89.0)),
                        KgNode.of("Experiment", "doi:10.1/x#E2", Map.of("yieldPct", 15.0)),
                        KgNode.of("Molecule", "molecule:1a", Map.of("name", "1a"))),
                List.of(KgEdge.of("Experiment|doi:10.1/x#E1", "HAS_ROLE",
                        "Molecule|molecule:1a", Map.of("role", "PRODUCT")))));

        Path gold = tempDir.resolve("gold.jsonl");
        Files.writeString(gold, """
                {"paperId":"doi:10.1/x","page":4,"compound":"1a","yieldPct":87.0}
                {"paperId":"doi:10.1/x","page":4,"compound":"1z","yieldPct":50.0}
                """);

        Map<String, Object> report = new KgEvalService(new KgStores(store, store)).evaluate(gold);
        assertEquals(2, report.get("goldRows"));
        assertEquals(1, report.get("yieldMatched"));
        assertEquals(1, report.get("compoundMatched"));
        assertEquals(0.5, report.get("yieldAccuracy"));
        assertEquals(0.5, report.get("compoundAccuracy"));
    }
}
