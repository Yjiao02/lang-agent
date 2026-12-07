package org.example.kg.analyze;

import org.example.kg.model.PaperProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillPlannerTest {

    private static PaperProfile profile(String type, double confidence) {
        return new PaperProfile(type, "NEW_METHOD", List.of(), List.of(), confidence, "");
    }

    @Test
    void researchPaperRunsExperiments() {
        List<Skill> skills = SkillPlanner.plan(profile("RESEARCH", 0.9));
        assertTrue(skills.contains(Skill.EXPERIMENTS));
        assertTrue(skills.contains(Skill.CONTRIBUTION));
    }

    @Test
    void perspectiveSkipsExperiments() {
        List<Skill> skills = SkillPlanner.plan(profile("PERSPECTIVE", 0.9));
        assertFalse(skills.contains(Skill.EXPERIMENTS));
        assertTrue(skills.contains(Skill.CONTRIBUTION));
    }

    @Test
    void reviewSkipsExperiments() {
        assertFalse(SkillPlanner.plan(profile("REVIEW", 0.9)).contains(Skill.EXPERIMENTS));
    }

    @Test
    void lowConfidenceFallsBackToExperiments() {
        assertTrue(SkillPlanner.plan(profile("PERSPECTIVE", 0.3)).contains(Skill.EXPERIMENTS));
    }
}
