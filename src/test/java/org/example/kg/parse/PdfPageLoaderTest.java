package org.example.kg.parse;

import org.example.kg.model.PageText;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PdfPageLoaderTest {

    private final PdfPageLoader loader = new PdfPageLoader();

    @Test
    void detectsSectionHeadingAtLineStart() {
        assertEquals("ABSTRACT", PdfPageLoader.detectSection("ABSTRACT\nSome words here", "UNKNOWN"));
        assertEquals("ABSTRACT",
                PdfPageLoader.detectSection("ABSTRACT: ligands are widely used", "UNKNOWN"));
        assertEquals("RESULTS AND DISCUSSION",
                PdfPageLoader.detectSection("RESULTS AND DISCUSSION\nTable 1 data", "ABSTRACT"));
        assertEquals("ABSTRACT", PdfPageLoader.detectSection("plain body text only", "ABSTRACT"));
    }

    @Test
    void loadsRealPdfPageByPage() {
        Path pdf = Path.of("literature/113.pdf");
        assumeTrue(pdf.toFile().exists(), "literature/113.pdf not present");

        List<PageText> pages = loader.load(pdf.toFile());
        assertTrue(pages.size() >= 10, "expected a multi-page paper, got " + pages.size());
        assertEquals(1, pages.get(0).page());
        assertTrue(pages.get(0).text().contains("DiploPhos"));
        assertTrue(pages.stream().anyMatch(p -> !p.section().equals("UNKNOWN")),
                "expected at least one detected section heading");
    }
}
