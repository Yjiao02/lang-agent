package org.example.kg.pipeline;

import org.example.kg.model.Evidence;
import org.example.kg.model.ExtractedContribution;
import org.example.kg.model.ExtractedExperiment;
import org.example.kg.model.ExtractedProblem;
import org.example.kg.model.ExtractedTechnique;
import org.example.kg.model.InsightLink;
import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.model.PaperInsights;
import org.example.kg.model.PaperMeta;
import org.example.kg.model.PaperProfile;
import org.example.kg.validate.EvidenceValidator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Chemistry-content graph, including the idea layer: experiments, molecules,
 * reaction types (with families), methods, concepts, problems, techniques,
 * contributions and evidence.
 *
 * <p>Idea-layer links are only accepted when both endpoints resolve to a node
 * that exists in this paper's batch. Unknown names are dropped rather than
 * silently creating nodes, so the model cannot invent entities.</p>
 */
public class ChemAssembler {

    private static final Set<String> ALLOWED_LINK_RELATIONS = Set.of(
            "EXPLAINS", "GUIDES", "IMPLEMENTS", "SUPPORTED_BY", "SOLVES", "BLOCKS");

    private final ReactionTypeNormalizer reactionTypes;

    public ChemAssembler(ReactionTypeNormalizer reactionTypes) {
        this.reactionTypes = reactionTypes;
    }

