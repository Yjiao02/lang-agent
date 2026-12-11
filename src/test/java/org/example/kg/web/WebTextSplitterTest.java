package org.example.kg.web;

import org.example.kg.model.PageText;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WebTextSplitterTest {

    @Test
    void splitsOnHeadingsAndChunksLongSections() {
        String text = """
                ## Abstract
                This paper reports a nickel-catalysed coupling. It is long enough to keep.
                ## Results
                """ + "entry data ".repeat(600);

        List<PageText> pages = WebTextSplitter.split(text, 1000);

        assertTrue(pages.size() >= 2, "long section must be chunked");
        assertEquals("Abstract", pages.get(0).section());
        assertTrue(pages.get(0).text().contains("nickel-catalysed"));
        assertTrue(pages.stream().anyMatch(p -> p.section().equals("Results")));
        assertEquals(1, pages.get(0).page());
    }

    @Test
    void blankTextYieldsNoPages() {
        assertTrue(WebTextSplitter.split("", 1000).isEmpty());
        assertTrue(WebTextSplitter.split(null, 1000).isEmpty());
    }
}
