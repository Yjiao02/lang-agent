package org.example.agent;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolMemoryId;
import org.example.kg.field.FieldCandidate;
import org.example.kg.field.FieldSession;
import org.example.kg.field.FieldSessionService;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pluggable LangChain4j tools for field-oriented literature research:
 *
 * <ol>
 *   <li>turn a field description into reproducible search queries;</li>
 *   <li>search OpenAlex and build the session knowledge graph;</li>
 *   <li>retrieve relevant article context and answer with citations.</li>
 * </ol>
 *
 * <p>These are capabilities selected by the goal planner when appropriate,
 * not a hardcoded workflow that every user request must follow.</p>
 *
 * <p>The latest field session is remembered per agent memory/session id, so
 * follow-up questions can omit the fieldSessionId.</p>
 */
@Component("fieldResearchTools")
public class FieldResearchTools {

    private final FieldSessionService sessions;
    private final Map<String, String> latestSessionByMemory = new ConcurrentHashMap<>();

    public FieldResearchTools(FieldSessionService sessions) {
        this.sessions = sessions;
    }

    @Tool(name = "findResearchField", value = {
            "Capability: turn a user-specified research field into a field session and one or",
            "more reproducible OpenAlex search queries. Returns fieldSessionId and candidates.",
            "Use only when goal decomposition requires field/query discovery."
    })
    public String findResearchField(
            @ToolMemoryId Object memoryId,
            @P("Research field in natural language") String field,
            @P("Maximum number of articles to collect, 1-500; use 100 if unsure") int maxPapers,
            @P("Optional starting publication year; use 0 for no year limit") int yearFrom) {
        if (field == null || field.isBlank()) {
            return "field is required";
        }
        int limit = Math.min(Math.max(maxPapers, 1), 500);
        Integer from = yearFrom > 0 ? yearFrom : null;
        FieldSession session = sessions.fromTopic(field.trim(), limit, from);
        latestSessionByMemory.put(memoryKey(memoryId), session.id());

        StringBuilder out = new StringBuilder();
        out.append("fieldSessionId=").append(session.id()).append("\n")
                .append("field=").append(session.seedTitle()).append("\n")
                .append("status=").append(session.status()).append("\n")
                .append("maxPapers=").append(limit).append("\n")
                .append("yearFrom=").append(from == null ? "any" : from).append("\n")
                .append("candidates:\n");
        int index = 1;
        for (FieldCandidate candidate : session.candidates()) {
            out.append(index++).append(". label=").append(candidate.label())
                    .append(" | confidence=").append(String.format("%.2f", candidate.confidence()))
                    .append(" | query=").append(candidate.query())
                    .append(" | rationale=").append(candidate.rationale()).append("\n");
        }
        return out.toString().trim();
    }

    @Tool(name = "buildFieldKnowledgeGraph", value = {
            "Capability: search OpenAlex for relevant articles and construct the topic knowledge graph.",
            "Stores paper metadata and abstracts, authors, venues, citation edges, a Topic hub, and",
            "available full-text chemistry entities. If query is blank, uses the highest-confidence",
            "candidate. Returns build stats and the graph viewer URL."
    })
    public String buildFieldKnowledgeGraph(
            @ToolMemoryId Object memoryId,
            @P("fieldSessionId from findResearchField; blank uses the latest session for this chat") String fieldSessionId,
            @P("Search query to use; blank selects the highest-confidence candidate") String query) {
        FieldSession session = resolve(memoryId, fieldSessionId);
        if (session == null) {
            return "No field session found. Call findResearchField first.";
        }
        String selectedQuery = query == null ? "" : query.trim();
        if (selectedQuery.isBlank()) {
            selectedQuery = bestQuery(session);
        }
        if (selectedQuery.isBlank()) {
            return "No usable search query. Regenerate field candidates or provide an explicit query.";
        }

        FieldSession built = sessions.confirm(session.id(), selectedQuery);
        latestSessionByMemory.put(memoryKey(memoryId), built.id());
        if (built.status() != FieldSession.Status.READY) {
            return "fieldSessionId=" + built.id()
                    + "\nstatus=" + built.status()
                    + "\nerror=" + (built.error() == null ? "unknown build failure" : built.error());
        }

        Map<String, Object> graph = sessions.graph(built.id());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> nodes =
                (List<Map<String, Object>>) graph.getOrDefault("nodes", List.of());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> edges =
                (List<Map<String, Object>>) graph.getOrDefault("edges", List.of());
        long citationEdges = edges.stream()
                .filter(e -> "CITES".equals(e.get("type")))
                .count();

        StringBuilder out = new StringBuilder();
        out.append("fieldSessionId=").append(built.id()).append("\n")
                .append("status=").append(built.status()).append("\n")
                .append("query=").append(built.confirmedQuery()).append("\n")
                .append("summary=").append(built.summary()).append("\n")
                .append("graphNodes=").append(nodes.size()).append("\n")
                .append("graphEdges=").append(edges.size()).append("\n")
                .append("citationEdges=").append(citationEdges).append("\n")
                .append("graphUrl=/field-graph.html?session=").append(built.id()).append("\n")
                .append("representativePapers:\n");
        List<Map<String, Object>> top = built.papers().stream()
                .sorted(Comparator.comparingInt(p -> -intValue(p.get("citedBy"))))
                .limit(5)
                .toList();
        for (Map<String, Object> paper : top) {
            out.append("- ").append(text(paper.get("title")))
                    .append(" | ").append(text(paper.getOrDefault("year", "?")))
                    .append(" | ").append(text(paper.getOrDefault("venue", "?")))
                    .append(" | ").append(text(paper.getOrDefault("doi", paper.get("paperId"))))
                    .append("\n");
        }
        return out.toString().trim();
    }

