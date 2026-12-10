package org.example.kg.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

public interface InsightAgent {

    @SystemMessage(fromResource = "prompts/kg/insights.md")
    String chat(@UserMessage String paperText);
}
