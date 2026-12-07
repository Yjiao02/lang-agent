package org.example.kg.model;

import java.util.LinkedHashMap;
import java.util.Map;

public record KgNode(String id, String label, String key, Map<String, Object> props) {

    public static KgNode of(String label, String key, Map<String, Object> props) {
        return new KgNode(label + "|" + key, label, key, new LinkedHashMap<>(props));
    }
}
