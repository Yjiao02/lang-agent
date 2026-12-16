package org.example.kg.tool;

import org.example.kg.external.LiteratureWork;
import org.example.kg.external.ScholarClient;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class LiteratureDiscoveryToolsTest {

    @Test
    void googleScholarToolReturnsNormalizedDiscoveryRecords() {
        ScholarClient scholar = new ScholarClient("http://127.0.0.1:1") {
            @Override
            public List<LiteratureWork> search(String query, int limit) {
                return List.of(new LiteratureWork(
                        "google-scholar",
                        "https://example.org/paper",
                        "",
                        "Palladium ligand optimization",
                        2024,
                        17,
                        "ACS Catalysis",
                        List.of("A. Author", "B. Author"),
                        "A ligand screening campaign delivered improved yield."));
            }
        };
        LiteratureDiscoveryTools tools = new LiteratureDiscoveryTools(scholar);

        String result = tools.searchGoogleScholar("palladium ligand", 3);

        assertTrue(result.contains("source=Google Scholar"));
        assertTrue(result.contains("Palladium ligand optimization"));
        assertTrue(result.contains("citedBy=17"));
        assertTrue(result.contains("link=https://example.org/paper"));
        assertTrue(result.contains("A ligand screening campaign"));
    }

    @Test
    void disabledScholarReturnsExplicitCapabilityMessage() {
        LiteratureDiscoveryTools tools = new LiteratureDiscoveryTools((ScholarClient) null);
        assertTrue(tools.searchGoogleScholar("anything", 3)
                .contains("kg.scholar-enabled=false"));
    }
}
