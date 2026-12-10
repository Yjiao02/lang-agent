package org.example.kg.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.kg.config.KgProperties;
import org.example.kg.model.PageText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LlmExtractionClientTest {

    @TempDir
    Path tempDir;

    private KgProperties props() {
        return new KgProperties("literature",
                tempDir.resolve("biblio.json").toString(),
                tempDir.resolve("chem.json").toString(),
                tempDir.toString(), "data/gold/experiments.jsonl", 10, 0.5);
    }

    @Test
    void cachesRawOutputAndReusesIt() throws Exception {
        int[] calls = {0};
        PurposeAgent agent = text -> {
            calls[0]++;
            return "{\"paperType\":\"RESEARCH\",\"primaryGoal\":\"NEW_METHOD\",\"confidence\":0.9}";
        };
        LlmExtractionClient client = new LlmExtractionClient(null, agent, null, null, null,
                new JsonExtractor(new ObjectMapper()), props(), 1);

        List<PageText> pages = List.of(new PageText(1, "ABSTRACT", "some abstract text"));

        assertEquals("NEW_METHOD", client.analyzePurpose("doc1", pages).primaryGoal());
        assertEquals("NEW_METHOD", client.analyzePurpose("doc1", pages).primaryGoal());
        assertEquals(1, calls[0]);
        try (var files = java.nio.file.Files.list(tempDir.resolve("doc1"))) {
            assertTrue(files.anyMatch(p -> p.getFileName().toString().startsWith("purpose-v")));
        }
    }
}
