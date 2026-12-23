package org.monarchinitiative.hpoannotqc.annotations;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.monarchinitiative.phenol.io.OntologyLoader;
import org.monarchinitiative.phenol.ontology.data.Ontology;
import org.monarchinitiative.phenol.ontology.data.TermId;

import java.io.File;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PhenotypeDotHpoaLineGeneratorTest {

    private static Ontology ontology;

    @BeforeAll
    static void setUp() {
        ClassLoader cl = PhenotypeDotHpoaLineGeneratorTest.class.getClassLoader();
        File file = new File(cl.getResource("hp.json").getFile());
        ontology = OntologyLoader.loadOntology(file);
    }

    private static HpoAnnotationEntry entry(String hpoId) {
        return new HpoAnnotationEntry(TermId.of("OMIM:600123"), "Test Disease", TermId.of(hpoId), "Test Phenotype",
                "", "", "", "", "", "", "", "PMID:12345678", "TAS", "HPO:probinson[2023-04-01]");
    }

    @Test
    void testSkippedLinesAreCounted() {
        // HP:0001234 is in the test ontology, HP:9999999 is not
        HpoAnnotationModel model = new HpoAnnotationModel("OMIM-600123.tab",
                List.of(entry("HP:0001234"), entry("HP:9999999")));
        PhenotypeDotHpoaLineGenerator generator = new PhenotypeDotHpoaLineGenerator(ontology);
        generator.generateAllLines(List.of(model), List.of(), Map.of());
        assertEquals(1, generator.getSkippedLineCount());
    }

    @Test
    void testNoSkippedLines() {
        HpoAnnotationModel model = new HpoAnnotationModel("OMIM-600123.tab", List.of(entry("HP:0001234")));
        PhenotypeDotHpoaLineGenerator generator = new PhenotypeDotHpoaLineGenerator(ontology);
        generator.generateAllLines(List.of(model), List.of(), Map.of());
        assertEquals(0, generator.getSkippedLineCount());
    }
}
