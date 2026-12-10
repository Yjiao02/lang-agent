package org.example.kg.tool;

import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.query.BiblioQueryService;
import org.example.kg.query.KgQueryService;
import org.example.kg.store.JsonFileKgStore;
import org.example.kg.store.KgStores;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

class KgToolsTest {

    @TempDir
    Path tempDir;

    private KgTools tools() {
        JsonFileKgStore store = new JsonFileKgStore(tempDir.resolve("graph.json"));
        store.upsert(new KgBatch(
                List.of(
                        KgNode.of("Paper", "doi:10.1/x",
                                Map.of("title", "DiploPhos paper", "year", 2026, "venue", "ACS Catal.")),
                        KgNode.of("Author", "author:a. author", Map.of("name", "A. Author")),
                        KgNode.of("Venue", "venue:acs catal", Map.of("name", "ACS Catal.")),
                        KgNode.of("Experiment", "doi:10.1/x#E1", Map.of("yieldPct", 87.0)),
                        KgNode.of("Molecule", "molecule:doi:10.1/x#1a", Map.of("name", "1a")),
                        KgNode.of("Contribution", "doi:10.1/x#C1",
                                Map.of("type", "NEW_ENTITY", "statement", "DiploPhos ligand"))),
                List.of(
                        KgEdge.of("Paper|doi:10.1/x", "AUTHORED_BY", "Author|author:a. author"),
                        KgEdge.of("Paper|doi:10.1/x", "PUBLISHED_IN", "Venue|venue:acs catal"),
                        KgEdge.of("Paper|doi:10.1/x", "REPORTS", "Experiment|doi:10.1/x#E1"),
                        KgEdge.of("Experiment|doi:10.1/x#E1", "HAS_ROLE",
                                "Molecule|molecule:doi:10.1/x#1a", Map.of("role", "PRODUCT")),
                        KgEdge.of("Paper|doi:10.1/x", "PROPOSES", "Contribution|doi:10.1/x#C1"))));
        KgStores stores = new KgStores(store, store);
        return new KgTools(new KgQueryService(stores), new BiblioQueryService(stores), stores);
    }

    @Test
    void paperDetailListsContributionsAndExperiments() {
        String text = tools().paperDetail("doi:10.1/x");
        assertTrue(text.contains("DiploPhos paper"));
        assertTrue(text.contains("#C1"));
        assertTrue(text.contains("DiploPhos ligand"));
        assertTrue(text.contains("#E1"));
        assertTrue(text.contains("87.0"));
    }

    @Test
    void bibliographicToolsReadBiblioGraph() {
        KgTools tools = tools();
        assertTrue(tools.biblioPaper("doi:10.1/x").contains("ACS Catal."));
        assertTrue(tools.biblioPaper("doi:10.1/x").contains("A. Author"));
        assertTrue(tools.papersByAuthor("A. Author").contains("doi:10.1/x"));
        assertTrue(tools.papersByVenue("ACS Catal.").contains("doi:10.1/x"));
    }

    @Test
    void localLabelNeedsPaperId() {
        KgTools tools = tools();
        assertTrue(tools.findCompound("1a", null).contains("paperId"));
        assertTrue(tools.findCompound("1a", "doi:10.1/x").contains("#E1"));
    }

    @Test
    void unknownPaperIsReportedNotThrown() {
        assertTrue(tools().paperDetail("doi:missing").contains("paper not found"));
    }

    @Test
    void searchPapersMatchesTitle() {
        assertTrue(tools().searchPapers("diplophos").contains("doi:10.1/x"));
        assertTrue(tools().searchPapers("nothing-here").contains("no paper matches"));
    }
}
