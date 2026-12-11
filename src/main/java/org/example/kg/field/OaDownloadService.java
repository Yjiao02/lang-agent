package org.example.kg.field;

import org.example.kg.auth.AuthRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Best-effort Open Access full-text download for a field session.
 *
 * <p>Only OA links returned by OpenAlex are used; paywalled publishers are never
 * touched. Many OA links point at a landing page rather than a PDF, so the
 * downloader follows the {@code citation_pdf_url} meta tag once. Failures are
 * recorded per paper instead of aborting the run.</p>
 *
 * <p>On restricted networks most publisher hosts are unreachable; the endpoint
 * then reports {@code unreachable} and the caller falls back to exporting the
 * DOI list for manual download.</p>
 */
@Service
public class OaDownloadService {

    private static final Logger log = LoggerFactory.getLogger(OaDownloadService.class);
    private static final Pattern PDF_META = Pattern.compile(
            "<meta[^>]+name=\"citation_pdf_url\"[^>]+content=\"([^\"]+)\"",
            Pattern.CASE_INSENSITIVE);
    private static final long MAX_BYTES = 60_000_000L;

    private final FieldSessionService sessions;
    private final AuthRegistry auth;
    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    public OaDownloadService(FieldSessionService sessions, AuthRegistry auth) {
        this.sessions = sessions;
        this.auth = auth;
    }

    public Map<String, Object> download(String sessionId, int limit) {
        FieldSession session = sessions.find(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("unknown session " + sessionId));
        Path dir = Path.of("literature", "field-" + sessionId);

        List<Map<String, Object>> results = new ArrayList<>();
        int attempted = 0;
        int downloaded = 0;
        try {
            Files.createDirectories(dir);
        } catch (Exception e) {
            return Map.of("error", "cannot create " + dir + ": " + e.getMessage());
        }

        for (Map<String, Object> paper : session.papers()) {
            if (attempted >= limit) {
                break;
            }
            String paperId = str(paper.get("paperId"));
            String pdfUrl = str(paper.get("pdfUrl"));
            String oaUrl = str(paper.get("oaUrl"));
            String url = !pdfUrl.isBlank() ? pdfUrl : oaUrl;
            if (url.isBlank()) {
                results.add(row(paperId, "noLink", "", "", "none"));
                continue;
            }
            attempted++;
            String doi = str(paper.get("doi"));
            String source = !pdfUrl.isBlank() ? "oa-pdf" : "oa-landing";
            try {
                byte[] body = fetch(url);
                if (!isPdf(body)) {
                    String meta = extractPdfMeta(body);
                    if (meta != null && !meta.isBlank()) {
                        body = fetch(meta);
                    }
                }
                if (!isPdf(body) && !doi.isBlank()) {
                    for (AuthRegistry.TdmProvider provider : auth.tdmProviders()) {
                        byte[] tdm = fetch(provider.url(doi), provider.headers());
                        if (isPdf(tdm)) {
                            body = tdm;
                            source = provider.key();
                            break;
                        }
                    }
                }
                if (body == null) {
                    results.add(row(paperId, "unreachable", url, "", source));
                } else if (!isPdf(body)) {
                    results.add(row(paperId, "notPdf", url, "", source));
                } else if (body.length > MAX_BYTES) {
                    results.add(row(paperId, "tooLarge", url, "", source));
                } else {
                    Path file = dir.resolve(safe(paperId) + ".pdf");
                    Files.write(file, body);
                    downloaded++;
                    results.add(row(paperId, "downloaded", url, file.toString(), source));
                }
            } catch (Exception e) {
                log.warn("fulltext fetch failed for {}: {}", paperId, e.toString());
                results.add(row(paperId, "unreachable", url, e.getClass().getSimpleName(), source));
            }
            try {
                Thread.sleep(800);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }

        Map<String, Object> view = new LinkedHashMap<>();
        view.put("sessionId", sessionId);
        view.put("dir", dir.toString());
        view.put("attempted", attempted);
        view.put("downloaded", downloaded);
        view.put("results", results);
        return view;
    }

    /** Papers that have an OA link, for manual download by the user. */
    public Map<String, Object> list(String sessionId) {
        FieldSession session = sessions.find(sessionId)
                .orElseThrow(() -> new IllegalArgumentException("unknown session " + sessionId));
        List<Map<String, Object>> items = session.papers().stream()
                .filter(p -> !str(p.get("pdfUrl")).isBlank() || !str(p.get("oaUrl")).isBlank())
                .map(p -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("paperId", p.get("paperId"));
                    row.put("title", p.get("title"));
                    row.put("year", p.get("year"));
                    row.put("venue", p.get("venue"));
                    row.put("doi", p.get("doi"));
                    row.put("pdfUrl", p.get("pdfUrl"));
                    row.put("oaUrl", p.get("oaUrl"));
                    return row;
                })
                .toList();
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("sessionId", sessionId);
        view.put("count", items.size());
        view.put("items", items);
        return view;
    }

    private byte[] fetch(String url) {
        return fetch(url, Map.of());
    }

    private byte[] fetch(String url, Map<String, String> headers) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(20))
                    .header("User-Agent", "kg-field/1.0 (open-access research use)")
                    .GET();
            headers.forEach(builder::header);
            HttpRequest request = builder.build();
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200) {
                return null;
            }
            return response.body();
        } catch (Exception e) {
            throw new IllegalStateException(e.getClass().getSimpleName());
        }
    }

    private static boolean isPdf(byte[] body) {
        return body != null && body.length > 4
                && body[0] == '%' && body[1] == 'P' && body[2] == 'D' && body[3] == 'F';
    }

    private static String extractPdfMeta(byte[] body) {
        if (body == null || body.length == 0 || body.length > 5_000_000) {
            return null;
        }
        String text = new String(body, java.nio.charset.StandardCharsets.UTF_8);
        Matcher matcher = PDF_META.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static Map<String, Object> row(String paperId, String status, String url,
                                           String file, String source) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("paperId", paperId);
        row.put("status", status);
        row.put("url", url);
        row.put("file", file);
        row.put("source", source);
        return row;
    }

    private static String safe(String paperId) {
        return paperId.replace("doi:", "").replace("openalex:", "")
                .replaceAll("[^A-Za-z0-9._-]+", "_");
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
