package org.example.kg.field;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight lexical retrieval over field-session paper metadata and
 * abstracts. It avoids a second model call and works even when the configured
 * relay does not expose an embeddings endpoint.
 */
final class FieldArticleRetriever {

    private static final Pattern TOKEN = Pattern.compile("[a-z0-9]{2,}");
    private static final Set<String> STOP_WORDS = Set.of(
            "about", "after", "also", "among", "and", "are", "been", "between",
            "both", "can", "could", "does", "for", "from", "have", "into", "its",
            "more", "most", "not", "over", "paper", "papers", "that", "the",
            "their", "them", "these", "they", "this", "those", "through", "under",
            "using", "was", "were", "what", "when", "where", "which", "while",
            "with", "within", "would");

    private FieldArticleRetriever() {
    }

    static List<SelectedPaper> select(List<Map<String, Object>> papers,
                                      String question,
                                      String topic,
                                      int limit) {
        if (papers == null || papers.isEmpty() || limit <= 0) {
            return List.of();
        }
        Set<String> questionTerms = terms(question);
        Set<String> topicTerms = terms(topic);

        List<ScoredPaper> scored = new ArrayList<>();
        for (Map<String, Object> paper : papers) {
            Set<String> titleTerms = terms(str(paper.get("title")));
            Set<String> abstractTerms = terms(str(paper.get("abstract")));
            Set<String> metadataTerms = terms(
                    str(paper.get("venue")) + " " + String.valueOf(paper.get("authors")));

            Set<String> matched = new LinkedHashSet<>();
            double score = 0;
            for (String term : questionTerms) {
                boolean found = false;
                if (titleTerms.contains(term)) {
                    score += 5.0;
                    found = true;
                }
                if (abstractTerms.contains(term)) {
                    score += 1.5;
                    found = true;
                }
                if (metadataTerms.contains(term)) {
                    score += 0.5;
                    found = true;
                }
                if (found) {
                    matched.add(term);
                }
            }
            for (String term : topicTerms) {
                if (questionTerms.contains(term)) {
                    continue;
                }
                if (titleTerms.contains(term)) {
                    score += 1.25;
                    matched.add(term);
                } else if (abstractTerms.contains(term)) {
                    score += 0.35;
                }
            }
            score += Math.log1p(Math.max(0, intValue(paper.get("citedBy")))) * 0.02;
            scored.add(new ScoredPaper(paper, score, List.copyOf(matched)));
        }

        scored.sort(Comparator
                .comparingDouble(ScoredPaper::score).reversed()
                .thenComparingInt(p -> -intValue(p.paper().get("citedBy")))
                .thenComparing(p -> str(p.paper().get("title"))));

        List<SelectedPaper> selected = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int relevantSlots = (questionTerms.isEmpty() && topicTerms.isEmpty())
                ? 0
                : Math.max(1, limit - Math.min(2, limit));
        for (int i = 0; i < scored.size() && selected.size() < relevantSlots; i++) {
            ScoredPaper candidate = scored.get(i);
            if (seen.add(paperKey(candidate.paper()))) {
                selected.add(candidate.toSelection());
            }
        }

        List<Map<String, Object>> byCitations = new ArrayList<>(papers);
        byCitations.sort(Comparator
                .comparingInt((Map<String, Object> p) -> -intValue(p.get("citedBy")))
                .thenComparing(p -> str(p.get("title"))));
        for (Map<String, Object> paper : byCitations) {
            if (selected.size() >= limit) {
                break;
            }
            String key = paperKey(paper);
            if (seen.add(key)) {
                ScoredPaper original = scored.stream()
                        .filter(p -> paperKey(p.paper()).equals(key))
                        .findFirst()
                        .orElse(new ScoredPaper(paper, 0, List.of()));
                selected.add(original.toSelection());
            }
        }

        for (ScoredPaper candidate : scored) {
            if (selected.size() >= limit) {
                break;
            }
            if (seen.add(paperKey(candidate.paper()))) {
                selected.add(candidate.toSelection());
            }
        }
        return selected;
    }

    private static Set<String> terms(String text) {
        Set<String> result = new LinkedHashSet<>();
        if (text == null) {
            return result;
        }
        Matcher matcher = TOKEN.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String token = matcher.group();
            if (!STOP_WORDS.contains(token)) {
                result.add(token);
            }
        }
        return result;
    }

    private static String paperKey(Map<String, Object> paper) {
        String id = str(paper.get("paperId"));
        return id.isBlank() ? str(paper.get("doi")) + "|" + str(paper.get("title")) : id;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static int intValue(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    private record ScoredPaper(Map<String, Object> paper,
                               double score,
                               List<String> matchedTerms) {

        SelectedPaper toSelection() {
            return new SelectedPaper(paper, score, matchedTerms);
        }
    }

    record SelectedPaper(Map<String, Object> paper,
                         double score,
                         List<String> matchedTerms) {
    }
}
