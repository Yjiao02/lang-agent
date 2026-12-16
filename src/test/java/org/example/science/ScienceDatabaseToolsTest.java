package org.example.science;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class ScienceDatabaseToolsTest {

    @Test
    void pubChemClientMapsCompoundAndToolAddsProvenance() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://pubchem.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://pubchem.test/rest/pug/compound/name/aspirin/property/"
                        + "IUPACName,MolecularFormula,MolecularWeight,CanonicalSMILES,"
                        + "IsomericSMILES,InChIKey/JSON"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"PropertyTable":{"Properties":[{
                          "CID":2244,
                          "IUPACName":"2-acetyloxybenzoic acid",
                          "MolecularFormula":"C9H8O4",
                          "MolecularWeight":"180.16",
                          "CanonicalSMILES":"CC(=O)OC1=CC=CC=C1C(=O)O",
                          "IsomericSMILES":"CC(=O)OC1=CC=CC=C1C(=O)O",
                          "InChIKey":"BSYNRYMUTXBXSQ-UHFFFAOYSA-N"
                        }]}}
                        """, MediaType.APPLICATION_JSON));

        PubChemClient client = new PubChemClient(builder.build());
        ScienceDatabaseTools tools = new ScienceDatabaseTools(client, null);
        String result = tools.lookupCompoundInPubChem("aspirin");

        server.verify();
        assertTrue(result.contains("source=PubChem"));
        assertTrue(result.contains("cid=2244"));
        assertTrue(result.contains("molecularFormula=C9H8O4"));
        assertTrue(result.contains("inchiKey=BSYNRYMUTXBXSQ-UHFFFAOYSA-N"));
    }

    @Test
    void chemblClientMapsBioactivityAndSortsByPchembl() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://chembl.test");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(
                        "https://chembl.test/chembl/api/data/molecule/search.json?q=aspirin&limit=5"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"molecules":[{
                          "molecule_chembl_id":"CHEMBL25",
                          "pref_name":"ASPIRIN",
                          "molecule_type":"Small molecule",
                          "max_phase":"4.0",
                          "first_approval":1899,
                          "molecule_structures":{"canonical_smiles":"CC(=O)OC1=CC=CC=C1C(=O)O"}
                        }]}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(
                        "https://chembl.test/chembl/api/data/activity.json?molecule_chembl_id=CHEMBL25&limit=10"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"activities":[
                          {"target_pref_name":"Cyclooxygenase-1","standard_type":"IC50",
                           "standard_relation":"=","standard_value":"100","standard_units":"nM",
                           "pchembl_value":7.0,"assay_organism":"Homo sapiens","assay_chembl_id":"CHEMBL123"},
                          {"target_pref_name":"Cyclooxygenase-2","standard_type":"IC50",
                           "standard_relation":"=","standard_value":"10","standard_units":"nM",
                           "pchembl_value":8.0,"assay_organism":"Homo sapiens","assay_chembl_id":"CHEMBL456"}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        ChEMBLClient client = new ChEMBLClient(builder.build());
        ScienceDatabaseTools tools = new ScienceDatabaseTools(null, client);
        String result = tools.findBioactivityInChEMBL("aspirin", 10);

        server.verify();
        assertTrue(result.contains("source=ChEMBL"));
        assertTrue(result.contains("chemblId=CHEMBL25"));
        assertTrue(result.contains("preferredName=ASPIRIN"));
        assertTrue(result.indexOf("CHEMBL456") < result.indexOf("CHEMBL123"),
                "higher pChEMBL activity should be listed first");
    }
}
