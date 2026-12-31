package org.monarchinitiative.hpoannotqc.annotations;

import org.junit.jupiter.api.Test;
import org.monarchinitiative.phenol.ontology.data.TermId;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.monarchinitiative.hpoannotqc.annotations.hpo.HpoFrequencyTermIds.*;

/**
 * Tests that Orphanet entries with the same HPO term are reduced to the one with the highest frequency.
 */
class HighestFrequencyPerTermTest {

    private static final String GAIT_DISTURBANCE = "HP:0001288";
    private static final String PACHYGYRIA = "HP:0001302";

    @Test
    void sameFrequencyKeepsOneEntry() {
        assertEquals(List.of("HP:0001302  HP:0040283"),
                deduplicate(entry(PACHYGYRIA, OCCASIONAL), entry(PACHYGYRIA, OCCASIONAL)));
    }

    @Test
    void highestFrequencyIsKeptInEitherOrder() {
        List<String> expected = List.of("HP:0001288  HP:0040281");
        assertEquals(expected, deduplicate(entry(GAIT_DISTURBANCE, VERY_FREQUENT), entry(GAIT_DISTURBANCE, FREQUENT)));
        assertEquals(expected, deduplicate(entry(GAIT_DISTURBANCE, FREQUENT), entry(GAIT_DISTURBANCE, VERY_FREQUENT)));
    }

    @Test
    void frequencyTermsAreOrdered() {
        List<TermId> ascending = List.of(VERY_RARE, OCCASIONAL, FREQUENT, VERY_FREQUENT, OBLIGATE);
        for (int i = 1; i < ascending.size(); i++) {
            assertEquals(List.of(PACHYGYRIA + "  " + ascending.get(i).getValue()),
                    deduplicate(entry(PACHYGYRIA, ascending.get(i - 1)), entry(PACHYGYRIA, ascending.get(i))));
        }
    }

    @Test
    void otherTermsAndTheirOrderStay() {
        assertEquals(List.of("HP:0001288  HP:0040281", "HP:0001302  HP:0040283"),
                deduplicate(entry(GAIT_DISTURBANCE, FREQUENT), entry(PACHYGYRIA, OCCASIONAL),
                        entry(GAIT_DISTURBANCE, VERY_FREQUENT)));
    }

    @Test
    void negatedEntryIsNotMergedWithPositiveEntry() {
        assertEquals(List.of("HP:0001302 NOT ", "HP:0001302  HP:0040284"),
                deduplicate(entry(PACHYGYRIA, EXCLUDED), entry(PACHYGYRIA, VERY_RARE), entry(PACHYGYRIA, EXCLUDED)));
    }

    private static HpoAnnotationEntry entry(String hpoId, TermId frequency) {
        return HpoAnnotationEntry.fromOrphaData("ORPHA:101001", "Test disease", hpoId, "Test term", frequency,
                "ORPHA:orphadata[2026-12-09]");
    }

    private static List<String> deduplicate(HpoAnnotationEntry... entries) {
        return new HpoAnnotationModel("ORPHA:101001", List.of(entries)).withHighestFrequencyPerTerm()
                .getEntryList().stream()
                .map(e -> String.join(" ", e.getPhenotypeId().getValue(), e.getNegation(), e.getFrequencyModifier()))
                .collect(Collectors.toList());
    }
}
