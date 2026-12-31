package com.abyssredemption.absmod.client;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.ToIntFunction;
import java.util.function.UnaryOperator;

/** Search one open book and its public titles. All page numbers are one-based. */
final class GuideSearch {
    record Match(int page, String heading, String excerpt) {}
    private record Ranked(Match match, int rank) {}

    /** Keep the original heading and excerpt even when a journal or route title supplied the match. */
    static final class Titles {
        private final Map<Integer, List<String>> labels = new HashMap<>();

        void add(int page, String... titles) {
            for (String title : titles) {
                if (title == null || title.isBlank()) continue;
                var values = labels.computeIfAbsent(page, ignored -> new ArrayList<>());
                String normalized = fold(title);
                if (!values.contains(normalized)) values.add(normalized);
            }
        }
    }

    private GuideSearch() {}

    private static String fold(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).strip().replaceAll("\\s+", " ");
    }

    private static String translated(UnaryOperator<String> localize, String key) {
        String value = localize.apply(key);
        return key.equals(value) ? "" : value;
    }

    /** Rebuild on screen init so a language change, resource reload or appended chapter cannot leave stale aliases. */
    static <E> Titles titles(List<List<E>> chapters, ToIntFunction<E> page, Function<E, String> key,
                             UnaryOperator<String> localize) {
        var index = new Titles();
        for (int i = 0; i < chapters.size(); i++) {
            String topic = translated(localize, "journey.absmod.tabs.title." + i);
            String tab = translated(localize, "journey.absmod.chapter." + i);
            for (E entry : chapters.get(i)) {
                String id = key.apply(entry);
                index.add(page.applyAsInt(entry), translated(localize, "journey.absmod." + id + ".name"),
                        translated(localize, "journey.absmod." + id + ".action"),
                        translated(localize, "advancement.absmod." + id + ".title"), topic, tab);
            }
        }
        return index;
    }

    static List<Match> select(List<String> pages, String raw, IntPredicate include) {
        return select(pages, raw, include, new Titles());
    }

    static List<Match> select(List<String> pages, String raw, IntPredicate include, Titles titles) {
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
        var words = byPage || query.isEmpty() ? new String[0] : query.split(" ");
        var result = new ArrayList<Ranked>();
        for (int page = 1; page <= pages.size(); ++page) {
            if ((requested != 0 && requested != page) || !include.test(page)) continue;
            String original = pages.get(page - 1).strip();
            String line = original.replaceAll("\\s+", " ");
            String folded = fold(line);
            var aliases = titles.labels.getOrDefault(page, List.of());
            int first = Integer.MAX_VALUE;
            for (var word : words) {
                int start = folded.indexOf(word);
                if (start >= 0) first = Math.min(first, start);
                else if (aliases.stream().noneMatch(value -> value.contains(word))) {
                    first = -1;
                    break;
                }
            }
            if (first < 0) continue;
            // Older pages are single paragraphs. Use the opening phrase when no heading is present.
            String heading = original.split("[\\r\\n：:]|。|\\. ", 2)[0].strip();
            int body = heading.length();
            if (body >= line.length()) body = 0;
            String excerpt = first != Integer.MAX_VALUE && first > body + 15
                    ? "…" + line.substring(Math.min(first - 6, line.length()))
                    : line.substring(body).replaceFirst("^[：:。. ]+", "");
            int rank = words.length == 0 ? 0 : rank(fold(heading), aliases, query, words);
            result.add(new Ranked(new Match(page, heading, excerpt), rank));
        }
        // Stable order within a priority. Shared pages appear once, independent of the number of matching labels.
        if (words.length > 0) result.sort(Comparator.comparingInt(Ranked::rank));
        return result.stream().map(Ranked::match).toList();
    }

    private static int rank(String heading, List<String> aliases, String query, String[] words) {
        if (aliases.contains(query)) return 0;
        if (heading.equals(query)) return 1;
        if (heading.contains(query) || aliases.stream().anyMatch(value -> value.contains(query))) return 2;
        for (var word : words) {
            if (!heading.contains(word) && aliases.stream().noneMatch(value -> value.contains(word))) return 4;
        }
        return 3;
    }
}
