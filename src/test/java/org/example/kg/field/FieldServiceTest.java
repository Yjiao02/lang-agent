package org.example.kg.field;

import org.example.kg.external.FieldPage;
import org.example.kg.external.FieldPaper;
import org.example.kg.external.FieldSearch;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void buildsBiblioGraphWithCitationSubgraph() {
        FieldSearch search = (topic, yearFrom, cursor, perPage) -> new FieldPage(List.of(
                new FieldPaper("W1", "10.1/a", "Paper A", 2020, 5, "JACS",
                        List.of("A. Author"), "abstract", "https://oa/a", "", List.of("W2")),
                new FieldPaper("W2", "10.1/b", "Paper B", 2019, 7, "JACS",
                        List.of("B. Author"), "abstract", "", "", List.of())
        ), null, 2);

        JsonFileKgStore biblio = new JsonFileKgStore(tempDir.resolve("biblio.json"));
        JsonFileKgStore chem = new JsonFileKgStore(tempDir.resolve("chem.json"));
        FieldService service = new FieldService(search, new KgStores(biblio, chem),
                tempDir.resolve("field"));

        Map<String, Object> summary = service.build("suzuki", 10, 2015);

        assertEquals(2, summary.get("papers"));
        assertEquals(1L, summary.get("citationEdges"));
        assertEquals(1L, summary.get("openAccess"));
        assertTrue(biblio.node("Paper|doi:10.1/a").isPresent());
        assertTrue(Boolean.FALSE.equals(
                biblio.node("Paper|doi:10.1/a").orElseThrow().props().get("inCorpus")));
        assertTrue(biblio.edges().stream().anyMatch(e -> e.type().equals("CITES")));
        assertTrue(Files.exists(tempDir.resolve("field/suzuki.json")));
        KgNode paper = biblio.node("Paper|doi:10.1/a").orElseThrow();
        assertEquals("abstract", paper.props().get("abstract"));
        assertTrue(biblio.node("Topic|topic:suzuki").isPresent());
        assertTrue(biblio.edges().stream().anyMatch(e ->
                e.type().equals("IN_FIELD")
                        && e.fromId().equals("Paper|doi:10.1/a")
                        && e.toId().equals("Topic|topic:suzuki")));

        Map<String, Object> papers = service.papers(10);
        assertEquals(2, papers.get("count"));
    }
}
