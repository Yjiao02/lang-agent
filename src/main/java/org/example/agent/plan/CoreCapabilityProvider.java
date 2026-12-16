package org.example.agent.plan;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Describes the built-in tool packs. New data sources should be added as
 * separate {@link CapabilityProvider} plugins rather than taught to the planner
 * as hardcoded workflow steps.
 */
@Component
public class CoreCapabilityProvider implements CapabilityProvider {

    @Override
    public List<Capability> capabilities() {
        return List.of(
                new Capability(
                        "literature.identify_search_queries",
                        "Research field query planning",
                        "LITERATURE_SEARCH",
                        "Turn a natural-language research field into reproducible search queries and create a field session.",
                        List.of("findResearchField"),
                        List.of("field", "maxPapers", "yearFrom"),
                        List.of("fieldSessionId", "candidateQueries"),
                        "LLM",
                        false,
                        true,
                        "Uses the configured chat model; no external database login required."),
                new Capability(
                        "literature.search_and_build_topic_graph",
                        "Search literature and build a topic graph",
                        "LITERATURE_SEARCH",
                        "Search articles for an identified query, store metadata and abstracts, and construct the topic knowledge graph.",
                        List.of("buildFieldKnowledgeGraph"),
                        List.of("fieldSessionId", "query"),
                        List.of("paperMetadata", "abstracts", "citationGraph", "topicGraph", "graphUrl"),
                        "PUBLIC_API_AND_LOCAL_GRAPH",
                        true,
                        true,
                        "Current implementation searches OpenAlex and writes the local graph; other source providers can be registered."),
                new Capability(
                        "literature.answer_from_collected_articles",
                        "Answer from collected articles",
                        "LITERATURE_QA",
                        "Retrieve relevant collected articles and answer a question with [A1]-style citations.",
                        List.of("answerFromFieldArticles"),
                        List.of("fieldSessionId", "question"),
                        List.of("groundedAnswer", "sources"),
                        "LOCAL_CORPUS_AND_LLM",
                        false,
                        true,
                        "Requires a ready field session; uses abstracts and extracted full-text evidence."),
                new Capability(
                        "knowledge_graph.read_local",
                        "Query local knowledge graphs",
                        "KNOWLEDGE_GRAPH",
                        "Read-only queries for papers, authors, venues, compounds, reaction types, experiments, and evidence.",
                        List.of(
                                "kgStats", "searchPapers", "biblioPaper", "papersByAuthor",
                                "papersByVenue", "paperDetail", "findCompound",
                                "reactionTypeSummary", "experimentEvidence"),
                        List.of("question", "paperId", "entityName"),
                        List.of("graphRecords", "experimentData", "evidenceQuotes"),
                        "LOCAL_DATA",
                        false,
                        true,
                        "Reads the local biblio and chemistry graph stores."),
                new Capability(
                        "utility.clock",
                        "Current date and time",
                        "UTILITY",
                        "Read the current local date and time.",
                        List.of("getCurrentTime"),
                        List.of(),
                        List.of("timestamp"),
                        "LOCAL",
                        false,
                        true,
                        ""),
                new Capability(
                        "utility.calculate",
                        "Arithmetic calculation",
                        "UTILITY",
                        "Perform basic arithmetic with two numbers and an operator.",
                        List.of("calculate"),
                        List.of("a", "operator", "b"),
                        List.of("result"),
                        "LOCAL",
                        false,
                        true,
                        ""),
                new Capability(
                        "writing.delegate",
                        "Writing and polishing",
                        "WRITING",
                        "Delegate drafting, rewriting, or polishing of already-collected material to the writer sub-agent.",
                        List.of("subagent"),
                        List.of("name=writer", "task"),
                        List.of("draft"),
                        "LLM",
                        false,
                        true,
                        "Use only for writing, not as a substitute for research tools."));
    }
}
