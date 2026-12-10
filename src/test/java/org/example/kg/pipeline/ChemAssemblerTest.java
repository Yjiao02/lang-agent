package org.example.kg.pipeline;

import org.example.kg.model.Evidence;
import org.example.kg.model.ExtractedContribution;
import org.example.kg.model.ExtractedExperiment;
import org.example.kg.model.ExtractedProblem;
import org.example.kg.model.ExtractedTechnique;
import org.example.kg.model.InsightLink;
import org.example.kg.model.KgBatch;
import org.example.kg.model.KgNode;
import org.example.kg.model.PaperInsights;
import org.example.kg.model.PaperMeta;
import org.example.kg.model.PaperProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChemAssemblerTest {

    private final ChemAssembler assembler = new ChemAssembler(new ReactionTypeNormalizer());

    @Test
    void buildsChemistrySubgraphWithoutAuthors() {
        PaperMeta meta = new PaperMeta("DiploPhos paper", List.of("A. Author", "B. Author"),
                "ACS Catal.", 2026, "10.1021/acscatal.6c05422");
        PaperProfile profile = new PaperProfile("RESEARCH", "NEW_ENTITY", List.of(), List.of(), 0.9, "");
        ExtractedExperiment experiment = new ExtractedExperiment("E1",
                "Ni-catalyzed Suzuki-Miyaura coupling", "1a", "1a",
                "(TMEDA)Ni(o-Tol)Cl", "DiploPhos", "K3PO4", "2-MeTHF/H2O", null,
                70.0, 20.0, 87.0, null, "POSITIVE",
                new Evidence(4, "RESULTS AND DISCUSSION", "gave the desired product 1a in 87% yield"));
        ExtractedContribution contribution = new ExtractedContribution("C1", "NEW_ENTITY",
                "DiploPhos is a hemilabile bisphosphine", "MOLECULE", "DiploPhos",
                "hemilabile bisphosphine ligand", List.of("E1"),
                new Evidence(1, "ABSTRACT", "DiploPhos, that outperforms state-of-the-art ligands"));

        KgBatch batch = assembler.assemble("doi:10.1021/acscatal.6c05422", meta, profile,
                List.of(experiment), List.of(contribution), PaperInsights.empty(),
                Map.of(4, "the coupling gave the desired product 1a in 87% yield",
                        1, "Here we report DiploPhos, that outperforms state-of-the-art ligands"));

        Set<String> ids = batch.nodes().stream().map(KgNode::id).collect(Collectors.toSet());
        assertTrue(ids.contains("Paper|doi:10.1021/acscatal.6c05422"));
        assertTrue(ids.contains("Experiment|doi:10.1021/acscatal.6c05422#E1"));
        assertTrue(ids.contains("Contribution|doi:10.1021/acscatal.6c05422#C1"));
        assertTrue(ids.contains("Molecule|molecule:diplophos"));
        assertTrue(ids.contains("Molecule|molecule:doi:10.1021/acscatal.6c05422#1a"));
        assertTrue(ids.contains("ReactionType|rt:ni-catalyzed suzuki-miyaura coupling"));
        assertTrue(ids.contains("ReactionType|rt:ni-catalyzed cross-coupling"),
                "specific reaction must be linked to its family");
        assertTrue(batch.edges().stream().anyMatch(e -> e.type().equals("SPECIALIZES")));
        assertTrue(batch.nodes().stream().anyMatch(n -> n.label().equals("ReactionType")
                && Boolean.TRUE.equals(n.props().get("family"))));

        assertEquals(1, batch.edges().stream()
                .filter(e -> e.type().equals("HAS_ROLE") && e.props().get("role").equals("LIGAND"))
                .count());
        assertEquals(1, batch.edges().stream()
                .filter(e -> e.type().equals("ABOUT"))
                .count());
        assertTrue(batch.edges().stream().anyMatch(e -> e.type().equals("PROPOSES")));
        assertTrue(batch.nodes().stream()
                .filter(n -> n.label().equals("Evidence"))
                .allMatch(n -> Boolean.TRUE.equals(n.props().get("validated"))));
        assertFalse(batch.nodes().stream().anyMatch(n -> n.label().equals("Author")),
                "chemistry graph must not duplicate author nodes");
        assertFalse(batch.edges().stream().anyMatch(e -> e.type().equals("AUTHORED_BY")));
    }

    @Test
    void contributionReactionTargetAlsoGetsFamilyLink() {
        PaperMeta meta = new PaperMeta("Paper", List.of(), "JACS", 2026, "doi:10.1/y");
        PaperProfile profile = new PaperProfile("RESEARCH", "NEW_REACTION", List.of(), List.of(), 0.9, "");
        ExtractedContribution contribution = new ExtractedContribution("C1", "NEW_REACTION",
                "stereoconvergent coupling", "REACTION_TYPE",
                "stereoconvergent cross-coupling between aziridines and acyl chlorides",
                "Ni-catalysed coupling", List.of(), null);

        KgBatch batch = assembler.assemble("doi:10.1/y", meta, profile,
                List.of(), List.of(contribution), PaperInsights.empty(), Map.of());

        assertTrue(batch.nodes().stream().anyMatch(n -> n.label().equals("ReactionType")
                && "Ni-catalyzed cross-coupling".equals(n.props().get("name"))));
        assertTrue(batch.edges().stream().anyMatch(e -> e.type().equals("SPECIALIZES")));
    }

    @Test
    void insightLayerLinksConceptToReactionExperimentAndTechnique() {
        PaperMeta meta = new PaperMeta("Insight paper", List.of(), "ACS Catal.", 2026, "doi:10.1/z");
        PaperProfile profile = new PaperProfile("RESEARCH", "NEW_METHOD", List.of(), List.of(), 0.9, "");
        ExtractedExperiment experiment = new ExtractedExperiment("E1",
                "Ni-catalyzed Suzuki-Miyaura coupling", "1a", "1a", null, "DiploPhos",
                null, null, null, null, null, 87.0, null, "POSITIVE", null);
        ExtractedContribution concept = new ExtractedContribution("C1", "NEW_CONCEPT",
                "hemilability controls speciation", "CONCEPT", "hemilability",
                "ligand arm dissociation", List.of("E1"), null);
        ExtractedProblem problem = new ExtractedProblem("sterically hindered coupling",
                "tri-ortho substrates are difficult", "ADDRESSED",
                new Evidence(1, "ABSTRACT", "couplings of tri-ortho substrates remain challenging"));
        ExtractedTechnique technique = new ExtractedTechnique("DFT", "COMPUTATIONAL");
        List<InsightLink> links = List.of(
                new InsightLink("CONCEPT", "hemilability", "EXPLAINS",
                        "REACTION_TYPE", "Ni-catalyzed Suzuki-Miyaura coupling"),
                new InsightLink("CONCEPT", "hemilability", "SUPPORTED_BY", "EXPERIMENT", "E1"),
                new InsightLink("CONCEPT", "hemilability", "SUPPORTED_BY", "TECHNIQUE", "DFT"),
                new InsightLink("CONCEPT", "hemilability", "GUIDES", "METHOD", "missing-method"));

        KgBatch batch = assembler.assemble("doi:10.1/z", meta, profile,
                List.of(experiment), List.of(concept),
                new PaperInsights(List.of(problem), List.of(technique), links),
                Map.of(1, "couplings of tri-ortho substrates remain challenging"));

        assertTrue(batch.edges().stream().anyMatch(e -> e.type().equals("EXPLAINS")));
        assertTrue(batch.edges().stream().anyMatch(e -> e.type().equals("SUPPORTED_BY")
                && e.fromId().startsWith("Concept|") && e.toId().startsWith("Experiment|")));
        assertTrue(batch.edges().stream().anyMatch(e -> e.type().equals("SUPPORTED_BY")
                && e.toId().startsWith("Technique|")));
        assertTrue(batch.edges().stream().anyMatch(e -> e.type().equals("ADDRESSES")));
        assertTrue(batch.edges().stream().anyMatch(e -> e.type().equals("USES_TECHNIQUE")));
        assertFalse(batch.edges().stream().anyMatch(e -> e.type().equals("GUIDES")),
                "links to unknown methods must be dropped");
        assertTrue(batch.nodes().stream().anyMatch(n -> n.label().equals("Problem")));
        assertTrue(batch.nodes().stream().anyMatch(n -> n.label().equals("Technique")));
    }

    @Test
    void unresolvedSupportRefsBecomePropertyNotDanglingEdge() {
        PaperMeta meta = new PaperMeta("Paper", List.of(), "JACS", 2026, "doi:10.1/w");
        PaperProfile profile = new PaperProfile("RESEARCH", "NEW_METHOD", List.of(), List.of(), 0.9, "");
        ExtractedContribution contribution = new ExtractedContribution("C1", "NEW_METHOD",
                "claim without experiment id", "METHOD", "some method", "",
                List.of("Figure 2"), null);

        KgBatch batch = assembler.assemble("doi:10.1/w", meta, profile,
                List.of(), List.of(contribution), PaperInsights.empty(), Map.of());

        assertFalse(batch.edges().stream().anyMatch(e -> e.type().equals("SUPPORTED_BY")),
                "unresolved references must not create edges");
        assertTrue(batch.nodes().stream().anyMatch(n -> n.label().equals("Contribution")
                && String.valueOf(n.props().get("supportRefs")).contains("Figure 2")));
    }
}
