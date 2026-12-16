package org.example.agent;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.spring.AiService;
import dev.langchain4j.service.spring.AiServiceWiringMode;
import reactor.core.publisher.Flux;

/**
 * Dedicated field-research agent: article search, topic graph construction,
 * and article-grounded Q&A through {@link FieldResearchTools}.
 */
@AiService(
        wiringMode = AiServiceWiringMode.EXPLICIT,
        chatModel = "openAiChatModel",
        streamingChatModel = "openAiStreamingChatModel",
        tools = {"planningTools", "agentTools", "kgTools", "fieldResearchTools",
                "scienceDatabaseTools", "literatureDiscoveryTools"},
        chatMemoryProvider = "chatMemoryProvider")
public interface FieldResearchAssistant {

    @SystemMessage(fromResource = "prompts/field-agent.md")
    String chat(@MemoryId String sessionId, @UserMessage String message);

    @SystemMessage(fromResource = "prompts/field-agent.md")
    Flux<String> chatStream(@MemoryId String sessionId, @UserMessage String message);
}