    public KgBatch assemble(String paperId,
                            PaperMeta meta,
                            PaperProfile profile,
                            List<ExtractedExperiment> experiments,
                            List<ExtractedContribution> contributions,
                            PaperInsights insights,
                            Map<Integer, String> pageTexts) {
        List<KgNode> nodes = new ArrayList<>();
        List<KgEdge> edges = new ArrayList<>();

        Map<String, String> reactionKeyByName = new LinkedHashMap<>();
        Map<String, String> conceptKeyByName = new LinkedHashMap<>();
        Map<String, String> methodKeyByName = new LinkedHashMap<>();
        Set<String> experimentIds = new LinkedHashSet<>();

        String paperNode = "Paper|" + paperId;
        nodes.add(KgNode.of("Paper", paperId, map(
                "title", meta.title(),
                "year", meta.year(),
                "doi", meta.doi(),
                "paperType", profile == null ? null : profile.paperType(),
                "primaryGoal", profile == null ? null : profile.primaryGoal())));

        int counter = 0;
        for (ExtractedExperiment experiment : experiments) {
            counter++;
            String localId = notBlank(experiment.localId()) ? experiment.localId() : "E" + counter;
            String experimentKey = paperId + "#" + localId;
            String experimentNode = "Experiment|" + experimentKey;
            experimentIds.add(experimentNode);
            nodes.add(KgNode.of("Experiment", experimentKey, map(
                    "yieldPct", experiment.yieldPct(),
                    "eePct", experiment.eePct(),
                    "temperatureC", experiment.temperatureC(),
                    "timeH", experiment.timeH(),
                    "outcomeStatus", experiment.outcomeStatus())));
            edges.add(KgEdge.of(paperNode, "REPORTS", experimentNode));

            reactionTypes.sanitize(experiment.reactionType()).ifPresent(typeName -> {
                String typeKey = NameNormalizer.key("rt", typeName);
                reactionKeyByName.put(NameNormalizer.normalize(typeName), typeKey);
                nodes.add(KgNode.of("ReactionType", typeKey, map("name", typeName)));
                edges.add(KgEdge.of(experimentNode, "HAS_TYPE", "ReactionType|" + typeKey));

                reactionTypes.familyOf(typeName).ifPresent(family -> {
                    String familyKey = NameNormalizer.key("rt", family);
                    if (!familyKey.equals(typeKey)) {
                        nodes.add(KgNode.of("ReactionType", familyKey,
                                map("name", family, "family", true)));
                        edges.add(KgEdge.of("ReactionType|" + typeKey,
                                "SPECIALIZES", "ReactionType|" + familyKey));
                    }
                });
            });

            addRole(nodes, edges, paperId, experimentNode, "SUBSTRATE", experiment.substrate());
            addRole(nodes, edges, paperId, experimentNode, "PRODUCT", experiment.product());
            addRole(nodes, edges, paperId, experimentNode, "CATALYST", experiment.catalyst());
            addRole(nodes, edges, paperId, experimentNode, "LIGAND", experiment.ligand());
            addRole(nodes, edges, paperId, experimentNode, "BASE", experiment.base());
            addRole(nodes, edges, paperId, experimentNode, "SOLVENT", experiment.solvent());
            addRole(nodes, edges, paperId, experimentNode, "ADDITIVE", experiment.additive());

            Evidence evidence = experiment.evidence();
            if (evidence != null) {
                String evidenceKey = paperId + "#EV" + counter;
                boolean validated = EvidenceValidator.quoteLocatable(evidence.quote(),
                        pageTexts.getOrDefault(evidence.page(), ""));
                nodes.add(KgNode.of("Evidence", evidenceKey, map(
                        "page", evidence.page(),
                        "section", evidence.section(),
                        "quote", evidence.quote(),
                        "validated", validated)));
                edges.add(KgEdge.of(experimentNode, "EVIDENCE", "Evidence|" + evidenceKey));
            }
        }

        counter = 0;
        for (ExtractedContribution contribution : contributions) {
            counter++;
            String localId = notBlank(contribution.localId()) ? contribution.localId() : "C" + counter;
            String contributionKey = paperId + "#" + localId;
            String contributionNode = "Contribution|" + contributionKey;
            List<String> resolvedSupport = new ArrayList<>();
            List<String> unresolvedSupport = new ArrayList<>();
            for (String reference : contribution.supportedBy()) {
                String id = "Experiment|" + paperId + "#" + reference;
                if (experimentIds.contains(id)) {
                    resolvedSupport.add(id);
                } else {
                    unresolvedSupport.add(reference);
                }
            }
            nodes.add(KgNode.of("Contribution", contributionKey, map(
                    "type", contribution.type(),
                    "statement", contribution.statement(),
                    "supportRefs", unresolvedSupport.isEmpty()
                            ? null : String.join(", ", unresolvedSupport))));
            edges.add(KgEdge.of(paperNode, "PROPOSES", contributionNode));

            if (notBlank(contribution.aboutName())) {
                String label = aboutLabel(contribution.aboutKind());
                String targetKey = "MOLECULE".equals(contribution.aboutKind())
                        ? NameNormalizer.moleculeKey(paperId, contribution.aboutName())
                        : NameNormalizer.key(aboutPrefix(contribution.aboutKind()),
                                contribution.aboutName());
                nodes.add(KgNode.of(label, targetKey, map(
                        "name", contribution.aboutName().strip(),
                        "definition", contribution.aboutDefinition())));
                edges.add(KgEdge.of(contributionNode, "ABOUT", label + "|" + targetKey));

                switch (contribution.aboutKind() == null ? "" : contribution.aboutKind()) {
                    case "CONCEPT" -> conceptKeyByName.put(
                            NameNormalizer.normalize(contribution.aboutName()), targetKey);
                    case "METHOD" -> methodKeyByName.put(
                            NameNormalizer.normalize(contribution.aboutName()), targetKey);
                    case "REACTION_TYPE" -> {
                        reactionKeyByName.put(
                                NameNormalizer.normalize(contribution.aboutName()), targetKey);
                        reactionTypes.familyOf(contribution.aboutName()).ifPresent(family -> {
                            String familyKey = NameNormalizer.key("rt", family);
                            if (!familyKey.equals(targetKey)) {
                                nodes.add(KgNode.of("ReactionType", familyKey,
                                        map("name", family, "family", true)));
                                edges.add(KgEdge.of("ReactionType|" + targetKey,
                                        "SPECIALIZES", "ReactionType|" + familyKey));
                            }
                        });
                    }
                    default -> {
                        // MOLECULE: no idea-layer links
                    }
                }
            }

            for (String id : resolvedSupport) {
                edges.add(KgEdge.of(contributionNode, "SUPPORTED_BY", id));
            }

            Evidence evidence = contribution.evidence();
            if (evidence != null) {
                String evidenceKey = paperId + "#CEV" + counter;
                boolean validated = EvidenceValidator.quoteLocatable(evidence.quote(),
                        pageTexts.getOrDefault(evidence.page(), ""));
                nodes.add(KgNode.of("Evidence", evidenceKey, map(
                        "page", evidence.page(),
                        "section", evidence.section(),
                        "quote", evidence.quote(),
                        "validated", validated)));
                edges.add(KgEdge.of(contributionNode, "EVIDENCE", "Evidence|" + evidenceKey));
            }
        }

        applyInsights(nodes, edges, paperNode, paperId, insights, pageTexts,
                reactionKeyByName, conceptKeyByName, methodKeyByName, experimentIds);

        return new KgBatch(nodes, edges);
    }

