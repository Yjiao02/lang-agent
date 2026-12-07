package org.example.kg.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

public interface ExperimentAgent {

    @SystemMessage(fromResource = "prompts/kg/experiments.md")
    String chat(@UserMessage String paperText);
}
