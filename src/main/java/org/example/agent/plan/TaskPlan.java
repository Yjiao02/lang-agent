package org.example.agent.plan;

import java.util.List;

/**
 * Validated plan returned by the planner. Steps reference registered
 * capability IDs; unresolved needs are kept separate instead of being mapped
 * to invented tools.
 */
public record TaskPlan(
        String goal,
        List<Step> steps,
        List<MissingCapability> missingCapabilities,
        String clarification
) {

    public TaskPlan {
        steps = steps == null ? List.of() : List.copyOf(steps);
        missingCapabilities = missingCapabilities == null ? List.of() : List.copyOf(missingCapabilities);
        clarification = clarification == null ? "" : clarification;
    }

    public boolean fullyExecutable() {
        return missingCapabilities.isEmpty()
                && steps.stream().allMatch(Step::available);
    }

    public record Step(
            String id,
            String objective,
            String capabilityId,
            List<String> toolNames,
            String input,
            List<String> dependsOn,
            String expectedOutput,
            boolean available,
            String availabilityNote
    ) {

        public Step {
            toolNames = toolNames == null ? List.of() : List.copyOf(toolNames);
            dependsOn = dependsOn == null ? List.of() : List.copyOf(dependsOn);
            availabilityNote = availabilityNote == null ? "" : availabilityNote;
        }
    }

    public record MissingCapability(String need, String reason, String requiredAccess) {
    }
}
