// Share one Arabic folding policy between indexing, search queries and quote anchors.
package com.arabicquest.service;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

public final class ArabicBookIndex {
    private static final Pattern MARKS = Pattern.compile("[\\p{M}\\u0640\\u200B-\\u200F\\uFEFF]");
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private final Map<String, List<Integer>> postings = new TreeMap<>();

    public static String normalize(String text) {
        String plain = MARKS.matcher(Normalizer.normalize(text, Normalizer.Form.NFKD)).replaceAll("")
                .replace('ة', 'ه').replace('ى', 'ي').replace('ٱ', 'ا').toLowerCase(Locale.ROOT);
        return SEPARATORS.matcher(plain).replaceAll(" ").trim();
    }

    private static Set<String> tokens(String text) {
        String normalized = normalize(text);
        return normalized.isEmpty() ? Set.of() : new LinkedHashSet<>(Arrays.asList(normalized.split(" ")));
    }

    void add(int chunkId, String text) {
        for (String token : tokens(text)) {
            postings.computeIfAbsent(token, ignored -> new ArrayList<>()).add(chunkId);
        }
    }

    Map<String, List<Integer>> postings() { return postings; }

    public static List<Integer> search(Map<String, List<Integer>> index, String query) {
        Set<Integer> hits = null;
        for (String token : tokens(query)) {
            List<Integer> ids = index.getOrDefault(token, List.of());
            if (hits == null) hits = new LinkedHashSet<>(ids);
            else hits.retainAll(new HashSet<>(ids));
            if (hits.isEmpty()) break;
        }
        return hits == null ? List.of() : List.copyOf(hits);
    }
}
