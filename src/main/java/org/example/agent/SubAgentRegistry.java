package org.example.agent;

import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class SubAgentRegistry {
    /**
     * 子智能体统一契约：memoryId 由父会话派生，实现会话级隔离
     */
    interface DelegateAgent{
        @SystemMessage("""
                你是一个执行单一任务的子智能体，只完成委派给你的任务，不要解释流程，直接给出任务结果，输出使用中文
                """
        )
        String chat(@MemoryId String memoryId, @UserMessage String message);
    }

    private final ChatModel chatModel;
    private final ChatMemoryProvider chatMemoryProvider;
    private final Map<String, DelegateAgent> agents = new ConcurrentHashMap<>();

    public SubAgentRegistry(ChatModel chatModel, ChatMemoryProvider chatMemoryProvider){
        this.chatModel = chatModel;
        this.chatMemoryProvider = chatMemoryProvider;
    }

    @PostConstruct
    void init(){
        register("research", "you are a research assistant..."/*view resources/prompts/subagent/research.md*/);
        register("writer", "you are a professional writing assistant..."/*view resources/prompts/subagent/writer.md*/);
        //phase 3: use knowledge search tool: .tools(newKnowledgeSearchTool(...))
    }
    private void register(String name, String systemPrompt){
        DelegateAgent agent = AiServices.builder(DelegateAgent.class)
                .chatModel(chatModel)
                .chatMemoryProvider(chatMemoryProvider)
                .systemMessage(systemPrompt)
                .build();
        agents.put(name, agent);
    }

    public String delegate(String parentSessionId, String name, String task){
        DelegateAgent agent = agents.get(name);
        if (agent == null){
            return "unknown subagent：" + name + "(usable：" + agents.keySet() + ")";
        }
        //subagent memory key = "sub:" + subagent name + ":" + main session -- seperate with main session
        return agent.chat("sub:" + name + ":" + parentSessionId, task);
    }

}
