package de.isuret.polos.aopi.analysis;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

final class AnalysisSummary {

    private static final String UNSPECIFIED = "Unspecified";

    private final Map<String, Integer> classifications = new HashMap<>();
    private final Map<String, Integer> subfamilies = new HashMap<>();

    void add(String classification, String subfamily) {
        classifications.merge(label(classification), 1, Integer::sum);
        subfamilies.merge(label(subfamily), 1, Integer::sum);
    }

    boolean hasData() {
        return classifications.keySet().stream().anyMatch(name -> !UNSPECIFIED.equalsIgnoreCase(name))
                || subfamilies.keySet().stream().anyMatch(name -> !UNSPECIFIED.equalsIgnoreCase(name));
    }

    Map<String, Integer> classifications() {
        return ranked(classifications);
    }

    Map<String, Integer> subfamilies() {
        return ranked(subfamilies);
    }

    private String label(String value) {
        return value == null || value.isBlank() ? UNSPECIFIED : value.strip();
    }

    private Map<String, Integer> ranked(Map<String, Integer> counts) {
        Map<String, Integer> sorted = new LinkedHashMap<>();
        counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                        .thenComparing(Map.Entry.comparingByKey()))
                .forEachOrdered(entry -> sorted.put(entry.getKey(), entry.getValue()));
        return sorted;
    }
}
