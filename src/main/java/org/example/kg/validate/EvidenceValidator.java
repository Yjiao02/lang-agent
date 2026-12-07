package org.example.kg.validate;

import java.util.Locale;

/**
 * Evidence is the trust anchor of the graph: a quote that cannot be located
 * on the cited page is treated as fabricated and the record is rejected.
 */
public final class EvidenceValidator {

    private static final int MIN_QUOTE_LENGTH = 15;

    private EvidenceValidator() {
    }

    public static boolean quoteLocatable(String quote, String pageText) {
        if (quote == null || pageText == null) {
            return false;
        }
        String q = normalize(quote);
        String p = normalize(pageText);
        if (q.length() < MIN_QUOTE_LENGTH) {
            return false;
        }
        if (p.contains(q)) {
            return true;
        }
        String[] fragments = quote.split("\\.\\.\\.|…");
        if (fragments.length > 1) {
            return fragmentsInOrder(fragments, p);
        }
        return tokenOverlap(q, p);
    }

    private static boolean fragmentsInOrder(String[] fragments, String page) {
        int cursor = 0;
        for (String fragment : fragments) {
            String f = normalize(fragment);
            if (f.length() < 8) {
                continue;
            }
            int index = page.indexOf(f, cursor);
            if (index < 0) {
                return false;
            }
            cursor = index + f.length();
        }
        return true;
    }

    private static boolean tokenOverlap(String quote, String page) {
        String[] tokens = quote.split(" ");
        if (tokens.length < 5) {
            return false;
        }
        int hits = 0;
        for (String token : tokens) {
            if (page.contains(token)) {
                hits++;
            }
        }
        return hits >= Math.ceil(tokens.length * 0.9);
    }

    static String normalize(String value) {
        return value.toLowerCase(Locale.ROOT)
                .replaceAll("[\\u2010-\\u2015]", "-")
                .replaceAll("\\s+", " ")
                .trim();
    }
}
