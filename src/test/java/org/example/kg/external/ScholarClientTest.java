package org.example.kg.external;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScholarClientTest {

    @Test
    void mapsSidecarPayloadToLiteratureWork() throws Exception {
        String json = """
                {"title":"A Scholar hit","year":2024,"venue":"JACS",
                 "authors":["A. Author","B. Author"],"citedBy":12,
                 "url":"https://example.org/x","abstract":"An abstract."}
                """;
        LiteratureWork work = ScholarClient.toWork(new ObjectMapper().readTree(json));

        assertEquals("google-scholar", work.source());
        assertEquals("A Scholar hit", work.title());
        assertEquals(2024, work.year());
        assertEquals(12, work.citedBy());
        assertEquals(2, work.authors().size());
        assertTrue(work.doi().isEmpty(), "Scholar results carry no DOI");
    }

    @Test
    void missingFieldsBecomeEmptyOrNull() throws Exception {
        LiteratureWork work = ScholarClient.toWork(new ObjectMapper().readTree("{}"));
        assertEquals("", work.title());
        assertEquals(null, work.year());
        assertTrue(work.authors().isEmpty());
    }
}
