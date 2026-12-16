package org.example.agent.plan;

import com.fasterxml.jackson.databind.JsonNode;
import org.example.kg.llm.JsonExtractor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Produces and validates a goal-driven plan. The model may only choose
 * capability IDs present in the runtime catalog; unavailable or invented
 * capabilities are surfaced as gaps instead of being silently treated as real
 * tools.
 */
@Service
public class TaskPlannerService {

    private final CapabilityRegistry registry;
    private final TaskPlannerAgent planner;
    private final JsonExtractor json;

    public TaskPlannerService(CapabilityRegistry registry,
                              TaskPlannerAgent planner,
                              JsonExtractor json) {
        this.registry = registry;
        this.planner = planner;
        this.json = json;
    }

    public TaskPlan plan(String goal) {
        if (goal == null || goal.isBlank()) {
            throw new IllegalArgumentException("goal is required");
        }
        String input = "[CAPABILITY_CATALOG]\n" + registry.catalogText()
                + "\n\n[USER_GOAL]\n" + goal.trim();
        JsonNode root = json.parse(planner.plan(input));
        return toValidatedPlan(goal.trim(), root);
    }

    public String render(TaskPlan plan) {
        StringBuilder out = new StringBuilder();
        out.append("goal=").append(plan.goal()).append("\n")
                .append("fullyExecutable=").append(plan.fullyExecutable()).append("\n")
                .append("steps:\n");
        if (plan.steps().isEmpty()) {
            out.append("(none)\n");
        }
        for (TaskPlan.Step step : plan.steps()) {
            out.append("- [").append(step.id()).append("] ").append(step.objective()).append("\n")
                    .append("  capabilityId=").append(step.capabilityId()).append("\n")
                    .append("  tools=").append(step.toolNames().isEmpty()
                            ? "(none)" : String.join(", ", step.toolNames())).append("\n")
                    .append("  dependsOn=").append(step.dependsOn().isEmpty()
                            ? "(none)" : String.join(", ", step.dependsOn())).append("\n")
                    .append("  input=").append(step.input()).append("\n")
                    .append("  expectedOutput=").append(step.expectedOutput()).append("\n")
                    .append("  available=").append(step.available()).append("\n");
            if (!step.availabilityNote().isBlank()) {
                out.append("  availabilityNote=").append(step.availabilityNote()).append("\n");
            }
        }
        out.append("missingCapabilities:\n");
        if (plan.missingCapabilities().isEmpty()) {
            out.append("(none)\n");
        }
        for (TaskPlan.MissingCapability missing : plan.missingCapabilities()) {
            out.append("- need=").append(missing.need())
                    .append(" | reason=").append(missing.reason())
                    .append(" | requiredAccess=").append(missing.requiredAccess()).append("\n");
        }
        out.append("clarification=")
                .append(plan.clarification().isBlank() ? "(none)" : plan.clarification());
        return out.toString();
    }

    private TaskPlan toValidatedPlan(String originalGoal, JsonNode root) {
        String goal = text(root.path("goal"));
        if (goal.isBlank()) {
            goal = originalGoal;
        }

        List<TaskPlan.Step> steps = new ArrayList<>();
        Set<String> stepIds = new LinkedHashSet<>();
        int ordinal = 1;
        for (JsonNode node : array(root.path("steps"))) {
            String id = text(node.path("id"));
            if (id.isBlank() || !stepIds.add(id)) {
                id = "s" + ordinal;
                while (!stepIds.add(id)) {
                    id = "s" + (++ordinal);
                }
            }
            ordinal++;
            String capabilityId = text(node.path("capabilityId"));
            String objective = text(node.path("objective"));
            String input = text(node.path("input"));
            String expectedOutput = text(node.path("expectedOutput"));
            List<String> dependsOn = strings(node.path("dependsOn"));

            Capability capability = registry.find(capabilityId).orElse(null);
            if (capability == null) {
                steps.add(new TaskPlan.Step(
                        id,
                        objective.isBlank() ? "Unresolved step: " + capabilityId : objective,
                        capabilityId,
                        List.of(),
                        input,
                        dependsOn,
                        expectedOutput,
                        false,
                        "capability is not registered in the runtime catalog"));
            } else {
                steps.add(new TaskPlan.Step(
                        id,
                        objective,
                        capability.id(),
                        capability.toolNames(),
                        input,
                        dependsOn,
                        expectedOutput,
                        capability.available(),
                        capability.availabilityNote()));
            }
        }

        Map<String, TaskPlan.MissingCapability> missingByNeed = new LinkedHashMap<>();
        for (JsonNode node : array(root.path("missingCapabilities"))) {
            TaskPlan.MissingCapability missing = new TaskPlan.MissingCapability(
                    text(node.path("need")),
                    text(node.path("reason")),
                    text(node.path("requiredAccess")));
            if (!missing.need().isBlank()) {
                missingByNeed.putIfAbsent(missing.need().toLowerCase(java.util.Locale.ROOT), missing);
            }
        }
        for (TaskPlan.Step step : steps) {
            if (step.available()) {
                continue;
            }
            String need = step.capabilityId().isBlank()
                    ? step.objective()
                    : step.capabilityId();
            String key = need.toLowerCase(java.util.Locale.ROOT);
            missingByNeed.putIfAbsent(key, new TaskPlan.MissingCapability(
                    need,
                    step.availabilityNote(),
                    "Required by planned step " + step.id()));
        }
        if (steps.isEmpty() && missingByNeed.isEmpty()) {
            missingByNeed.put("executable_plan", new TaskPlan.MissingCapability(
                    "executable plan",
                    "Planner returned neither a valid step nor a missing-capability request",
                    "Review the goal and runtime capability catalog"));
        }

        return new TaskPlan(
                goal,
                steps,
                new ArrayList<>(missingByNeed.values()),
                text(root.path("clarification")));
    }

    private static List<String> strings(JsonNode node) {
        List<String> values = new ArrayList<>();
        for (JsonNode item : array(node)) {
            String value = text(item);
            if (!value.isBlank()) {
                values.add(value);
            }
        }
        return List.copyOf(values);
    }

    private static Iterable<JsonNode> array(JsonNode node) {
        if (node == null || !node.isArray()) {
            return List.of();
        }
        return node;
    }

    private static String text(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull()
                ? "" : node.asText("").trim();
    }
}
