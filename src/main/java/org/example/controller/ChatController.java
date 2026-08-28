package org.example.controller;

import dev.langchain4j.model.chat.ChatModel;
import org.example.aiservice.Assistant;
import org.example.agent.AgentAssistant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import static org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE;

/**
 * Single HTTP entry point for all chat capabilities.
 *
 * <p>Combines the former ChatModelController ({@code /model}),
 * AssistantController ({@code /assistant}, {@code /streamingAssistant})
 * and AgentController ({@code /agent}, {@code /agent/stream}). Endpoint
 * paths and semantics are unchanged.</p>
 */
@RestController
public class ChatController {

    private final ChatModel chatModel;
    private final Assistant assistant;
    private final AgentAssistant agent;

    public ChatController(ChatModel chatModel, Assistant assistant,
                          AgentAssistant agent) {
        this.chatModel = chatModel;
        this.assistant = assistant;
        this.agent = agent;
    }

    // Low-level ChatModel chat (stateless, no memory, no tools).
    @GetMapping("/model")
    public String model(@RequestParam(value = "message", defaultValue = "Hello") String message) {
        return chatModel.chat(message);
    }

    // High-level AiService chat (stateless).
    @GetMapping("/assistant")
    public String assistantChat(@RequestParam(value = "message", defaultValue = "What's the current time?") String message) {
        return assistant.chat(message);
    }

    // High-level AiService streaming (stateless).
    @GetMapping(value = "/streamingAssistant", produces = TEXT_EVENT_STREAM_VALUE)
    public Flux<String> AssistantChat(
            @RequestParam(value = "message", defaultValue = "What's the current time?") String message) {
        return assistant.chatStream(message);
    }

    // Main agent: per-session memory + tools.
    @GetMapping("/agent")
    public String agentChat(
            @RequestParam(value = "sessionId", defaultValue = "default") String sessionId,
            @RequestParam("message") String message) {
        return agent.chat(sessionId, message);
    }

    // Main agent streaming (SSE): per-session memory + tools.
    @GetMapping(value = "/agent/stream", produces = TEXT_EVENT_STREAM_VALUE)
    public Flux<String> agentStream(
            @RequestParam(value = "sessionId", defaultValue = "default") String sessionId,
            @RequestParam("message") String message) {
        return agent.chatStream(sessionId, message);
    }
}
