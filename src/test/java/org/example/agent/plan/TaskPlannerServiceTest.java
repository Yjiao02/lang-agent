package org.example.agent.plan;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.kg.llm.JsonExtractor;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskPlannerServiceTest {

    @Test
    void planUsesRegisteredToolsAndSurfacesUnavailableAndInventedCapabilities() {
        CapabilityProvider provider = () -> List.of(
                new Capability("literature.search", "Search papers", "LITERATURE_SEARCH",
                        "Search for papers.", List.of("searchPapersTool"),
                        List.of("query"), List.of("papers"), "PUBLIC_API",
                        true, true, "public access"),
                new Capability("literature.answer", "Answer from papers", "LITERATURE_QA",
                        "Answer using collected papers.", List.of("answerTool"),
                        List.of("question"), List.of("answer"), "LOCAL",
                        false, true, ""),
                new Capability("licensed.database", "Licensed database", "EXTERNAL",
                        "Retrieve licensed experimental records.", List.of("licensedDbTool"),
                        List.of("query"), List.of("records"), "INSTITUTIONAL_LICENSE",
                        false, false, "requires institutional license and token")
        );
        CapabilityRegistry registry = new CapabilityRegistry(List.of(provider));
        TaskPlannerAgent planner = input -> """
                {
                  "goal": "Find detailed experimental evidence and write a cited summary",
                  "steps": [
                    {
                      "id": "s1",
                      "objective": "Find relevant papers",
                      "capabilityId": "literature.search",
                      "input": "palladium ligand scope",
                      "dependsOn": [],
                      "expectedOutput": "paper list"
                    },
                    {
                      "id": "s2",
                      "objective": "Retrieve detailed licensed records",
                      "capabilityId": "licensed.database",
                      "input": "paper DOIs",
                      "dependsOn": ["s1"],
                      "expectedOutput": "experimental records"
                    },
                    {
                      "id": "s3",
                      "objective": "Use an unregistered private scraper",
                      "capabilityId": "invented.private_scraper",
                      "input": "portal credentials",
                      "dependsOn": ["s2"],
                      "expectedOutput": "all records"
                    },
                    {
                      "id": "s4",
                      "objective": "Answer the user's question",
                      "capabilityId": "literature.answer",
                      "input": "records from prior steps",
                      "dependsOn": ["s1"],
                      "expectedOutput": "cited answer"
                    }
                  ],
                  "missingCapabilities": [],
                  "clarification": ""
                }
                """;

        TaskPlannerService service = new TaskPlannerService(
                registry, planner, new JsonExtractor(new ObjectMapper()));
        TaskPlan plan = service.plan("Find detailed evidence and answer");

        assertEquals(4, plan.steps().size());
        assertTrue(plan.steps().get(0).available());
        assertEquals(List.of("searchPapersTool"), plan.steps().get(0).toolNames());
        assertFalse(plan.steps().get(1).available());
        assertFalse(plan.steps().get(2).available());
        assertTrue(plan.steps().get(2).toolNames().isEmpty(),
                "invented capabilities must not be mapped to a real tool");
        assertFalse(plan.fullyExecutable());

        assertTrue(plan.missingCapabilities().stream()
                .anyMatch(missing -> missing.need().equals("licensed.database")));
        assertTrue(plan.missingCapabilities().stream()
                .anyMatch(missing -> missing.need().equals("invented.private_scraper")));

        String rendered = service.render(plan);
        assertTrue(rendered.contains("searchPapersTool"));
        assertTrue(rendered.contains("answerTool"));
        assertTrue(rendered.contains("requires institutional license and token"));
        assertTrue(rendered.contains("invented.private_scraper"));
    }

    @Test
    void registryCatalogIncludesAccessAndAvailabilityMetadata() {
        CapabilityProvider provider = () -> List.of(
                new Capability("external.browser", "Authenticated browser", "EXTERNAL",
                        "Use an existing browser login.", List.of("browser.read"),
                        List.of("url"), List.of("text"), "USER_AUTHENTICATED_BROWSER",
                        false, false, "browser bridge unavailable")
        );
        CapabilityRegistry registry = new CapabilityRegistry(List.of(provider));
        String catalog = registry.catalogText();

        assertTrue(catalog.contains("capabilityId: external.browser"));
        assertTrue(catalog.contains("tools: browser.read"));
        assertTrue(catalog.contains("accessMode: USER_AUTHENTICATED_BROWSER"));
        assertTrue(catalog.contains("available: false"));
        assertTrue(catalog.contains("availabilityNote: browser bridge unavailable"));
    }
}
