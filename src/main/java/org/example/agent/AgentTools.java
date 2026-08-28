package org.example.agent;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolMemoryId;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

//tool + subagent delegate
@Component("agentTools")
public class AgentTools {
    private final SubAgentRegistry subAgentRegistry;

    public AgentTools(SubAgentRegistry subAgentRegistry){
        this.subAgentRegistry = subAgentRegistry;
    }

    @Tool("get date and time")
    public String getCurrentTime(){
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
    }

    @Tool("calcuate wo nums ")
    public String calculate(
            @P("the first num") double a,
            @P("seperator：+ - * /") String operator,
            @P("the second num") double b) {
        return switch (operator) {
            case "+" -> String.valueOf(a + b);
            case "-" -> String.valueOf(a - b);
            case "*" -> String.valueOf(a * b);
            case "/" -> b == 0 ? "the divisor cannot be 0" : String.valueOf(a / b);
            default -> "unsupported seperator：" + operator;
        };
    }

    @Tool(
            name = "subagent",
            value = {"Delegate independent sub-tasks to the designated sub-agent for processing",
                    "Available sub-agents: research(research and data organization), writer(writing and polishing)"}
    )
    public String delegateToSubAgent(
            @ToolMemoryId Object sessionId,
            @P("The name of the sub-agent can only be research or writer") String name,
            @P("The description of the task to be delegated should be complete and specific") String task
    ){return subAgentRegistry.delegate((String) sessionId, name, task);}


}
