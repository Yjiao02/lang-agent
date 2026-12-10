package org.example.kg.pipeline;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Cleans the free-text reactionType produced by the LLM and maps it to a
 * coarser family so different papers can meet on a shared node.
 *
 * <p>Two problems this solves:
 * <ul>
 *   <li>Experiment categories ("optimization", "control experiment",
 *       "derivatization") were being stored as reaction types.</li>
 *   <li>Papers phrase the same family differently ("Suzuki–Miyaura coupling" vs
 *       "cross-electrophile coupling"), so without a family layer the graph has
 *       no cross-paper chemistry links at all.</li>
 * </ul>
 */
public class ReactionTypeNormalizer {

    private static final List<String> SUFFIXES = List.of(
            " optimization", " optimisation", " study", " screening", " screen",
            " experiment", " comparison", " derivatization", " development", " evaluation");

    private static final Set<String> NON_REACTIONS = Set.of(
            "optimization", "control experiment", "reaction development",
            "substrate scope", "counterion effect", "mechanistic control",
            "mechanistic match/mismatch", "sulfinimidate ester");

    private final Map<String, String> families;

    public ReactionTypeNormalizer() {
        this.families = loadFamilies();
    }

    ReactionTypeNormalizer(Map<String, String> families) {
        this.families = families;
    }

    /** Returns the cleaned reaction name (case preserved), or empty when it is not a reaction. */
    public Optional<String> sanitize(String reactionType) {
        if (reactionType == null || reactionType.isBlank()) {
            return Optional.empty();
        }
        String cleaned = reactionType.strip().replaceAll("[\\u2010-\\u2015]", "-");
        boolean stripped = true;
        while (stripped) {
            stripped = false;
            String lower = cleaned.toLowerCase(java.util.Locale.ROOT);
            for (String suffix : SUFFIXES) {
                if (lower.endsWith(suffix) && cleaned.length() > suffix.length()) {
                    cleaned = cleaned.substring(0, cleaned.length() - suffix.length()).strip();
                    stripped = true;
                }
            }
        }
        String normalized = NameNormalizer.normalize(cleaned);
        if (normalized.isBlank() || NON_REACTIONS.contains(normalized)) {
            return Optional.empty();
        }
        return Optional.of(cleaned);
    }

    /** Family for a cleaned reaction name, if the mapping file covers it. */
    public Optional<String> familyOf(String cleanedReaction) {
        if (cleanedReaction == null) {
            return Optional.empty();
        }
        String normalized = NameNormalizer.normalize(cleanedReaction);
        return families.entrySet().stream()
                .filter(e -> normalized.contains(e.getKey()))
                .map(Map.Entry::getValue)
                .findFirst();
    }

    private static Map<String, String> loadFamilies() {
        Map<String, String> loaded = new LinkedHashMap<>();
        try (InputStream stream = ReactionTypeNormalizer.class
                .getResourceAsStream("/kg/reaction-families.csv")) {
            if (stream == null) {
                return loaded;
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                List<String> lines = reader.lines().collect(Collectors.toList());
                for (String line : lines.subList(1, lines.size())) {
                    if (line.isBlank()) {
                        continue;
                    }
                    String[] parts = line.split(",", 2);
                    if (parts.length == 2) {
                        loaded.put(NameNormalizer.normalize(parts[0]),
                                parts[1].trim());
                    }
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("cannot read /kg/reaction-families.csv", e);
        }
        return loaded;
    }

    /** Visible for tests. */
    List<String> patterns() {
        return new ArrayList<>(families.keySet());
    }
}