    @Tool(name = "answerFromFieldArticles", value = {
            "Capability: answer a question using only the collected articles for a ready field session.",
            "Selects the most relevant abstracts and extracted full-text evidence, then returns a",
            "grounded answer with [A1]-style sources. Always use this tool for literature Q&A."
    })
    public String answerFromFieldArticles(
            @ToolMemoryId Object memoryId,
            @P("fieldSessionId from a previous step; blank uses the latest session for this chat") String fieldSessionId,
            @P("Question to answer from the collected articles") String question) {
        FieldSession session = resolve(memoryId, fieldSessionId);
        if (session == null) {
            return "No field session found. Build a field knowledge graph first.";
        }
        if (session.status() != FieldSession.Status.READY) {
            return "Field session is not ready (status=" + session.status()
                    + "). Call buildFieldKnowledgeGraph first.";
        }
        if (question == null || question.isBlank()) {
            return "question is required";
        }
        sessions.find(session.id()).ifPresent(s -> latestSessionByMemory.put(memoryKey(memoryId), s.id()));
        FieldSessionService.FieldAnswer answer = sessions.answer(session.id(), question.trim());
        StringBuilder out = new StringBuilder(answer.answer());
        if (!answer.sources().isEmpty()) {
            out.append("\n\nSources:\n");
            for (Map<String, Object> source : answer.sources()) {
                out.append("- ").append(text(source.get("ref"))).append(" ")
                        .append(text(source.get("title")))
                        .append(" | ").append(text(source.getOrDefault("year", "?")))
                        .append(" | ").append(text(source.getOrDefault("venue", "?")))
                        .append(" | DOI: ").append(text(source.getOrDefault("doi", "unavailable")))
                        .append(" | paperId: ").append(text(source.get("paperId")))
                        .append("\n");
            }
        }
        return out.toString().trim();
    }

    private FieldSession resolve(Object memoryId, String requestedSessionId) {
        String sessionId = requestedSessionId == null ? "" : requestedSessionId.trim();
        if (sessionId.isBlank()) {
            sessionId = latestSessionByMemory.getOrDefault(memoryKey(memoryId), "");
        }
        if (sessionId.isBlank()) {
            return null;
        }
        FieldSession session = sessions.find(sessionId).orElse(null);
        if (session != null) {
            latestSessionByMemory.put(memoryKey(memoryId), session.id());
        }
        return session;
    }

    private static String bestQuery(FieldSession session) {
        return session.candidates().stream()
                .filter(c -> c.query() != null && !c.query().isBlank())
                .max(Comparator.comparingDouble(FieldCandidate::confidence))
                .map(FieldCandidate::query)
                .orElse(session.seedTitle());
    }

    private static String memoryKey(Object memoryId) {
        if (memoryId == null) {
            return "default";
        }
        String value = String.valueOf(memoryId);
        return value.isBlank() ? "default" : value;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static int intValue(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }
}