    private void applyInsights(List<KgNode> nodes,
                               List<KgEdge> edges,
                               String paperNode,
                               String paperId,
                               PaperInsights insights,
                               Map<Integer, String> pageTexts,
                               Map<String, String> reactionKeyByName,
                               Map<String, String> conceptKeyByName,
                               Map<String, String> methodKeyByName,
                               Set<String> experimentIds) {
        if (insights == null) {
            return;
        }

        Map<String, String> problemKeyByName = new LinkedHashMap<>();
        for (ExtractedProblem problem : insights.problems()) {
            if (!notBlank(problem.name())) {
                continue;
            }
            String key = NameNormalizer.key("problem", problem.name());
            boolean validated = problem.evidence() != null && EvidenceValidator.quoteLocatable(
                    problem.evidence().quote(), pageTexts.getOrDefault(problem.evidence().page(), ""));
            nodes.add(KgNode.of("Problem", key, map(
                    "name", problem.name().strip(),
                    "description", problem.description(),
                    "status", problem.status(),
                    "validated", validated,
                    "page", problem.evidence() == null ? null : problem.evidence().page(),
                    "quote", problem.evidence() == null ? null : problem.evidence().quote())));
            edges.add(KgEdge.of(paperNode, "ADDRESSES", "Problem|" + key));
            problemKeyByName.put(NameNormalizer.normalize(problem.name()), key);
        }

        Map<String, String> techniqueKeyByName = new LinkedHashMap<>();
        for (ExtractedTechnique technique : insights.techniques()) {
            if (!notBlank(technique.name())) {
                continue;
            }
            String cleaned = cleanTechnique(technique.name());
            String key = NameNormalizer.key("technique", cleaned);
            nodes.add(KgNode.of("Technique", key, map(
                    "name", cleaned,
                    "category", technique.category())));
            edges.add(KgEdge.of(paperNode, "USES_TECHNIQUE", "Technique|" + key));
            techniqueKeyByName.put(NameNormalizer.normalize(cleaned), key);
        }

        for (InsightLink link : insights.links()) {
            String relation = link.relation() == null ? "" : link.relation().toUpperCase();
            if (!ALLOWED_LINK_RELATIONS.contains(relation)) {
                continue;
            }
            String from = resolve(link.fromKind(), link.fromName(), paperId,
                    reactionKeyByName, conceptKeyByName, methodKeyByName,
                    problemKeyByName, techniqueKeyByName, experimentIds);
            String to = resolve(link.toKind(), link.toName(), paperId,
                    reactionKeyByName, conceptKeyByName, methodKeyByName,
                    problemKeyByName, techniqueKeyByName, experimentIds);
            if (from != null && to != null && !from.equals(to)) {
                edges.add(KgEdge.of(from, relation, to));
            }
        }
    }

    private String resolve(String kind,
                           String name,
                           String paperId,
                           Map<String, String> reactionKeyByName,
                           Map<String, String> conceptKeyByName,
                           Map<String, String> methodKeyByName,
                           Map<String, String> problemKeyByName,
                           Map<String, String> techniqueKeyByName,
                           Set<String> experimentIds) {
        if (!notBlank(kind) || !notBlank(name)) {
            return null;
        }
        String normalized = NameNormalizer.normalize(name);
        return switch (kind.toUpperCase()) {
            case "REACTION_TYPE" -> wrap("ReactionType",
                    reactionKeyByName.get(normalized));
            case "CONCEPT" -> wrap("Concept", conceptKeyByName.get(normalized));
            case "METHOD" -> wrap("Method", methodKeyByName.get(normalized));
            case "PROBLEM" -> wrap("Problem", problemKeyByName.get(normalized));
            case "TECHNIQUE" -> wrap("Technique",
                    techniqueKeyByName.get(NameNormalizer.normalize(cleanTechnique(name))));
            case "EXPERIMENT" -> {
                String id = "Experiment|" + paperId + "#" + name.strip();
                yield experimentIds.contains(id) ? id : null;
            }
            default -> null;
        };
    }

    /**
     * "Bayesian optimization (BO)" and "Bayesian optimization (EDBO+)" are the
     * same technique; strip the trailing parenthetical so they merge. Other
     * suffixes are kept because they read better ("SHAP analysis").
     */
    private static String cleanTechnique(String name) {
        return name.strip().replaceAll("\\s*\\([^)]*\\)\\s*$", "").strip();
    }

    private static String wrap(String label, String key) {
        return key == null ? null : label + "|" + key;
    }

    private static void addRole(List<KgNode> nodes, List<KgEdge> edges, String paperId,
                                String experimentNode, String role, String value) {
        if (!notBlank(value)) {
            return;
        }
        String moleculeKey = NameNormalizer.moleculeKey(paperId, value);
        nodes.add(KgNode.of("Molecule", moleculeKey, map("name", value.strip())));
        edges.add(KgEdge.of(experimentNode, "HAS_ROLE", "Molecule|" + moleculeKey, map("role", role)));
    }

    private static String aboutLabel(String kind) {
        return switch (kind == null ? "" : kind) {
            case "REACTION_TYPE" -> "ReactionType";
            case "METHOD" -> "Method";
            case "CONCEPT" -> "Concept";
            default -> "Molecule";
        };
    }

    private static String aboutPrefix(String kind) {
        return switch (kind == null ? "" : kind) {
            case "REACTION_TYPE" -> "rt";
            case "METHOD" -> "method";
            case "CONCEPT" -> "concept";
            default -> "molecule";
        };
    }

    private static Map<String, Object> map(Object... keyValues) {
        Map<String, Object> props = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            if (keyValues[i + 1] != null) {
                props.put((String) keyValues[i], keyValues[i + 1]);
            }
        }
        return props;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
