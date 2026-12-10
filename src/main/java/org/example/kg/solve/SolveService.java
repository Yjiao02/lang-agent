package org.example.kg.solve;

import org.example.kg.external.LiteratureSearch;
import org.example.kg.external.LiteratureWork;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.pipeline.NameNormalizer;
import org.example.kg.store.KgStore;
import org.example.kg.store.KgStores;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Evidence-backed solution proposals for a concrete chemistry question.
 *
 * <p>Two sources, deliberately kept apart:</p>
 * <ul>
 *   <li><b>Local</b>: experiments in the chemistry graph, aggregated by
 *       condition signature. These carry page-level evidence.</li>
 *   <li><b>External</b>: OpenAlex works, abstract-level only. They are listed
 *       as candidates to read, never turned into procedures.</li>
 * </ul>
 *
 * <p>The synthesis is template-based. Anything beyond the two sources goes into
 * the {@code inference} list, which the caller must treat as unverified.</p>
 */
@Service
public class SolveService {

    private static final int MAX_LOCAL_OPTIONS = 3;
    private static final int MAX_EXTERNAL_PER_SOURCE = 6;
    private static final int MAX_EXTERNAL_TOTAL = 10;

    private final KgStore chem;
    private final List<LiteratureSearch> sources;

    public SolveService(KgStores stores, List<LiteratureSearch> sources) {
        this.chem = stores.chem();
        this.sources = sources.stream()
                .sorted(Comparator.comparingInt(LiteratureSearch::order))
                .toList();
    }

    public Map<String, Object> solve(String question) {
        List<KgNode> matched = matchNodes(question);
        List<Map<String, Object>> options = localOptions(matched);
        String query = searchQuery(question, matched);
        List<LiteratureWork> works = collectExternal(query);

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("question", question);
        view.put("searchQuery", query);
        view.put("matched", matched.stream().map(node -> Map.of(
                "label", node.label(),
                "name", String.valueOf(node.props().getOrDefault("name", "")),
                "key", node.key())).toList());
        view.put("options", options);
        view.put("external", works.stream().map(this::workView).toList());
        view.put("inference", inference(options, works));
        view.put("limitations", limitations(options, works));
        return view;
    }

    // ---------- local evidence ----------

    private List<Map<String, Object>> localOptions(List<KgNode> matched) {
        List<Map<String, Object>> options = new ArrayList<>();
        Set<String> usedExperiments = new LinkedHashSet<>();
        for (KgNode node : matched) {
            if (options.size() >= MAX_LOCAL_OPTIONS) {
                break;
            }
            if (!node.label().equals("ReactionType")) {
                continue;
            }
            Map<String, List<KgNode>> groups = experimentsGroupedByConditions(node);
            List<Map.Entry<String, List<KgNode>>> top = groups.entrySet().stream()
                    .sorted(Map.Entry.<String, List<KgNode>>comparingByValue(
                            Comparator.comparingInt(List::size)).reversed())
                    .toList();
            for (Map.Entry<String, List<KgNode>> entry : top) {
                if (options.size() >= MAX_LOCAL_OPTIONS) {
                    break;
                }
                List<KgNode> experiments = entry.getValue();
                long overlap = experiments.stream()
                        .map(KgNode::id)
                        .filter(usedExperiments::contains)
                        .count();
                if (overlap > experiments.size() * 0.7) {
                    continue;
                }
                usedExperiments.addAll(experiments.stream().map(KgNode::id).toList());

                List<Double> yields = experiments.stream()
                        .map(e -> e.props().get("yieldPct"))
                        .filter(Number.class::isInstance)
                        .map(v -> ((Number) v).doubleValue())
                        .sorted()
                        .toList();
                Map<String, Object> option = new LinkedHashMap<>();
                option.put("kind", "LOCAL");
                option.put("label", "图谱内方案 " + (options.size() + 1));
                option.put("reactionType", node.props().get("name"));
                option.put("experiments", experiments.size());
                option.put("conditions", entry.getKey());
                option.put("yieldMedian", median(yields));
                option.put("yieldMax", yields.isEmpty() ? null : yields.get(yields.size() - 1));
                option.put("experimentIds", experiments.stream()
                        .map(KgNode::key).limit(10).toList());
                option.put("evidence", evidenceOf(experiments.get(0).id()));
                options.add(option);
            }
        }
        return options;
    }

