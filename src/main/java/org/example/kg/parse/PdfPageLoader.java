package org.example.kg.parse;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.example.kg.model.PageText;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a PDF page by page so every extracted fact can cite an exact page.
 * ACS/JACS papers put short, upper-case section titles at the start of a line,
 * sometimes followed by a colon and running text ("ABSTRACT: ...").
 */
public class PdfPageLoader {

    private static final Pattern HEADING_WITH_COLON = Pattern.compile(
            "(?<![A-Z])(ABSTRACT|INTRODUCTION|RESULTS AND DISCUSSION|RESULTS|DISCUSSION|"
                    + "CONCLUSIONS?|EXPERIMENTAL( SECTION)?|ASSOCIATED CONTENT|"
                    + "SUPPORTING INFORMATION|REFERENCES|ACKNOWLEDGMENTS?)\\s*:");

    private static final Pattern HEADING_ONLY = Pattern.compile(
            "^(ABSTRACT|INTRODUCTION|RESULTS AND DISCUSSION|RESULTS|DISCUSSION|"
                    + "CONCLUSIONS?|EXPERIMENTAL( SECTION)?|ASSOCIATED CONTENT|"
                    + "SUPPORTING INFORMATION|REFERENCES|ACKNOWLEDGMENTS?)$");

    public List<PageText> load(File pdf) {
        List<PageText> pages = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String section = "UNKNOWN";
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = clean(stripper.getText(document));
                section = detectSection(text, section);
                pages.add(new PageText(page, section, text));
            }
        } catch (Exception e) {
            throw new IllegalStateException("failed to read " + pdf.getName() + ": " + e.getMessage(), e);
        }
        return pages;
    }

    static String detectSection(String pageText, String previous) {
        String detected = previous;
        for (String line : pageText.split("\\R")) {
            String trimmed = line.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            Matcher exact = HEADING_ONLY.matcher(trimmed);
            if (exact.matches()) {
                detected = exact.group(1).toUpperCase();
                continue;
            }
            Matcher inline = HEADING_WITH_COLON.matcher(trimmed);
            if (inline.find()) {
                detected = inline.group(1).toUpperCase();
            }
        }
        return detected;
    }

    private static String clean(String text) {
        return text.replace('\u0000', ' ')
                .replaceAll("[ \\t]+\\n", "\n")
                .trim();
    }
}
