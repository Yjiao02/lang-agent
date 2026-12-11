package org.example.kg.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.AiServices;
import org.example.kg.llm.ContributionAgent;
import org.example.kg.llm.ExperimentAgent;
import org.example.kg.llm.FieldAssistant;
import org.example.kg.llm.FieldInferenceAgent;
import org.example.kg.llm.InsightAgent;
import org.example.kg.llm.JsonExtractor;
import org.example.kg.llm.KgAssistant;
import org.example.kg.llm.LlmExtractionClient;
import org.example.kg.llm.MetadataAgent;
import org.example.kg.llm.PurposeAgent;
import org.example.kg.parse.PdfPageLoader;
import org.example.kg.pipeline.BiblioAssembler;
import org.example.kg.pipeline.ChemAssembler;
import org.example.kg.pipeline.ReactionTypeNormalizer;
import org.example.kg.store.JsonFileKgStore;
import org.example.kg.store.KgStores;
import org.example.kg.tool.KgTools;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;

@Configuration
@EnableConfigurationProperties(KgProperties.class)
public class KgConfiguration {

    @Bean
    PdfPageLoader pdfPageLoader() {
        return new PdfPageLoader();
    }

    @Bean
    JsonExtractor jsonExtractor(ObjectMapper objectMapper) {
        return new JsonExtractor(objectMapper);
    }

    /**
     * Two independent graphs sharing only paperId. The bibliographic graph is
     * written before any chemistry LLM call, so a chemistry failure (timeout,
     * junk JSON) never loses the paper's metadata.
     */
    @Bean
    KgStores kgStores(KgProperties props) {
        return new KgStores(
                new JsonFileKgStore(Path.of(props.biblioStorePath())),
                new JsonFileKgStore(Path.of(props.chemStorePath())));
    }

    @Bean
    BiblioAssembler biblioAssembler() {
        return new BiblioAssembler();
    }

    @Bean
    ReactionTypeNormalizer reactionTypeNormalizer() {
        return new ReactionTypeNormalizer();
    }

    @Bean
    ChemAssembler chemAssembler(ReactionTypeNormalizer reactionTypeNormalizer) {
        return new ChemAssembler(reactionTypeNormalizer);
    }

    @Bean
    MetadataAgent metadataAgent(ChatModel chatModel) {
        return AiServices.builder(MetadataAgent.class).chatModel(chatModel).build();
    }

    @Bean
    PurposeAgent purposeAgent(ChatModel chatModel) {
        return AiServices.builder(PurposeAgent.class).chatModel(chatModel).build();
    }

    @Bean
    ExperimentAgent experimentAgent(ChatModel chatModel) {
        return AiServices.builder(ExperimentAgent.class).chatModel(chatModel).build();
    }

    @Bean
    ContributionAgent contributionAgent(ChatModel chatModel) {
        return AiServices.builder(ContributionAgent.class).chatModel(chatModel).build();
    }

    @Bean
    InsightAgent insightAgent(ChatModel chatModel) {
        return AiServices.builder(InsightAgent.class).chatModel(chatModel).build();
    }

    @Bean
    LlmExtractionClient llmExtractionClient(MetadataAgent metadataAgent,
                                            PurposeAgent purposeAgent,
                                            ExperimentAgent experimentAgent,
                                            ContributionAgent contributionAgent,
                                            InsightAgent insightAgent,
                                            JsonExtractor jsonExtractor,
                                            KgProperties props) {
        return new LlmExtractionClient(metadataAgent, purposeAgent, experimentAgent,
                contributionAgent, insightAgent, jsonExtractor, props, props.maxPages());
    }

    @Bean
    FieldInferenceAgent fieldInferenceAgent(ChatModel chatModel) {
        return AiServices.builder(FieldInferenceAgent.class).chatModel(chatModel).build();
    }

    @Bean
    FieldAssistant fieldAssistant(ChatModel chatModel) {
        return AiServices.builder(FieldAssistant.class).chatModel(chatModel).build();
    }

    @Bean
    KgAssistant kgAssistant(ChatModel chatModel, KgTools kgTools) {
        return AiServices.builder(KgAssistant.class)
                .chatModel(chatModel)
                .tools(kgTools)
                .build();
    }
}