    private Map<String, List<KgNode>> experimentsGroupedByConditions(KgNode typeNode) {
        Set<String> typeIds = new LinkedHashSet<>();
        typeIds.add(typeNode.id());
        for (KgEdge edge : chem.edgesTo(typeNode.id())) {
            if (edge.type().equals("SPECIALIZES")) {
                typeIds.add(edge.fromId());
            }
        }
        Set<String> experimentIds = new LinkedHashSet<>();
        for (String typeId : typeIds) {
            for (KgEdge edge : chem.edgesTo(typeId)) {
                if (edge.type().equals("HAS_TYPE") && edge.fromId().startsWith("Experiment|")) {
                    experimentIds.add(edge.fromId());
                }
            }
        }

        Map<String, List<KgNode>> groups = new LinkedHashMap<>();
        for (String id : experimentIds) {
            chem.node(id).ifPresent(experiment -> {
                Map<String, String> roles = rolesOf(experiment.id());
                String signature = String.join(" | ",
                        value(roles, "CATALYST"),
                        value(roles, "LIGAND"),
                        value(roles, "BASE"),
                        value(roles, "SOLVENT"),
                        "T=" + experiment.props().getOrDefault("temperatureC", "?"),
                        "t=" + experiment.props().getOrDefault("timeH", "?"));
                groups.computeIfAbsent(signature, k -> new ArrayList<>()).add(experiment);
            });
        }
        return groups;
    }

    private Map<String, String> rolesOf(String experimentId) {
        Map<String, String> roles = new LinkedHashMap<>();
        for (KgEdge edge : chem.edgesFrom(experimentId)) {
            if (edge.type().equals("HAS_ROLE")) {
                String role = String.valueOf(edge.props().get("role"));
                chem.node(edge.toId())
                        .ifPresent(n -> roles.put(role, String.valueOf(n.props().get("name"))));
            }
        }
        return roles;
    }

    private String value(Map<String, String> roles, String role) {
        return role + "=" + roles.getOrDefault(role, "?");
    }

