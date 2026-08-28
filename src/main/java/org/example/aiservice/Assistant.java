package org.example.aiservice;

import dev.langchain4j.service.spring.AiService;
import reactor.core.publisher.Flux;

@AiService
public interface Assistant {
    String chat(String message);
    Flux<String> chatStream(String message);
}