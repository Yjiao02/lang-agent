package org.example.kg.model;

import java.util.LinkedHashMap;
import java.util.Map;

public record KgEdge(String fromId, String type, String toId, Map<String, Object> props) {

    public static KgEdge of(String fromId, String type, String toId) {
        return new KgEdge(fromId, type, toId, Map.of());
    }

    public static KgEdge of(String fromId, String type, String toId, Map<String, Object> props) {
        return new KgEdge(fromId, type, toId, new LinkedHashMap<>(props));
    }
}
