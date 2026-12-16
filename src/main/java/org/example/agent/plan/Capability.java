package org.example.agent.plan;

import java.util.List;

/**
 * A planner-visible capability. Capabilities describe what can be achieved,
 * which concrete agent tools implement it, what access it requires, and whether
 * it is currently available.
 */
public record Capability(
        String id,
        String name,
        String category,
        String description,
        List<String> toolNames,
        List<String> inputs,
        List<String> outputs,
        String accessMode,
        boolean sideEffects,
        boolean available,
        String availabilityNote
) {

    public Capability {
        toolNames = toolNames == null ? List.of() : List.copyOf(toolNames);
        inputs = inputs == null ? List.of() : List.copyOf(inputs);
        outputs = outputs == null ? List.of() : List.copyOf(outputs);
    }
}
