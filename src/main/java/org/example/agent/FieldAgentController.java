package org.example.agent;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import static org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE;

/**
 * Dedicated HTTP entry point for the three-role field-research agent.
 */
@RestController
public class FieldAgentController {

    private final FieldResearchAssistant agent;

    public FieldAgentController(FieldResearchAssistant agent) {
        this.agent = agent;
    }

    @GetMapping("/agent/field")
    public String chat(
            @RequestParam(value = "sessionId", defaultValue = "field-default") String sessionId,
            @RequestParam("message") String message) {
        return agent.chat(sessionId, message);
    }

    @GetMapping(value = "/agent/field/stream", produces = TEXT_EVENT_STREAM_VALUE)
    public Flux<String> stream(
            @RequestParam(value = "sessionId", defaultValue = "field-default") String sessionId,
            @RequestParam("message") String message) {
        return agent.chatStream(sessionId, message);
    }
}
