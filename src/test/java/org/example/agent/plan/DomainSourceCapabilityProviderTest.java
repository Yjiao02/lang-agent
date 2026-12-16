package org.example.agent.plan;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DomainSourceCapabilityProviderTest {

    @Test
    void catalogDistinguishesImplementedAndUnavailableDomainSources() {
        CapabilityRegistry registry = new CapabilityRegistry(
                List.of(new DomainSourceCapabilityProvider(true)));

        Capability pubchem = registry.find("source.pubchem").orElseThrow();
        Capability chembl = registry.find("source.chembl").orElseThrow();
        Capability reaxys = registry.find("source.reaxys").orElseThrow();
        Capability scifinder = registry.find("source.scifinder").orElseThrow();
        Capability drugbank = registry.find("source.drugbank").orElseThrow();
        Capability scholar = registry.find("literature.search_google_scholar").orElseThrow();
        Capability scholarPatents = registry.find("patents.search_google_scholar").orElseThrow();
        Capability xmol = registry.find("source.xmol_literature_patents").orElseThrow();

        assertTrue(pubchem.available());
        assertTrue(pubchem.toolNames().contains("lookupCompoundInPubChem"));
        assertTrue(chembl.available());
        assertTrue(chembl.description().toLowerCase().contains("bioactivity"));
        assertFalse(reaxys.available());
        assertFalse(scifinder.available());
        assertFalse(drugbank.available());
        assertTrue(reaxys.description().toLowerCase().contains("reaction"));
        assertTrue(drugbank.description().toLowerCase().contains("interaction"));
        assertTrue(scholar.available());
        assertTrue(scholar.toolNames().contains("searchGoogleScholar"));
        assertFalse(scholarPatents.available());
        assertFalse(xmol.available());
        assertTrue(xmol.description().toLowerCase().contains("patent"));
    }
}
