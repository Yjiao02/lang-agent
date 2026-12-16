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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldSessionServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void topicInferenceConfirmBuildThenAsk() {
        FieldSearch search = (topic, yearFrom, cursor, perPage) -> new FieldPage(List.of(
                new FieldPaper("W1", "10.1/a", "Paper A", 2020, 5, "JACS",
                        List.of("A. Author"), "Paper A abstract", "https://oa/a", "", List.of("W2")),
                new FieldPaper("W2", "10.1/b", "Paper B", 2019, 7, "JACS",
                        List.of("B. Author"), "Paper B abstract", "", "", List.of())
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
                tempDir.toString(), "data/gold/experiments.jsonl", 10);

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
        assertTrue(String.valueOf(session.papers().get(0).get("abstract")).contains("abstract"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> exposedPapers =
                (List<Map<String, Object>>) session.view().get("papers");
        assertFalse(exposedPapers.get(0).containsKey("abstract"));

        assertEquals("answer", service.ask(session.id(), "what methods?"));

        java.util.Map<String, Object> graph = service.graph(session.id());
        assertEquals(2, ((java.util.List<?>) graph.get("nodes")).stream()
                .filter(n -> "Paper".equals(((java.util.Map<?, ?>) n).get("label")))
                .count() - 0);
        assertTrue(((java.util.List<?>) graph.get("edges")).stream()
                .anyMatch(e -> "CITES".equals(((java.util.Map<?, ?>) e).get("type"))));
        assertTrue(((java.util.List<?>) graph.get("nodes")).stream()
                .anyMatch(n -> "Topic".equals(((java.util.Map<?, ?>) n).get("label"))));
        assertTrue(((java.util.List<?>) graph.get("edges")).stream()
                .anyMatch(e -> "IN_FIELD".equals(((java.util.Map<?, ?>) e).get("type"))));
    }

    @Test
    void answerRetrievesRelevantAbstractAndReturnsSources() {
        List<FieldPaper> corpus = new ArrayList<>();
        corpus.add(new FieldPaper("W-target", "10.1/target",
                "Palladium ligand optimization for cross coupling", 2024, 3, "ACS Catal.",
                List.of("Target Author"),
                "TARGET_ABSTRACT_MARKER: palladium ligand screening delivered a 95% yield.",
                "", "", List.of()));
        for (int i = 0; i < 11; i++) {
            corpus.add(new FieldPaper("W-" + i, "10.1/other-" + i,
                    "Unrelated catalysis study " + i, 2020, 100 + i, "JOC",
                    List.of("Other Author"),
                    "UNRELATED_ABSTRACT_MARKER " + i,
                    "", "", List.of()));
        }
        corpus.add(new FieldPaper("W-excluded", "10.1/excluded",
                "Low citation background", 2018, 0, "JOC",
                List.of("Low Author"),
                "EXCLUDED_ABSTRACT_MARKER should not enter the context.",
                "", "", List.of()));

        FieldSearch search = (topic, yearFrom, cursor, perPage) ->
                new FieldPage(corpus, null, corpus.size());
        JsonFileKgStore biblio = new JsonFileKgStore(tempDir.resolve("biblio-answer.json"));
        JsonFileKgStore chem = new JsonFileKgStore(tempDir.resolve("chem-answer.json"));
        FieldService fieldService = new FieldService(search, new KgStores(biblio, chem),
                tempDir.resolve("field-answer"));

        FieldInferenceAgent inference = input ->
                "{\"candidates\":[{\"label\":\"wide\",\"query\":\"suzuki coupling\","
                        + "\"rationale\":\"test\",\"confidence\":0.9}]}";
        List<String> capturedInputs = new ArrayList<>();
        FieldAssistant assistant = input -> {
            capturedInputs.add(input);
            return "TARGET_ABSTRACT_MARKER supports the result [A1].";
        };

        KgProperties props = new KgProperties("literature",
                tempDir.resolve("biblio-answer.json").toString(),
                tempDir.resolve("chem-answer.json").toString(),
                tempDir.toString(), "data/gold/experiments.jsonl", 10);
        FieldSessionService service = new FieldSessionService(inference, assistant, fieldService,
                new OpenAlexClient(""), new PdfPageLoader(),
                new JsonExtractor(new ObjectMapper()), props, new KgStores(biblio, chem));

        FieldSession session = service.fromTopic("palladium ligands", 50, 2015);
        service.confirm(session.id(), "suzuki coupling");

        FieldSessionService.FieldAnswer answer = service.answer(
                session.id(), "Which palladium ligand optimization gave the highest yield?");

        assertEquals("TARGET_ABSTRACT_MARKER supports the result [A1].", answer.answer());
        assertEquals(1, capturedInputs.size());
        assertTrue(capturedInputs.get(0).contains("TARGET_ABSTRACT_MARKER"));
        assertFalse(capturedInputs.get(0).contains("EXCLUDED_ABSTRACT_MARKER"));
        assertTrue(answer.sources().stream()
                .anyMatch(source -> "Palladium ligand optimization for cross coupling"
                        .equals(source.get("title"))));
    }
}
