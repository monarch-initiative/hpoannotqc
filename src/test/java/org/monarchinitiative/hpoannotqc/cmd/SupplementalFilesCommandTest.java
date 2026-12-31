package org.monarchinitiative.hpoannotqc.cmd;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Runs the supplemental-files command on a small phenotype.hpoa with two diseases of the gene LMNA:
 * <ul>
 *   <li>OMIM:115200 has Cardiomyopathy (HP:0001638) and does not have Seizure (HP:0001250)</li>
 *   <li>OMIM:176670 has Myocardial infarction (HP:0001658)</li>
 * </ul>
 * Both cardiac terms are descendants of HP:0001626, Abnormality of the cardiovascular system.
 */
class SupplementalFilesCommandTest {

    @TempDir
    static Path dir;

    private static List<String> genesToPhenotype;
    private static List<String> phenotypeToGenes;

    @BeforeAll
    static void runCommand() throws IOException {
        try (InputStream hp = SupplementalFilesCommandTest.class.getResourceAsStream("/hp.json")) {
            assertNotNull(hp);
            Files.copy(hp, dir.resolve("hp.json"));
        }
        Files.write(dir.resolve("phenotype.hpoa"), List.of(
                "#description: \"HPO annotations for rare diseases [2: OMIM; 0: DECIPHER; 0 ORPHANET]\"",
                "#version: 2026-12-09",
                "#tracker: https://github.com/obophenotype/human-phenotype-ontology/issues",
                "#hpo-version: http://purl.obolibrary.org/obo/hp/releases/2026-12-09/hp.json",
                "database_id\tdisease_name\tqualifier\thpo_id\treference\tevidence\tonset\tfrequency\tsex\tmodifier\taspect\tbiocuration",
                hpoaLine("OMIM:115200", "Cardiomyopathy, dilated, 1A", "", "HP:0001638", "3/4"),
                hpoaLine("OMIM:115200", "Cardiomyopathy, dilated, 1A", "NOT", "HP:0001250", ""),
                hpoaLine("OMIM:176670", "Hutchinson-Gilford progeria", "", "HP:0001658", "")));
        Files.write(dir.resolve("mim2gene_medgen"), List.of(
                "#MIM number\tGeneID\ttype\tSource\tMedGenCUI\tComment",
                "115200\t4000\tphenotype\tGeneMap\tC1449563\t-",
                "176670\t4000\tphenotype\tGeneMap\tC0033300\t-"));
        Files.write(dir.resolve("hgnc_complete_set.txt"), List.of(
                "hgnc_id\tsymbol\tname\tlocus_group\tlocus_type\tstatus\tlocation\tlocation_sortable\talias_symbol"
                        + "\talias_name\tprev_symbol\tprev_name\tgene_group\tgene_group_id\tdate_approved_reserved"
                        + "\tdate_symbol_changed\tdate_name_changed\tdate_modified\tentrez_id\tensembl_gene_id",
                "HGNC:6636\tLMNA\tlamin A/C\tprotein-coding gene\tgene with protein product\tApproved\t1q22"
                        + "\t\t\t\t\t\t\t\t\t\t\t\t4000\tENSG00000160789"));
        Files.write(dir.resolve("en_product6.xml"), List.of(
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
                "<JDBOR><DisorderList count=\"0\"></DisorderList></JDBOR>"));

        int exitCode = new CommandLine(new SupplementalFilesCommand())
                .execute("-d", dir.toString(), "-o", dir.toString());
        assertEquals(0, exitCode);
        genesToPhenotype = Files.readAllLines(dir.resolve("genes_to_phenotype.txt"));
        phenotypeToGenes = Files.readAllLines(dir.resolve("phenotype_to_genes.txt"));
    }

    @Test
    void genesToPhenotypeHasPositiveAnnotationWithFrequency() {
        assertEquals(List.of("4000\tLMNA\tHP:0001638\tCardiomyopathy\t3/4\tOMIM:115200"),
                rowsWith(genesToPhenotype, "HP:0001638"));
    }

    @Test
    void negatedAnnotationsAreLeftOut() {
        assertEquals(List.of(), rowsWith(genesToPhenotype, "HP:0001250"));
        assertEquals(List.of(), rowsWith(phenotypeToGenes, "HP:0001250"));
        // Abnormality of the nervous system, an ancestor of Seizure
        assertEquals(List.of(), rowsWith(phenotypeToGenes, "HP:0000707"));
    }

    @Test
    void ancestorTermHasTheDiseasesOfAllDescendants() {
        String term = "HP:0001626\tAbnormality of the cardiovascular system\t4000\tLMNA\t";
        assertEquals(List.of(term + "OMIM:115200", term + "OMIM:176670"),
                rowsWith(phenotypeToGenes, "HP:0001626"));
    }

    private static List<String> rowsWith(List<String> lines, String termId) {
        return lines.stream()
                .filter(line -> List.of(line.split("\t")).contains(termId))
                .sorted()
                .collect(Collectors.toList());
    }

    private static String hpoaLine(String diseaseId, String name, String qualifier, String termId, String frequency) {
        return String.join("\t", diseaseId, name, qualifier, termId, diseaseId, "TAS", "", frequency, "", "", "P",
                "HPO:probinson[2021-06-21]");
    }
}
