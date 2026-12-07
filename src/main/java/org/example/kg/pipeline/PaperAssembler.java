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

public class PaperAssembler {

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
                "venue", meta.venue(),
                "doi", meta.doi(),
                "paperType", profile == null ? null : profile.paperType(),
                "primaryGoal", profile == null ? null : profile.primaryGoal())));

        if (notBlank(meta.venue())) {
            String venueKey = NameNormalizer.key("venue", meta.venue());
            nodes.add(KgNode.of("Venue", venueKey, map("name", meta.venue().strip())));
            edges.add(KgEdge.of(paperNode, "PUBLISHED_IN", "Venue|" + venueKey));
        }

        for (String author : meta.authors()) {
            if (!notBlank(author)) {
                continue;
            }
            String authorKey = NameNormalizer.key("author", author);
            nodes.add(KgNode.of("Author", authorKey, map("name", author.strip())));
            edges.add(KgEdge.of(paperNode, "AUTHORED_BY", "Author|" + authorKey));
        }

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

            if (notBlank(experiment.reactionType())) {
                String typeKey = NameNormalizer.key("rt", experiment.reactionType());
                nodes.add(KgNode.of("ReactionType", typeKey,
                        map("name", experiment.reactionType().strip())));
                edges.add(KgEdge.of(experimentNode, "HAS_TYPE", "ReactionType|" + typeKey));
            }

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
