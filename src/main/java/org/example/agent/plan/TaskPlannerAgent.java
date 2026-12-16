package org.example.agent.plan;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;

@AiService(
        wiringMode = AiServiceWiringMode.EXPLICIT,
        chatModel = "openAiChatModel")
public interface TaskPlannerAgent {

    @SystemMessage(fromResource = "prompts/agent-planner.md")
    String plan(@UserMessage String goalAndCatalog);
}
