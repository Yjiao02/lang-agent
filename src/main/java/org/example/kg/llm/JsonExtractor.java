package org.example.kg.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class JsonExtractor {

    private final ObjectMapper mapper;

    public JsonExtractor(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public JsonNode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new JsonParseException("empty LLM output");
        }
        String text = stripFence(raw.trim());
        int start = text.indexOf('{');
        int stop = text.lastIndexOf('}');
        if (start < 0 || stop <= start) {
            throw new JsonParseException("no JSON object found");
        }
        try {
            return mapper.readTree(text.substring(start, stop + 1));
        } catch (Exception e) {
            throw new JsonParseException("invalid JSON: " + e.getMessage());
        }
    }

    private static String stripFence(String raw) {
        int open = raw.indexOf("```");
        if (open < 0) {
            return raw;
        }
        int lineEnd = raw.indexOf('\n', open);
        int close = raw.lastIndexOf("```");
        if (lineEnd > 0 && close > lineEnd) {
            return raw.substring(lineEnd + 1, close);
        }
        return raw;
    }

    public static class JsonParseException extends RuntimeException {
        public JsonParseException(String message) {
            super(message);
        }
    }
}
