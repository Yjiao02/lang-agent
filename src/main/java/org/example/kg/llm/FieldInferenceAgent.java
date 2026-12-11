package org.example.kg.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

public interface FieldInferenceAgent {

    @SystemMessage(fromResource = "prompts/kg/field-infer.md")
    String chat(@UserMessage String input);
}
