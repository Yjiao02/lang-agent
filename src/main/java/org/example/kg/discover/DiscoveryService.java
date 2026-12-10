package org.example.kg.discover;

import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.store.KgStore;
import org.example.kg.store.KgStores;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Deterministic candidate generation over the chemistry graph.
 *
 * <p>Only three signals for now, all local and auditable:</p>
 * <ul>
 *   <li>EVIDENCE_GAP — a contribution whose paper has experiments but no
 *       SUPPORTED_BY link.</li>
 *   <li>UNIMPLEMENTED_CONCEPT — a concept with no IMPLEMENTS/GUIDES edge.</li>
 *   <li>UNSOLVED_PROBLEM — an ADDRESSED problem with no SOLVES edge.</li>
 * </ul>
 *
 * <p>Every candidate passes the same gates: resolvable endpoints, at least one
 * locatable quote, and a minimum paper-level denominator so the "gap" is not
 * just a tiny corpus artifact. Text is template-generated; the model never
 * writes candidate sentences.</p>
 */
@Service
public class DiscoveryService {

    private final KgStore chem;

    public DiscoveryService(KgStores stores) {
        this.chem = stores.chem();
    }

    public Map<String, Object> discover() {
        List<Map<String, Object>> groups = new ArrayList<>();
        groups.add(group("EVIDENCE_GAP", "证据缺口", evidenceGaps()));
        groups.add(group("UNIMPLEMENTED_CONCEPT", "概念未落地", unimplementedConcepts()));
        groups.add(group("UNSOLVED_PROBLEM", "问题无解法", unsolvedProblems()));

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("generatedAt", Instant.now().toString());
        view.put("groups", groups);
        return view;
    }

    private List<Map<String, Object>> evidenceGaps() {
        List<Map<String, Object>> items = new ArrayList<>();
        for (KgNode contribution : chem.nodesByLabel("Contribution")) {
            boolean supported = chem.edgesFrom(contribution.id()).stream()
                    .anyMatch(e -> e.type().equals("SUPPORTED_BY")
                            && e.toId().startsWith("Experiment|")
                            && chem.node(e.toId()).isPresent());
            if (supported) {
                continue;
            }
            String paperId = contribution.key().split("#")[0];
            Optional<KgNode> paperOpt = chem.node("Paper|" + paperId);
            if (paperOpt.isEmpty()) {
                continue;
            }
            KgNode paper = paperOpt.get();
            String paperType = String.valueOf(paper.props().getOrDefault("paperType", ""));
            if (paperType.equals("REVIEW") || paperType.equals("PERSPECTIVE")) {
                continue;
            }
            long experimentCount = chem.edgesFrom(paper.id()).stream()
                    .filter(e -> e.type().equals("REPORTS"))
                    .count();
            if (experimentCount < 3) {
                continue;
            }
            List<Map<String, Object>> evidence = evidenceOf(contribution.id());
            if (evidence.isEmpty()) {
                continue;
            }
            String localId = contribution.key().split("#")[1];
            Map<String, Object> item = item("EVIDENCE_GAP", contribution.id(),
                    "《" + title(paper) + "》的贡献 " + localId + "「"
                            + shortText(contribution.props().get("statement")) + "」没有关联到任何实验",
                    "这条主张应由哪些实验支撑？是抽取遗漏，还是确实没有实验依据？",
                    evidence,
                    List.of(paper.id(), contribution.id()));
            item.put("experimentCount", experimentCount);
            items.add(item);
        }
        items.sort(Comparator.comparingLong(m -> -((Number) m.get("experimentCount")).longValue()));
        return items;
    }

