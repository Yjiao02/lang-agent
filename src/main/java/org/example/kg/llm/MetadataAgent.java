package org.example.kg.llm;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

public interface MetadataAgent {

    @SystemMessage(fromResource = "prompts/kg/metadata.md")
    String chat(@UserMessage String paperText);
}
