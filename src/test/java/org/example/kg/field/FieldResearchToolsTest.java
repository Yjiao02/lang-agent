package org.example.kg.field;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.agent.FieldResearchTools;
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

import static org.junit.jupiter.api.Assertions.assertTrue;

class FieldResearchToolsTest {

    @TempDir
    Path tempDir;

    @Test
    void toolChainRunsSearchGraphAndGroundedAnswerInOneMemorySession() {
        FieldSearch search = (topic, yearFrom, cursor, perPage) -> new FieldPage(List.of(
                new FieldPaper("W1", "10.1/a", "Palladium ligand screening", 2024, 9, "ACS Catal.",
                        List.of("A. Author"), "The palladium ligand gave 92% yield.",
                        "https://oa/a", "", List.of()),
                new FieldPaper("W2", "10.1/b", "Nickel coupling background", 2020, 4, "JACS",
                        List.of("B. Author"), "Nickel catalysis background.",
                        "", "", List.of())
        ), null, 2);

        String biblioPath = tempDir.resolve("biblio.json").toString();
        String chemPath = tempDir.resolve("chem.json").toString();
        JsonFileKgStore biblio = new JsonFileKgStore(Path.of(biblioPath));
        JsonFileKgStore chem = new JsonFileKgStore(Path.of(chemPath));
        KgStores stores = new KgStores(biblio, chem);
        FieldService fieldService = new FieldService(search, stores, tempDir.resolve("field"));
        FieldInferenceAgent inference = input ->
                "{\"candidates\":[{\"label\":\"wide\",\"query\":\"suzuki coupling\","
                        + "\"rationale\":\"test\",\"confidence\":0.9}]}";
        FieldAssistant assistant = input -> "Palladium ligand screening reports 92% yield [A1].";
        KgProperties props = new KgProperties("literature", biblioPath, chemPath,
                tempDir.toString(), "data/gold/experiments.jsonl", 10);
        FieldSessionService sessions = new FieldSessionService(
                inference, assistant, fieldService, new OpenAlexClient(""),
                new PdfPageLoader(), new JsonExtractor(new ObjectMapper()), props, stores);
        FieldResearchTools tools = new FieldResearchTools(sessions);

        String discovered = tools.findResearchField("chat-1", "palladium ligands", 10, 2015);
        String fieldSessionId = discovered.lines()
                .filter(line -> line.startsWith("fieldSessionId="))
                .map(line -> line.substring("fieldSessionId=".length()))
                .findFirst()
                .orElseThrow();

        String built = tools.buildFieldKnowledgeGraph("chat-1", "", "");
        assertTrue(built.contains("status=READY"));
        assertTrue(built.contains("/field-graph.html?session=" + fieldSessionId));
        assertTrue(built.contains("graphNodes="));

        String answered = tools.answerFromFieldArticles(
                "chat-1", "", "Which ligand gave the highest yield?");
        assertTrue(answered.contains("92% yield [A1]"));
        assertTrue(answered.contains("Sources:"));
        assertTrue(answered.contains("Palladium ligand screening"));
    }
}
