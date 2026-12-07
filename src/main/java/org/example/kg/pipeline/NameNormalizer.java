package org.example.kg.pipeline;

import java.util.Locale;
import java.util.regex.Pattern;

public final class NameNormalizer {

    /**
     * Paper-local identifiers: 1a, 3k, 11, 4b, L24, C3. These must never be
     * merged across papers — "1a" in two different papers is two compounds.
     */
    private static final Pattern LOCAL_LABEL =
            Pattern.compile("^[0-9]{1,3}[a-z]{0,2}$|^[a-z]{1,3}[0-9]{1,3}[a-z]?$");

    private NameNormalizer() {
    }

    public static String key(String prefix, String name) {
        return prefix + ":" + normalize(name);
    }

    public static String moleculeKey(String paperId, String name) {
        String normalized = normalize(name);
        if (LOCAL_LABEL.matcher(normalized).matches()) {
            return "molecule:" + paperId + "#" + normalized;
        }
        return "molecule:" + normalized;
    }

    public static boolean isLocalLabel(String name) {
        return LOCAL_LABEL.matcher(normalize(name)).matches();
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
