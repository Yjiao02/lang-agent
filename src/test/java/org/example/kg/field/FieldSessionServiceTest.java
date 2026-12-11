package org.example.kg.field;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.kg.config.KgProperties;
import org.example.kg.external.FieldPage;
import org.example.kg.external.FieldPaper;
import org.example.kg.external.FieldSearch;
import org.example.kg.external.OpenAlexClient;
import org.example.kg.llm.FieldAssistant;
import org.example.kg.llm.FieldInferenceAgent;
import org.example.kg.llm.JsonExtractor;
import org.example.kg.parse.PdfPageLoader;
import org.example.kg.store.JsonFileKgStore;
import org.example.kg.store.KgStores;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldSessionServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void topicInferenceConfirmBuildThenAsk() {
        FieldSearch search = (topic, yearFrom, cursor, perPage) -> new FieldPage(List.of(
                new FieldPaper("W1", "10.1/a", "Paper A", 2020, 5, "JACS",
                        List.of("A. Author"), "abstract", "https://oa/a", "", List.of("W2")),
                new FieldPaper("W2", "10.1/b", "Paper B", 2019, 7, "JACS",
                        List.of("B. Author"), "abstract", "", "", List.of())
        ), null, 2);

        JsonFileKgStore biblio = new JsonFileKgStore(tempDir.resolve("biblio.json"));
        JsonFileKgStore chem = new JsonFileKgStore(tempDir.resolve("chem.json"));
        FieldService fieldService = new FieldService(search, new KgStores(biblio, chem),
                tempDir.resolve("field"));

        FieldInferenceAgent inference = input -> """
                {"candidates":[
                  {"label":"宽","query":"suzuki coupling","rationale":"terms","confidence":0.9},
                  {"label":"窄","query":"\\"Suzuki-Miyaura\\" hindered nickel","rationale":"terms","confidence":0.6}]}
                """;
        FieldAssistant assistant = input -> "answer";

        KgProperties props = new KgProperties("literature",
                tempDir.resolve("biblio.json").toString(),
                tempDir.resolve("chem.json").toString(),
                tempDir.toString(), "data/gold/experiments.jsonl", 10, 0.5);

        FieldSessionService service = new FieldSessionService(inference, assistant, fieldService,
                new OpenAlexClient(""), new PdfPageLoader(),
                new JsonExtractor(new ObjectMapper()), props, new KgStores(biblio, chem));

        FieldSession session = service.fromTopic("suzuki", 10, 2015);
        assertEquals(2, session.candidates().size());
        assertEquals(FieldSession.Status.AWAITING_CONFIRMATION, session.status());

        service.confirm(session.id(), "suzuki coupling");
        assertEquals(FieldSession.Status.READY, session.status());
        assertEquals(2, session.papers().size());
        assertTrue(((Number) session.summary().get("papers")).intValue() == 2);

        assertEquals("answer", service.ask(session.id(), "what methods?"));

        java.util.Map<String, Object> graph = service.graph(session.id());
        assertEquals(2, ((java.util.List<?>) graph.get("nodes")).stream()
                .filter(n -> "Paper".equals(((java.util.Map<?, ?>) n).get("label")))
                .count() - 0);
        assertTrue(((java.util.List<?>) graph.get("edges")).stream()
                .anyMatch(e -> "CITES".equals(((java.util.Map<?, ?>) e).get("type"))));
    }
}
