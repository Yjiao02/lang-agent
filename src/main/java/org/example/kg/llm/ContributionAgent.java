package org.example.kg.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

public interface ContributionAgent {

    @SystemMessage(fromResource = "prompts/kg/contributions.md")
    String chat(@UserMessage String paperText);
}
