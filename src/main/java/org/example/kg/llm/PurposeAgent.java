package org.example.kg.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

public interface PurposeAgent {

    @SystemMessage(fromResource = "prompts/kg/purpose.md")
    String chat(@UserMessage String paperText);
}
