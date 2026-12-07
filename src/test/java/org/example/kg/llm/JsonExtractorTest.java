package org.example.kg.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JsonExtractorTest {

    private final JsonExtractor extractor = new JsonExtractor(new ObjectMapper());

    @Test
    void parsesFencedJson() {
        String raw = """
                ```json
                {"experiments":[{"yieldPct":87}]}
                ```
                """;
        JsonNode node = extractor.parse(raw);
        assertEquals(87, node.path("experiments").get(0).path("yieldPct").asInt());
    }

    @Test
    void parsesJsonWithPreambleAndTrailingText() {
        String raw = "分析结果如下：{\"paperType\":\"RESEARCH\"} 以上。";
        assertEquals("RESEARCH", extractor.parse(raw).path("paperType").asText());
    }

    @Test
    void throwsWhenNoJsonObject() {
        assertThrows(JsonExtractor.JsonParseException.class, () -> extractor.parse("没有 JSON"));
    }

    @Test
    void throwsOnBrokenJson() {
        assertThrows(JsonExtractor.JsonParseException.class, () -> extractor.parse("{\"a\": }"));
    }
}
