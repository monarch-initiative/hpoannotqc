package org.monarchinitiative.hpoannotqc.annotations;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.monarchinitiative.phenol.base.PhenolRuntimeException;
import org.monarchinitiative.phenol.ontology.data.TermId;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for merging entries that annotate the same HPO term in {@link HpoAnnotationModel}.
 */
class HpoAnnotationModelTest {

    // ============================================================================
    // Merging frequencies
    // ============================================================================

    @ParameterizedTest(name = "{0} is merged to {1}")
    @CsvSource({
            "2/3 5/7,         7/10",
            "0/10 0/4,        0/14",
            "1/2 3/4 5/6,     9/12"
    })
    void testCountsAreAddedUp(String frequencies, String expected) {
        assertEquals(expected, mergedFrequency(frequencies.split(" ")));
    }

    /**
     * An empty frequency does not say how many individuals were examined,
     * so it must not add any to the counts of the other entries.
     */
    @Test
    void testEmptyFrequencyDoesNotAddIndividuals() {
        assertEquals("0/10", mergedFrequency("0/10", ""));
        assertEquals("0/10", mergedFrequency("", "0/10"));
        assertEquals("7/10", mergedFrequency("2/3", "", "5/7", ""));
    }

    @Test
    void testMergedFrequencyIsEmptyIfNoEntryHasOne() {
        assertEquals("", mergedFrequency("", ""));
    }

    /**
     * If only one of the entries has a frequency, there is nothing to add up.
     */
    @ParameterizedTest
    @CsvSource({"HP:0040282", "35%", "3/7"})
    void testOnlyFrequencyIsKeptUnchanged(String frequency) {
        assertEquals(frequency, mergedFrequency(frequency, ""));
        assertEquals(frequency, mergedFrequency("", frequency, ""));
    }

    /**
     * Percentages and frequency terms still count as ten observations if there is something to add up.
     */
    @ParameterizedTest(name = "{0} is merged to {1}")
    @CsvSource({
            "2/3 50%,         7/13",
            "35% 1/4,         5/14",
            "0/5 HP:0040280,  10/15",
            "50% 20%,         7/20"
    })
    void testPercentagesAndTermsCountAsTenObservations(String frequencies, String expected) {
        assertEquals(expected, mergedFrequency(frequencies.split(" ")));
    }

    /**
     * Malformed data must not slip through just because the other entries are empty.
     */
    @ParameterizedTest(name = "\"{0}\" is rejected")
    @ValueSource(strings = {"bogus", " "})
    void testMalformedFrequencyIsRejected(String frequency) {
        assertThrows(PhenolRuntimeException.class, () -> mergedFrequency(frequency, ""));
        assertThrows(PhenolRuntimeException.class, () -> mergedFrequency("", frequency));
    }

    @Test
    void testTermThatIsNotAFrequencyIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> mergedFrequency("HP:0001337", ""));
        assertThrows(IllegalArgumentException.class, () -> mergedFrequency("", "HP:0001337"));
    }

    // ============================================================================
    // Other fields of merged entries
    // ============================================================================

    @Test
    void testAllPublicationsAreKept() {
        HpoAnnotationEntry merged = merge(
                entry("0/10", "PMID:9817917", "PCS", "", ""),
                entry("", "OMIM:222300", "TAS", "", ""));

        assertEquals(Set.of("PMID:9817917", "OMIM:222300"), Set.of(merged.getPublication().split(";")));
        assertEquals("PCS", merged.getEvidenceCode());
    }

    // ============================================================================
    // Entries that must not be merged
    // ============================================================================

    @Test
    void testEntriesForDifferentSexesAreNotMerged() {
        HpoAnnotationModel model = new HpoAnnotationModel("OMIM-600123.tab", List.of(
                entry("1/2", "PMID:1", "PCS", "MALE", ""),
                entry("", "PMID:2", "PCS", "FEMALE", "")));

        assertEquals(2, model.getMergedModel().getNumberOfAnnotations());
    }

    // ============================================================================
    // Helper methods
    // ============================================================================

    private static String mergedFrequency(String... frequencies) {
        List<HpoAnnotationEntry> entries = new ArrayList<>();
        for (String frequency : frequencies) {
            entries.add(entry(frequency, "PMID:" + (entries.size() + 1), "PCS", "", ""));
        }
        return merge(entries.toArray(new HpoAnnotationEntry[0])).getFrequencyModifier();
    }

    private static HpoAnnotationEntry merge(HpoAnnotationEntry... entries) {
        HpoAnnotationModel merged = new HpoAnnotationModel("OMIM-600123.tab", List.of(entries)).getMergedModel();
        assertEquals(1, merged.getNumberOfAnnotations());
        return merged.getEntryList().get(0);
    }

    private static HpoAnnotationEntry entry(String frequency, String publication, String evidence, String sex,
                                            String description) {
        return new HpoAnnotationEntry(
                TermId.of("OMIM:600123"),
                "Test Disease",
                TermId.of("HP:0001337"),
                "Tremor",
                "",
                "",
                frequency,
                sex,
                "",
                "",
                description,
                publication,
                evidence,
                "HPO:probinson[2020-01-01]");
    }
}
