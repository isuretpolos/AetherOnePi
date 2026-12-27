package de.isuret.polos.aopi.analysis;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnalysisSummaryTest {

    @Test
    void hidesSummaryUntilEitherColumnHasData() {
        AnalysisSummary summary = new AnalysisSummary();
        assertFalse(summary.hasData());
        summary.add(null, " ");
        summary.add("", "Unspecified");
        assertFalse(summary.hasData());

        summary.add("PLANT", "");
        assertTrue(summary.hasData());

        AnalysisSummary subfamilyOnly = new AnalysisSummary();
        subfamilyOnly.add("", "Mammalia");
        assertTrue(subfamilyOnly.hasData());
    }

    @Test
    void ranksEachColumnByHitsThenNameAndIncludesMissingValues() {
        AnalysisSummary summary = new AnalysisSummary();
        summary.add("ANIMAL", "Mammalia");
        summary.add("PLANT", " ");
        summary.add("PLANT", " Lamiidae ");
        summary.add("PLANT", "Lamiidae");
        summary.add(null, null);

        assertEquals(List.of(Map.entry("PLANT", 3), Map.entry("ANIMAL", 1), Map.entry("Unspecified", 1)),
                List.copyOf(summary.classifications().entrySet()));
        assertEquals(List.of(Map.entry("Lamiidae", 2), Map.entry("Unspecified", 2), Map.entry("Mammalia", 1)),
                List.copyOf(summary.subfamilies().entrySet()));
    }
}