    private List<Map<String, Object>> evidenceOf(String experimentId) {
        List<Map<String, Object>> evidence = new ArrayList<>();
        for (KgEdge edge : chem.edgesFrom(experimentId)) {
            if (!edge.type().equals("EVIDENCE")) {
                continue;
            }
            chem.node(edge.toId()).ifPresent(node -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("page", node.props().get("page"));
                row.put("quote", node.props().get("quote"));
                row.put("validated", node.props().get("validated"));
                evidence.add(row);
            });
        }
        return evidence;
    }

    // ---------- matching and query ----------

    private List<KgNode> matchNodes(String question) {
        Set<String> questionTokens = tokens(question);
        List<Map.Entry<KgNode, Integer>> scored = new ArrayList<>();
        for (String label : List.of("ReactionType", "Molecule", "Concept", "Problem")) {
            for (KgNode node : chem.nodesByLabel(label)) {
                Set<String> nameTokens = tokens(
                        String.valueOf(node.props().getOrDefault("name", "")));
                if (nameTokens.isEmpty()) {
                    continue;
                }
                List<String> hits = nameTokens.stream()
                        .filter(questionTokens::contains)
                        .toList();
                boolean significant = hits.stream().anyMatch(token -> token.length() >= 5);
                if (hits.size() >= 2 || (hits.size() == 1 && significant)) {
                    scored.add(Map.entry(node, hits.size() + (significant ? 1 : 0)));
                }
            }
        }
        scored.sort(Map.Entry.<KgNode, Integer>comparingByValue().reversed());
        return scored.stream().limit(3).map(Map.Entry::getKey).toList();
    }

    private static Set<String> tokens(String text) {
        return Arrays.stream(NameNormalizer.normalize(text).split("[^a-z0-9]+"))
                .filter(token -> token.length() >= 3)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * Use only the best-matching reaction type. Concatenating every match pulled
     * unrelated reactions (e.g. cross-electrophile coupling) into a Suzuki query.
     */
    private String searchQuery(String question, List<KgNode> matched) {
        return matched.stream()
                .filter(node -> node.label().equals("ReactionType"))
                .map(node -> String.valueOf(node.props().getOrDefault("name", "")))
                .filter(name -> !name.isBlank())
                .findFirst()
                .orElse(question);
    }

    // ---------- synthesis ----------

    /**
     * Query every configured source in order and de-duplicate by DOI (or title
     * when DOI is missing). First writer wins, so OpenAlex keeps priority for
     * records that also appear in Crossref.
     */
    private List<LiteratureWork> collectExternal(String query) {
        Map<String, LiteratureWork> unique = new LinkedHashMap<>();
        for (LiteratureSearch source : sources) {
            for (LiteratureWork work : source.search(query, MAX_EXTERNAL_PER_SOURCE)) {
                String key = NameNormalizer.normalize(work.title());
                if (key.isBlank()) {
                    key = work.doi() == null ? "" : work.doi().toLowerCase(java.util.Locale.ROOT);
                }
                unique.putIfAbsent(key, work);
            }
        }
        return unique.values().stream().limit(MAX_EXTERNAL_TOTAL).toList();
    }

    private List<String> inference(List<Map<String, Object>> options, List<LiteratureWork> works) {
        List<String> inference = new ArrayList<>();
        if (!options.isEmpty()) {
            inference.add("先按图谱内方案做 1 组对照（0.1 mmol），保持催化剂/配体/碱不变，"
                    + "只改变底物或单因素（温度、溶剂），确认新底物是否落在同一响应面。");
        }
        if (options.isEmpty() && !works.isEmpty()) {
            inference.add("图谱中没有直接实验，只有摘要级外部结果；这些条目只能作为阅读线索，"
                    + "条件细节需获取全文或 SI 后确认。");
        }
        if (options.isEmpty() && works.isEmpty()) {
            inference.add("本地图谱与外部检索都没有命中，建议先补充该领域的 PDF 或换用更具体的检索词。");
        }
        return inference;
    }

    private List<String> limitations(List<Map<String, Object>> options, List<LiteratureWork> works) {
        List<String> limitations = new ArrayList<>();
        limitations.add("本地方案来自抽取的实验记录，产率为抽取值，可能存在误差。");
        if (!works.isEmpty()) {
            limitations.add("外部结果仅为 OpenAlex 的标题与摘要，不含溶剂、当量、温度等条件。");
        }
        long withAbstract = works.stream().filter(w -> !w.abstractText().isBlank()).count();
        if (!works.isEmpty() && withAbstract < works.size()) {
            limitations.add((works.size() - withAbstract) + " 条外部结果没有摘要。");
        }
        return limitations;
    }

    private Map<String, Object> workView(LiteratureWork work) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("source", work.source());
        row.put("title", work.title());
        row.put("doi", work.doi());
        row.put("year", work.year());
        row.put("venue", work.venue());
        row.put("citedBy", work.citedBy());
        row.put("authors", work.authors().stream().limit(5).toList());
        row.put("abstractSnippet", snippet(work.abstractText(), 320));
        return row;
    }

    private static String snippet(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() > max ? text.substring(0, max - 1) + "…" : text;
    }

    private static Double median(List<Double> values) {
        if (values.isEmpty()) {
            return null;
        }
        int middle = values.size() / 2;
        return values.size() % 2 == 0
                ? (values.get(middle - 1) + values.get(middle)) / 2.0
                : values.get(middle);
    }
}
