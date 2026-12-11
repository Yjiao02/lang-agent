package org.example.kg.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Credential registry for full-text sources.
 *
 * <p>Only two kinds of authorization are modelled:</p>
 * <ul>
 *   <li>API keys / tokens for official text-and-data-mining endpoints
 *       (Elsevier TDM, Wiley TDM, Semantic Scholar).</li>
 *   <li>Open access links, which need no credentials.</li>
 * </ul>
 *
 * <p>Deliberately not modelled: replaying institutional login cookies against
 * publisher pages. That bypasses access controls and violates publisher terms,
 * so it is out of scope no matter what credentials exist.</p>
 *
 * <p>Secrets are never returned by {@link #statuses()}; only whether a source
 * is configured.</p>
 */
@Service
public class AuthRegistry {

    public record Status(String key, String name, String mode, boolean configured, String note) {
    }

    /** One official TDM endpoint, usable only when its token is configured. */
    public record TdmProvider(String key, String name, String urlTemplate,
                              Map<String, String> headers) {

        public String url(String doi) {
            return urlTemplate.replace("{doi}",
                    URLEncoder.encode(doi, StandardCharsets.UTF_8));
        }
    }

    private final String openAlexKey;
    private final String semanticScholarKey;
    private final String elsevierKey;
    private final String elsevierInstToken;
    private final String wileyTdmToken;
    private final String crossrefMailto;

    public AuthRegistry(@Value("${kg.openalex-key:}") String openAlexKey,
                        @Value("${kg.semantic-scholar-key:}") String semanticScholarKey,
                        @Value("${kg.elsevier-api-key:}") String elsevierKey,
                        @Value("${kg.elsevier-inst-token:}") String elsevierInstToken,
                        @Value("${kg.wiley-tdm-token:}") String wileyTdmToken,
                        @Value("${kg.crossref-mailto:}") String crossrefMailto) {
        this.openAlexKey = openAlexKey == null ? "" : openAlexKey.trim();
        this.semanticScholarKey = semanticScholarKey == null ? "" : semanticScholarKey.trim();
        this.elsevierKey = elsevierKey == null ? "" : elsevierKey.trim();
        this.elsevierInstToken = elsevierInstToken == null ? "" : elsevierInstToken.trim();
        this.wileyTdmToken = wileyTdmToken == null ? "" : wileyTdmToken.trim();
        this.crossrefMailto = crossrefMailto == null ? "" : crossrefMailto.trim();
    }

    public List<Status> statuses() {
        List<Status> list = new ArrayList<>();
        list.add(new Status("oa", "Open Access 链接", "OA", true,
                "无需凭证；能否下载取决于网络是否放行出版社域名"));
        list.add(new Status("openalex", "OpenAlex", "METADATA", !openAlexKey.isBlank(),
                openAlexKey.isBlank()
                        ? "未配置 OPENALEX_KEY；无 key 时按 IP 共享日额度"
                        : "已配置，额度独立"));
        list.add(new Status("semantic_scholar", "Semantic Scholar", "METADATA",
                !semanticScholarKey.isBlank(),
                semanticScholarKey.isBlank() ? "未配置 S2_API_KEY；无 key 时限流" : "已配置"));
        list.add(new Status("crossref", "Crossref", "METADATA", !crossrefMailto.isBlank(),
                crossrefMailto.isBlank() ? "未配置 CROSSREF_MAILTO（仅影响 polite pool）" : "已配置"));
        list.add(new Status("elsevier", "Elsevier TDM", "FULLTEXT", !elsevierKey.isBlank(),
                elsevierKey.isBlank()
                        ? "未配置 ELSEVIER_API_KEY；需机构开通 TDM"
                        : "已配置 TDM key" + (elsevierInstToken.isBlank() ? "（无 Insttoken）" : " + Insttoken")));
        list.add(new Status("wiley", "Wiley TDM", "FULLTEXT", !wileyTdmToken.isBlank(),
                wileyTdmToken.isBlank() ? "未配置 WILEY_TDM_TOKEN" : "已配置 TDM token"));
        list.add(new Status("manual", "本地 PDF", "MANUAL", true,
                "把 PDF 放进 literature/field-<session>/ 后调用 ingest"));
        return list;
    }

    /** Providers that can actually be used right now. */
    public List<TdmProvider> tdmProviders() {
        List<TdmProvider> providers = new ArrayList<>();
        if (!elsevierKey.isBlank()) {
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("X-ELS-APIKey", elsevierKey);
            if (!elsevierInstToken.isBlank()) {
                headers.put("X-ELS-Insttoken", elsevierInstToken);
            }
            headers.put("Accept", "application/pdf");
            providers.add(new TdmProvider("elsevier", "Elsevier TDM",
                    "https://api.elsevier.com/content/article/doi/{doi}"
                            + "?httpAccept=application/pdf", headers));
        }
        if (!wileyTdmToken.isBlank()) {
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("Wiley-TDM-Client-Token", wileyTdmToken);
            providers.add(new TdmProvider("wiley", "Wiley TDM",
                    "https://api.wiley.com/onlinelibrary/tdm/v1/articles/{doi}", headers));
        }
        return providers;
    }

    /** Whether a source name is configured; used for gating messages. */
    public boolean configured(String key) {
        return statuses().stream()
                .anyMatch(status -> status.key().equals(key) && status.configured());
    }
}
