package com.civicshield.correlation.matching;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class TextSimilarity {

    private TextSimilarity() {
    }

    /** Jaccard similarity of the two word sets, from 0.0 (nothing in common) to 1.0 (same words). */
    public static double jaccard(String a, String b) {
        Set<String> first = tokens(a);
        Set<String> second = tokens(b);
        if (first.isEmpty() || second.isEmpty()) {
            return 0.0;
        }
        Set<String> common = new HashSet<>(first);
        common.retainAll(second);
        Set<String> all = new HashSet<>(first);
        all.addAll(second);
        return (double) common.size() / all.size();
    }

    static Set<String> tokens(String text) {
        Set<String> result = new HashSet<>();
        if (text == null) {
            return result;
        }
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT);
        for (String token : normalized.split("[^\\p{L}\\p{N}]+")) {
            if (!token.isBlank()) {
                result.add(token);
            }
        }
        return result;
    }
}