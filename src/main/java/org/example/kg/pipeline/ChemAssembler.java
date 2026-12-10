package org.example.kg.pipeline;

import org.example.kg.model.Evidence;
import org.example.kg.model.ExtractedContribution;
import org.example.kg.model.ExtractedExperiment;
import org.example.kg.model.KgBatch;
import org.example.kg.model.KgEdge;
import org.example.kg.model.KgNode;
import org.example.kg.model.PaperMeta;
import org.example.kg.model.PaperProfile;
import org.example.kg.validate.EvidenceValidator;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Chemistry-content graph: experiments, molecules, reaction types, methods,
 * concepts, contributions and their evidence. The Paper node here is only a
 * projection (id/title/year) so the graph is self-sufficient for display;
 * authors and venue live in the bibliographic graph.
 */
public class ChemAssembler {

    private final ReactionTypeNormalizer reactionTypes;

    public ChemAssembler(ReactionTypeNormalizer reactionTypes) {
        this.reactionTypes = reactionTypes;
    }

    public KgBatch assemble(String paperId,
                            PaperMeta meta,
                            PaperProfile profile,
                            List<ExtractedExperiment> experiments,
                            List<ExtractedContribution> contributions,
                            Map<Integer, String> pageTexts) {
        List<KgNode> nodes = new ArrayList<>();
        List<KgEdge> edges = new ArrayList<>();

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
            nodes.add(KgNode.of("Experiment", experimentKey, map(
                    "yieldPct", experiment.yieldPct(),
                    "eePct", experiment.eePct(),
                    "temperatureC", experiment.temperatureC(),
                    "timeH", experiment.timeH(),
                    "outcomeStatus", experiment.outcomeStatus())));
            edges.add(KgEdge.of(paperNode, "REPORTS", experimentNode));

            reactionTypes.sanitize(experiment.reactionType()).ifPresent(typeName -> {
                String typeKey = NameNormalizer.key("rt", typeName);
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
            nodes.add(KgNode.of("Contribution", contributionKey, map(
                    "type", contribution.type(),
                    "statement", contribution.statement())));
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

                if ("REACTION_TYPE".equals(contribution.aboutKind())) {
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
            }

            for (String localExperiment : contribution.supportedBy()) {
                edges.add(KgEdge.of(contributionNode, "SUPPORTED_BY",
                        "Experiment|" + paperId + "#" + localExperiment));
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

        return new KgBatch(nodes, edges);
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
