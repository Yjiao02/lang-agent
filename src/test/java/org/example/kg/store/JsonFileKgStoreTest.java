package org.example.kg.store;

import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonFileKgStoreTest {

    @TempDir
    Path tempDir;

    private KgBatch sampleBatch() {
        return new KgBatch(
                List.of(
                        KgNode.of("Paper", "doi:10.1/x", Map.of("title", "A paper")),
                        KgNode.of("Experiment", "doi:10.1/x#E1", Map.of("yieldPct", 87.0)),
                        KgNode.of("Molecule", "molecule:diplophos", Map.of("name", "DiploPhos"))),
                List.of(
                        KgEdge.of("Paper|doi:10.1/x", "REPORTS", "Experiment|doi:10.1/x#E1"),
                        KgEdge.of("Experiment|doi:10.1/x#E1", "HAS_ROLE",
                                "Molecule|molecule:diplophos", Map.of("role", "LIGAND"))));
    }

    @Test
    void upsertIsIdempotent() {
        Path file = tempDir.resolve("graph.json");
        JsonFileKgStore store = new JsonFileKgStore(file);
        store.upsert(sampleBatch());
        String first = store.snapshotHash();
        store.upsert(sampleBatch());

        assertEquals(first, store.snapshotHash());
        assertEquals(1, store.nodesByLabel("Paper").size());
        assertEquals(1, store.nodesByLabel("Experiment").size());
        assertEquals(1, store.nodesByLabel("Molecule").size());
        assertEquals(2, store.edges().size());
    }

    @Test
    void survivesReload() {
        Path file = tempDir.resolve("graph.json");
        new JsonFileKgStore(file).upsert(sampleBatch());

        JsonFileKgStore reloaded = new JsonFileKgStore(file);
        assertTrue(reloaded.node("Paper|doi:10.1/x").isPresent());
        assertEquals(2, reloaded.edges().size());
    }
}
