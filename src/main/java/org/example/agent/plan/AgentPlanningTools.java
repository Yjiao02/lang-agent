package org.example.agent.plan;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

/**
 * Meta-tools that let the main agent inspect its capabilities and create an
 * explicit plan before executing a complex goal.
 */
@Component("planningTools")
public class AgentPlanningTools {

    private final CapabilityRegistry registry;
    private final TaskPlannerService planner;

    public AgentPlanningTools(CapabilityRegistry registry, TaskPlannerService planner) {
        this.registry = registry;
        this.planner = planner;
    }

    @Tool(name = "listCapabilities", value = {
            "List all registered agent capabilities, their concrete tools, access requirements,",
            "side effects, and current availability."
    })
    public String listCapabilities() {
        return registry.catalogText();
    }

    @Tool(name = "createTaskPlan", value = {
            "Decompose a user goal into dependent subtasks and select the best capabilities/tools",
            "from the runtime catalog. Surfaces missing capabilities instead of inventing tools.",
            "Call this before multi-step or open-ended tasks, then execute the plan with the listed tools."
    })
    public String createTaskPlan(
            @P("The user's original goal with all known constraints") String goal) {
        try {
            return planner.render(planner.plan(goal));
        } catch (Exception e) {
            return "Planning failed: " + e.getClass().getSimpleName() + ": " + e.getMessage()
                    + "\nFallback: call listCapabilities, choose only available tools, and state any missing access.";
        }
    }
}
