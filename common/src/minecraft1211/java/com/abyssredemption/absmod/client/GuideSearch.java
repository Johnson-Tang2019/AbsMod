package com.abyssredemption.absmod.client;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;

/** Search the localized text actually displayed by the book. Page numbers here are one-based. */
final class GuideSearch {
    record Match(int page, String heading, String excerpt) {}

    private GuideSearch() {}

    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).strip();
    }

    static List<Match> select(List<String> pages, String raw, IntPredicate include) {
        String query = fold(raw);
        boolean byPage = query.startsWith("#") || query.matches("[0-9]+");
        int requested = 0;
        if (byPage) {
            try {
                requested = Integer.parseInt(query.startsWith("#") ? query.substring(1).strip() : query);
            } catch (NumberFormatException invalid) {
                return List.of();
            }
            if (requested < 1 || requested > pages.size()) return List.of();
        }
        var words = byPage || query.isEmpty() ? new String[0] : query.split("\\s+");
        var result = new ArrayList<Match>();
        for (int page = 1; page <= pages.size(); ++page) {
            if ((requested != 0 && requested != page) || !include.test(page)) continue;
            String original = pages.get(page - 1).strip();
            String line = original.replaceAll("\\s+", " ");
            String folded = fold(line);
            int first = Integer.MAX_VALUE;
            for (var word : words) {
                int start = folded.indexOf(word);
                if (start < 0) {
                    first = -1;
                    break;
                }
                first = Math.min(first, start);
            }
            if (first < 0) continue;
            // Older pages are single paragraphs. Use the opening phrase when no heading is present.
            String heading = original.split("[\\r\\n：:]|。|\\. ", 2)[0].strip();
            int body = heading.length();
            if (body >= line.length()) body = 0;
            String excerpt = first != Integer.MAX_VALUE && first > body + 15
                    ? "…" + line.substring(Math.min(first - 6, line.length()))
                    : line.substring(body).replaceFirst("^[：:。. ]+", "");
            result.add(new Match(page, heading, excerpt));
        }
        // Keep page order within a priority. For example, "Plan supplies" should precede "cherry planks".
        if (words.length > 0) result.sort(Comparator.comparingInt(match -> {
            String heading = fold(match.heading());
            if (heading.equals(query)) return 0;
            if (heading.contains(query)) return 1;
            for (var word : words) if (!heading.contains(word)) return 3;
            return 2;
        }));
        return result;
    }
}
