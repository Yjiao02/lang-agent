package org.example.controller;

import org.example.AiService.Assistant;
import org.example.AiService.StreamingAssistant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import static org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE;

/*
This is an example of using an {@link AiService}, a high-lvel LangChain4j API.
 */

@RestController
public class AssistantController {
    private final Assistant assistant;
    private final StreamingAssistant streamingAssistant;

    // 构造函数
    public AssistantController(Assistant assistant, StreamingAssistant streamingAssistant) {
        this.assistant = assistant;
        this.streamingAssistant = streamingAssistant;
    }

    // @RequestParam: 获取查询参数 ?message=xxx
    @GetMapping("/assistant")
    public String assistant(@RequestParam(value = "message", defaultValue = "What's the current time?") String message) {
        return assistant.chat(message);
    }

    // TEXT_EVENT_STREAM_VALUE: 等同于 "text/event-stream"
    @GetMapping(value = "/streamingAssistant", produces = TEXT_EVENT_STREAM_VALUE)
    public Flux<String> streamingAssistant(
            @RequestParam(value="message", defaultValue = "What's the current time?") String message) {
        return streamingAssistant.chat(message);
    }
}
