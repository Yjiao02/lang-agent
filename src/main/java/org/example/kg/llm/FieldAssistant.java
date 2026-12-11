package org.example.kg.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

public interface FieldAssistant {

    @SystemMessage(fromResource = "prompts/kg/field-ask.md")
    String chat(@UserMessage String contextAndQuestion);
}