    private List<Map<String, Object>> unimplementedConcepts() {
        List<Map<String, Object>> items = new ArrayList<>();
        for (KgNode concept : chem.nodesByLabel("Concept")) {
            boolean implemented = chem.edgesTo(concept.id()).stream()
                    .anyMatch(e -> e.type().equals("IMPLEMENTS"))
                    || chem.edgesFrom(concept.id()).stream()
                    .anyMatch(e -> e.type().equals("GUIDES"))
                    || chem.edgesTo(concept.id()).stream()
                    .anyMatch(e -> e.type().equals("GUIDES"));
            if (implemented) {
                continue;
            }
            Optional<KgEdge> about = chem.edgesTo(concept.id()).stream()
                    .filter(e -> e.type().equals("ABOUT"))
                    .findFirst();
            if (about.isEmpty()) {
                continue;
            }
            String contributionId = about.get().fromId();
            List<Map<String, Object>> evidence = evidenceOf(contributionId);
            if (evidence.isEmpty()) {
                continue;
            }
            String paperId = contributionId.replace("Contribution|", "").split("#")[0];
            items.add(item("UNIMPLEMENTED_CONCEPT", concept.id(),
                    "概念「" + shortText(concept.props().get("name"))
                            + "」没有被任何方法实现或引用（IMPLEMENTS / GUIDES 均为 0）",
                    "这个概念是否被后续工作实现？若没有，能否设计一个最小实验来检验？",
                    evidence,
                    List.of(concept.id(), contributionId, "Paper|" + paperId)));
        }
        items.sort(Comparator.comparing(m -> String.valueOf(m.get("title"))));
        return items;
    }

    private List<Map<String, Object>> unsolvedProblems() {
        List<Map<String, Object>> items = new ArrayList<>();
        for (KgNode problem : chem.nodesByLabel("Problem")) {
            if (chem.edgesTo(problem.id()).stream()
                    .anyMatch(e -> e.type().equals("SOLVES"))) {
                continue;
            }
            if (!"ADDRESSED".equals(problem.props().get("status"))) {
                continue;
            }
            Object quote = problem.props().get("quote");
            if (quote == null || String.valueOf(quote).isBlank()) {
                continue;
            }
            List<Map<String, Object>> evidence = List.of(evidenceRow(
                    problem.props().get("page"),
                    problem.props().get("quote"),
                    problem.props().get("validated")));
            List<String> papers = chem.edgesTo(problem.id()).stream()
                    .filter(e -> e.type().equals("ADDRESSES"))
                    .map(KgEdge::fromId)
                    .toList();
            List<String> path = new ArrayList<>(List.of(problem.id()));
            path.addAll(papers.subList(0, Math.min(1, papers.size())));
            items.add(item("UNSOLVED_PROBLEM", problem.id(),
                    "问题「" + shortText(problem.props().get("name"))
                            + "」状态为 ADDRESSED，但图上没有关联到任何解法",
                    "哪篇论文的方法真正解决了它？是抽取遗漏，还是确实未解？",
                    evidence,
                    path));
        }
        items.sort(Comparator.comparing(m -> String.valueOf(m.get("title"))));
        return items;
    }

    private Map<String, Object> item(String type,
                                     String sourceId,
                                     String title,
                                     String question,
                                     List<Map<String, Object>> evidence,
                                     List<String> graphPath) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", type.toLowerCase() + ":" + Integer.toHexString(Math.abs(sourceId.hashCode())));
        item.put("type", type);
        item.put("title", title);
        item.put("question", question);
        item.put("evidence", evidence);
        item.put("graphPath", graphPath);
        return item;
    }

    private Map<String, Object> group(String type, String label, List<Map<String, Object>> items) {
        Map<String, Object> group = new LinkedHashMap<>();
        group.put("type", type);
        group.put("label", label);
        group.put("count", items.size());
        group.put("items", items);
        return group;
    }

    private List<Map<String, Object>> evidenceOf(String nodeId) {
        List<Map<String, Object>> evidence = new ArrayList<>();
        for (KgEdge edge : chem.edgesFrom(nodeId)) {
            if (!edge.type().equals("EVIDENCE")) {
                continue;
            }
            chem.node(edge.toId()).ifPresent(node -> evidence.add(evidenceRow(
                    node.props().get("page"),
                    node.props().get("quote"),
                    node.props().get("validated"))));
        }
        return evidence;
    }

    private Map<String, Object> evidenceRow(Object page, Object quote, Object validated) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("page", page);
        row.put("quote", quote);
        row.put("validated", validated);
        return row;
    }

    private String title(KgNode paper) {
        return shortText(paper.props().get("title"));
    }

    private String shortText(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value);
        return text.length() > 60 ? text.substring(0, 59) + "…" : text;
    }
}
