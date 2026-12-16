package org.example.agent.plan;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;

import java.util.List;

/**
 * Domain source profiles used by goal decomposition. Availability reflects
 * concrete tool packs in this repository: PubChem and ChEMBL have public REST
 * tools; Reaxys, SciFinder, DrugBank, and PubMed require a separate licensed,
 * authenticated, or not-yet-registered connector.
 */
@Component
public class DomainSourceCapabilityProvider implements CapabilityProvider {

    private final boolean scholarAvailable;

    public DomainSourceCapabilityProvider(
            @Value("${kg.scholar-enabled:true}") boolean scholarAvailable) {
        this.scholarAvailable = scholarAvailable;
    }

    @Override
    public List<Capability> capabilities() {
        return List.of(
                new Capability(
                        "source.pubchem",
                        "PubChem compound lookup",
                        "CHEMICAL_BIOLOGY_DATABASE",
                        "Look up compound identity, CID, structure/SMILES, molecular formula, molecular weight, and InChIKey.",
                        List.of("lookupCompoundInPubChem"),
                        List.of("compoundName"),
                        List.of("cid", "iupacName", "molecularFormula", "molecularWeight", "smiles", "inchiKey"),
                        "PUBLIC_REST_API",
                        false,
                        true,
                        "Best for chemical identity and properties. Not primary clinical or literature evidence; use literature tools for that."),
                new Capability(
                        "source.chembl",
                        "ChEMBL bioactivity lookup",
                        "BIOMEDICAL_DATABASE",
                        "Find curated molecule-target bioactivity records such as IC50, Ki, EC50, pChEMBL, assay target, and organism.",
                        List.of("findBioactivityInChEMBL"),
                        List.of("moleculeName", "maxRecords"),
                        List.of("chemblId", "moleculeMetadata", "activityRecords"),
                        "PUBLIC_REST_API",
                        false,
                        true,
                        "Best for medicinal chemistry and target bioactivity. Not a substitute for synthesis optimization or clinical evidence."),
                new Capability(
                        "source.reaxys",
                        "Reaxys reaction and experimental chemistry search",
                        "CHEMISTRY_DATABASE",
                        "Find reactions, synthesis routes, detailed conditions, yields, catalysts, solvents, patents, and source papers.",
                        List.of("reaxys.lookupReactions"),
                        List.of("reactionQuery", "substructure", "conditions", "filters"),
                        List.of("reactionRecords", "experimentalConditions", "yields", "patentAndPaperCitations"),
                        "LICENSED_OR_USER_AUTHENTICATED_BROWSER",
                        false,
                        false,
                        "Requires an authorized Reaxys subscription via official API/export or an external authenticated-browser tool pack."),
                new Capability(
                        "source.scifinder",
                        "CAS SciFinder reaction and reference search",
                        "CHEMISTRY_DATABASE",
                        "Find CAS-indexed reactions, substances, experimental procedures, retrosynthesis, patents, and references.",
                        List.of("scifinder.lookupReactions"),
                        List.of("reactionQuery", "substanceQuery", "filters"),
                        List.of("substanceRecords", "reactionRecords", "procedures", "citations"),
                        "LICENSED_OR_USER_AUTHENTICATED_BROWSER",
                        false,
                        false,
                        "Requires an authorized CAS SciFinder subscription via official export/API or an external authenticated-browser tool pack."),
                new Capability(
                        "source.drugbank",
                        "DrugBank drug and pharmacology lookup",
                        "BIOMEDICAL_DATABASE",
                        "Find drug-level pharmacology, targets, indications, interactions, metabolizing enzymes, transporters, and approval status.",
                        List.of("drugbank.lookupDrug"),
                        List.of("drugName", "requestedSections"),
                        List.of("drugRecord", "targets", "indications", "interactions", "pharmacology"),
                        "REGISTERED_OR_LICENSED_API",
                        false,
                        false,
                        "Requires the applicable DrugBank license/API credentials; register a concrete tool pack to enable."),
                new Capability(
                        "source.pubmed_europepmc",
                        "Biomedical literature search",
                        "BIOMEDICAL_LITERATURE",
                        "Find biomedical papers, abstracts, and open full text for clinical and biological evidence; use alongside OpenAlex when broader biomedical coverage is needed.",
                        List.of("pubmed.search", "europepmc.search"),
                        List.of("query", "filters"),
                        List.of("citations", "abstracts", "openFullText"),
                        "PUBLIC_API",
                        false,
                        false,
                        "Recommended connector for biomedical literature, not yet registered as a concrete tool pack."),
                new Capability(
                        "literature.search_google_scholar",
                        "Google Scholar publication discovery",
                        "LITERATURE_DISCOVERY",
                        "Discover scholarly publications, citation counts, venues, links, and abstract snippets through the optional Google Scholar sidecar.",
                        List.of("searchGoogleScholar"),
                        List.of("query", "maxResults"),
                        List.of("publicationRecords", "citationCounts", "abstractSnippets", "links"),
                        "PUBLIC_WEB_VIA_OPTIONAL_SIDECAR",
                        false,
                        scholarAvailable,
                        "Current sidecar covers scholarly publications, not patent records or bulk scraping. Keep queries small and respect rate limits."),
                new Capability(
                        "patents.search_google_scholar",
                        "Google Scholar patent discovery",
                        "PATENT_DISCOVERY",
                        "Search Google Scholar's patent-facing UI for patent records, citations, and snippets, then verify against the primary patent.",
                        List.of("browser.read", "browser.run"),
                        List.of("patentQuery", "assignee", "dateRange"),
                        List.of("patentRecords", "patentLinks", "citations", "snippets"),
                        "EXTERNAL_BROWSER_REQUIRED",
                        false,
                        false,
                        "Requires an authorized external browser bridge; the current scholarly sidecar does not cover patent records."),
                new Capability(
                        "source.xmol_literature_patents",
                        "X-MOL literature and patent discovery",
                        "LITERATURE_AND_PATENT_DISCOVERY",
                        "Use X-MOL to discover scientific literature and patents, then verify claims against the primary DOI, publisher page, or patent record.",
                        List.of("xmol.searchLiteraturePatents"),
                        List.of("query", "contentType", "filters"),
                        List.of("literatureRecords", "patentRecords", "links", "snippets"),
                        "EXTERNAL_BROWSER_REQUIRED",
                        false,
                        false,
                        "Requires an external browser web connector; X-MOL pages are dynamic and should be accessed within site terms and rate limits."));
    }
}
