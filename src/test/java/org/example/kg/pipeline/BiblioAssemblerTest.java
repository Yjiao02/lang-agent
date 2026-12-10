package org.example.kg.pipeline;

import org.example.kg.model.KgBatch;
import org.example.kg.model.KgNode;
import org.example.kg.model.PaperMeta;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BiblioAssemblerTest {

    @Test
    void buildsPaperAuthorVenueOnly() {
        PaperMeta meta = new PaperMeta("DiploPhos paper",
                List.of("Abigail G. Doyle", "Matthew S. Sigman"),
                "ACS Catal.", 2026, "10.1021/acscatal.6c05422");

        KgBatch batch = new BiblioAssembler().assemble("doi:10.1021/acscatal.6c05422", meta);
        Set<String> ids = batch.nodes().stream().map(KgNode::id).collect(Collectors.toSet());

        assertTrue(ids.contains("Paper|doi:10.1021/acscatal.6c05422"));
        assertTrue(ids.contains("Author|author:abigail g. doyle"));
        assertTrue(ids.contains("Venue|venue:acs catal"));
        assertTrue(batch.edges().stream().anyMatch(e -> e.type().equals("AUTHORED_BY")));
        assertTrue(batch.edges().stream().anyMatch(e -> e.type().equals("PUBLISHED_IN")));
        assertFalse(batch.nodes().stream().anyMatch(n -> n.label().equals("Experiment")),
                "bibliographic graph must not contain chemistry nodes");
    }
}
