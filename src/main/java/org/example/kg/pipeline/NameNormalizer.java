package org.example.kg.pipeline;

import java.util.Locale;

public final class NameNormalizer {

    private NameNormalizer() {
    }

    public static String key(String prefix, String name) {
        return prefix + ":" + normalize(name);
    }

    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[\\u2010-\\u2015]", "-")
                .replaceAll("\\s+", " ")
                .trim()
                .replaceAll("[.;,]+$", "")
                .trim();
    }
}
