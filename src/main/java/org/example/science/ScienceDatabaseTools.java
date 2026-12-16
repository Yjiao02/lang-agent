package org.example.science;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * Public biomedical database tools. PubChem and ChEMBL answer different
 * questions and are kept separate so the goal planner can choose by data type
 * instead of treating "biomedical database" as one source.
 */
@Component("scienceDatabaseTools")
public class ScienceDatabaseTools {

    private final PubChemClient pubChem;
    private final ChEMBLClient chembl;

    public ScienceDatabaseTools(PubChemClient pubChem, ChEMBLClient chembl) {
        this.pubChem = pubChem;
        this.chembl = chembl;
    }

    @Tool(name = "lookupCompoundInPubChem", value = {
            "Look up a compound in PubChem for identity, CID, molecular formula, molecular weight,",
            "SMILES, and InChIKey. Use for chemical structure/identity/property questions, not as",
            "a substitute for clinical literature or drug-label evidence."
    })
    public String lookupCompoundInPubChem(
            @P("Compound name, synonym, or identifier query accepted by PubChem") String name) {
        if (name == null || name.isBlank()) {
            return "compound name is required";
        }
        Optional<PubChemCompound> result = pubChem.findCompound(name.trim());
        if (result.isEmpty()) {
            return "No PubChem compound record found for '" + name.trim()
                    + "' (or the PubChem service was unavailable).";
        }
        PubChemCompound c = result.get();
        return "source=PubChem\n"
                + "nameQuery=" + name.trim() + "\n"
                + "cid=" + c.cid() + "\n"
                + "iupacName=" + c.iupacName() + "\n"
                + "molecularFormula=" + c.molecularFormula() + "\n"
                + "molecularWeight=" + c.molecularWeight() + "\n"
                + "canonicalSmiles=" + c.canonicalSmiles() + "\n"
                + "isomericSmiles=" + c.isomericSmiles() + "\n"
                + "inchiKey=" + c.inchiKey();
    }

    @Tool(name = "findBioactivityInChEMBL", value = {
            "Find a molecule and its curated target bioactivity records in ChEMBL.",
            "Use for IC50/Ki/EC50, pChEMBL, assay target, organism, and ChEMBL molecule/assay IDs."
    })
    public String findBioactivityInChEMBL(
            @P("Molecule, drug, or compound name") String name,
            @P("Maximum number of activity rows, 1-20") int maxRecords) {
        if (name == null || name.isBlank()) {
            return "molecule name is required";
        }
        Optional<ChEMBLMolecule> molecule = chembl.findBestMolecule(name.trim());
        if (molecule.isEmpty()) {
            return "No ChEMBL molecule found for '" + name.trim()
                    + "' (or the ChEMBL service was unavailable).";
        }
        ChEMBLMolecule m = molecule.get();
        List<ChEMBLActivity> activities = chembl.activities(
                m.chemblId(), Math.min(Math.max(maxRecords, 1), 20));
        StringBuilder out = new StringBuilder();
        out.append("source=ChEMBL\n")
                .append("moleculeName=").append(name.trim()).append("\n")
                .append("chemblId=").append(m.chemblId()).append("\n")
                .append("preferredName=").append(m.preferredName()).append("\n")
                .append("moleculeType=").append(m.moleculeType()).append("\n")
                .append("maxPhase=").append(m.maxPhase()).append("\n")
                .append("canonicalSmiles=").append(m.canonicalSmiles()).append("\n")
                .append("activities:\n");
        if (activities.isEmpty()) {
            out.append("- no activity records returned\n");
        }
        for (ChEMBLActivity a : activities) {
            out.append("- target=").append(a.targetName())
                    .append(" | type=").append(a.standardType())
                    .append(" | value=").append(a.relation()).append(a.value())
                    .append(" ").append(a.units())
                    .append(" | pChEMBL=").append(a.pchemblValue() == null ? "?" : a.pchemblValue())
                    .append(" | organism=").append(a.organism())
                    .append(" | assay=").append(a.assayId())
                    .append("\n");
        }
        return out.toString().trim();
    }
}
