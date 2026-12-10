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
        java.util.Set<String> usedConcepts = new java.util.LinkedHashSet<>();
        List<Map<String, Object>> familyGaps = familyMechanismGaps(usedConcepts);
        List<Map<String, Object>> computationalOnly = computationalOnlyClaims(usedConcepts);

        List<Map<String, Object>> groups = new ArrayList<>();
        groups.add(group("FAMILY_MECHANISM_GAP", "领域观察 · 反应族机理缺口", familyGaps));
        groups.add(group("COMPUTATIONAL_ONLY_CLAIM", "领域观察 · 只有计算证据的主张", computationalOnly));
        groups.add(group("EVIDENCE_GAP", "论文内 · 证据缺口", evidenceGaps()));
        groups.add(group("UNIMPLEMENTED_CONCEPT", "论文内 · 概念未落地", unimplementedConcepts()));
        groups.add(group("UNSOLVED_PROBLEM", "论文内 · 问题无解法", unsolvedProblems()));

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("generatedAt", Instant.now().toString());
        view.put("groups", groups);
        return view;
    }

    /**
     * Family-level view: a reaction family with more than one paper (or ten
     * experiments) whose mechanistic concept has technique evidence but no
     * experiment link. This is the smallest unit that reads like a research
     * direction rather than an audit item.
     */
    private List<Map<String, Object>> familyMechanismGaps(java.util.Set<String> usedConcepts) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (KgNode family : chem.nodesByLabel("ReactionType")) {
            if (!Boolean.TRUE.equals(family.props().get("family"))) {
                continue;
            }
            List<String> typeIds = new ArrayList<>();
            typeIds.add(family.id());
            for (KgEdge edge : chem.edgesTo(family.id())) {
                if (edge.type().equals("SPECIALIZES")) {
                    typeIds.add(edge.fromId());
                }
            }
            java.util.Set<String> experiments = new java.util.LinkedHashSet<>();
            for (String typeId : typeIds) {
                for (KgEdge edge : chem.edgesTo(typeId)) {
                    if (edge.type().equals("HAS_TYPE") && edge.fromId().startsWith("Experiment|")) {
                        experiments.add(edge.fromId());
                    }
                }
            }
            java.util.Set<String> papers = new java.util.LinkedHashSet<>();
            experiments.forEach(id -> papers.add(id.replace("Experiment|", "").split("#")[0]));
            if (papers.size() < 2 && experiments.size() < 10) {
                continue;
            }

            java.util.Set<String> concepts = new java.util.LinkedHashSet<>();
            for (String typeId : typeIds) {
                for (KgEdge edge : chem.edgesTo(typeId)) {
                    if (edge.type().equals("EXPLAINS")) {
                        concepts.add(edge.fromId());
                    }
                }
            }
            for (String conceptId : concepts) {
                Optional<KgNode> conceptOpt = chem.node(conceptId);
                if (conceptOpt.isEmpty()) {
                    continue;
                }
                KgNode concept = conceptOpt.get();
                long experimentLinks = chem.edgesFrom(conceptId).stream()
                        .filter(e -> e.type().equals("SUPPORTED_BY")
                                && e.toId().startsWith("Experiment|"))
                        .count();
                long techniqueLinks = chem.edgesFrom(conceptId).stream()
                        .filter(e -> e.type().equals("SUPPORTED_BY")
                                && e.toId().startsWith("Technique|"))
                        .count();
                if (experimentLinks > 0 || techniqueLinks == 0) {
                    continue;
                }
                List<Map<String, Object>> evidence = conceptEvidence(conceptId);
                if (evidence.isEmpty()) {
                    continue;
                }
                usedConcepts.add(conceptId);
                Map<String, Object> item = item("FAMILY_MECHANISM_GAP", family.id() + "|" + conceptId,
                        "「" + shortText(family.props().get("name")) + "」（" + papers.size()
                                + " 篇论文 / " + experiments.size() + " 条实验）的机理概念「"
                                + shortText(concept.props().get("name")) + "」只有 " + techniqueLinks
                                + " 条技术证据，没有关联实验",
                        "该族的选择性或机理主张，能否用一个区分性实验直接检验？",
                        evidence,
                        List.of(family.id(), conceptId));
                item.put("papers", papers.size());
                item.put("experiments", experiments.size());
                item.put("techniqueLinks", techniqueLinks);
                items.add(item);
            }
        }
        items.sort(Comparator.comparingLong(m -> -((Number) m.get("experiments")).longValue()));
        return items;
    }

    /**
     * Concept-level aggregate with a field denominator: how many concepts in
     * the whole graph rest only on computational evidence.
     */
    private List<Map<String, Object>> computationalOnlyClaims(java.util.Set<String> usedConcepts) {
        List<KgNode> concepts = chem.nodesByLabel("Concept");
        List<KgNode> computationalOnly = new ArrayList<>();
        for (KgNode concept : concepts) {
            if (usedConcepts.contains(concept.id())) {
                continue;
            }
            long experimentLinks = chem.edgesFrom(concept.id()).stream()
                    .filter(e -> e.type().equals("SUPPORTED_BY") && e.toId().startsWith("Experiment|"))
                    .count();
            if (experimentLinks > 0) {
                continue;
            }
            boolean computational = chem.edgesFrom(concept.id()).stream()
                    .filter(e -> e.type().equals("SUPPORTED_BY") && e.toId().startsWith("Technique|"))
                    .map(e -> chem.node(e.toId()))
                    .flatMap(Optional::stream)
                    .anyMatch(n -> "COMPUTATIONAL".equals(n.props().get("category")));
            if (computational) {
                computationalOnly.add(concept);
            }
        }

        List<Map<String, Object>> items = new ArrayList<>();
        for (KgNode concept : computationalOnly) {
            List<Map<String, Object>> evidence = conceptEvidence(concept.id());
            if (evidence.isEmpty()) {
                continue;
            }
            items.add(item("COMPUTATIONAL_ONLY_CLAIM", concept.id(),
                    "概念「" + shortText(concept.props().get("name"))
                            + "」只有计算证据、没有实验支撑（全图 " + computationalOnly.size()
                            + "/" + concepts.size() + " 个概念属于此类）",
                    "哪个实验能证伪这个计算结论？如果拿不到，这个主张的可信度应如何标注？",
                    evidence,
                    List.of(concept.id())));
        }
        items.sort(Comparator.comparing(m -> String.valueOf(m.get("title"))));
        return items;
    }

    private List<Map<String, Object>> conceptEvidence(String conceptId) {
        Optional<String> contribution = chem.edgesTo(conceptId).stream()
                .filter(e -> e.type().equals("ABOUT"))
                .map(KgEdge::fromId)
                .findFirst();
        return contribution.map(this::evidenceOf).orElse(List.of());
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
