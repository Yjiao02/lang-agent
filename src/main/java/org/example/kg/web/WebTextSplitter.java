package org.example.kg.web;

import org.example.kg.model.PageText;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns browser-extracted article text into pseudo-pages.
 *
 * <p>Lines starting with {@code "## "} start a new section; long sections are
 * further split so the extraction prompts keep the same page-marked format as
 * PDF ingestion. Page numbers are chunk indexes, not journal pages — evidence
 * therefore cites the section heading plus the chunk index.</p>
 */
public final class WebTextSplitter {

    private WebTextSplitter() {
    }

    public static List<PageText> split(String text, int chunkChars) {
        List<PageText> pages = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return pages;
        }
        String section = "FULLTEXT";
        StringBuilder buffer = new StringBuilder();
        int page = 0;
        for (String line : text.split("\\R")) {
            if (line.startsWith("## ")) {
                if (buffer.length() > 0) {
                    pages.add(new PageText(++page, section, buffer.toString().trim()));
                    buffer.setLength(0);
                }
                String heading = line.substring(3).trim();
                if (!heading.isBlank()) {
                    section = heading;
                }
                continue;
            }
            buffer.append(line).append('\n');
            if (buffer.length() >= chunkChars) {
                pages.add(new PageText(++page, section, buffer.toString().trim()));
                buffer.setLength(0);
            }
        }
        if (buffer.length() > 0) {
            pages.add(new PageText(++page, section, buffer.toString().trim()));
        }
        return pages;
    }
}
