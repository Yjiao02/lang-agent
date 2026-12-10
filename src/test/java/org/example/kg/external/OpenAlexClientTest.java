package org.example.kg.external;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenAlexClientTest {

    @Test
    void rebuildsAbstractFromInvertedIndex() throws Exception {
        String json = """
                {"ligands":[0,2],"are":[1],"widely":[3],"used":[4]}
                """;
        assertEquals("ligands are ligands widely used",
                OpenAlexClient.abstractOf(new ObjectMapper().readTree(json)));
    }

    @Test
    void handlesMissingIndex() {
        assertTrue(OpenAlexClient.abstractOf(null).isEmpty());
    }
}
