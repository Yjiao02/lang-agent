package org.example.kg.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

public interface KgAssistant {

    @SystemMessage(fromResource = "prompts/kg/ask.md")
    String chat(@UserMessage String question);
}
