package org.example.kg.analyze;

import org.example.kg.model.PaperProfile;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

/**
 * Deterministic routing: the paper's analysed purpose decides which skills run.
 * Low-confidence profiles run the superset so a misjudged perspective cannot
 * silently drop experimental data.
 */
public final class SkillPlanner {

    private SkillPlanner() {
    }

    public static List<Skill> plan(PaperProfile profile) {
        EnumSet<Skill> skills = EnumSet.of(Skill.METADATA, Skill.REFERENCES, Skill.CONTRIBUTION);
        String type = profile.paperType() == null ? "" : profile.paperType().toUpperCase(Locale.ROOT);
        boolean narrative = type.equals("REVIEW") || type.equals("PERSPECTIVE");
        if (!narrative || profile.confidence() < 0.6) {
            skills.add(Skill.EXPERIMENTS);
        }
        return List.copyOf(skills);
    }
}
