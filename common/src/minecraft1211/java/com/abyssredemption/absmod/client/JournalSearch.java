package com.abyssredemption.absmod.client;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Search only known journal rows. A number may also name a real, unindexed handbook page. */
final class JournalSearch {
    private static final Pattern PAGE = Pattern.compile("(?:#|p\\.?|page|第)?\\s*([0-9]+)\\s*页?");
    private static final Pattern SPACE = Pattern.compile("\\s+");

    record Hit(int chapter, int row, int page) {}
    record Note(Hit hit, String names, String tags, String body) {
        Note {
            names = fold(names);
            tags = fold(tags);
            body = fold(body);
        }

        int rank(String query, String[] terms) {
            // A topic and its entry together outrank a coincidental name in another chapter.
            if (names.contains(query)) return tags.contains(query) ? 0 : 1;
            if (tags.contains(query)) return 2;
            int rank = 3;
            for (var term : terms) {
                if (names.contains(term) || tags.contains(term)) continue;
                if (!body.contains(term)) return -1;
                rank = 4;
            }
            return rank;
        }
    }

    private record Result(Hit hit, int rank) {}

    private JournalSearch() {}

    private static String fold(String value) {
        String text = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return SPACE.matcher(text.strip()).replaceAll(" ");
    }

    static List<Hit> select(List<Note> notes, String raw, int lastPage) {
        String query = fold(raw);
        var number = PAGE.matcher(query);
        if (number.matches()) {
            int page;
            try {
                page = Integer.parseInt(number.group(1));
            } catch (NumberFormatException invalid) {
                return List.of();
            }
            if (page < 1 || page > lastPage) return List.of();
            var links = notes.stream().map(Note::hit).filter(hit -> hit.page() == page).toList();
            return links.isEmpty() ? List.of(new Hit(-1, -1, page)) : links;
        }
        if (query.startsWith("#")) return List.of();
        var terms = query.split(" ");
        var results = new ArrayList<Result>();
        for (var note : notes) {
            if (note.hit.page() < 1 || note.hit.page() > lastPage) continue;
            int rank = note.rank(query, terms);
            if (rank >= 0) results.add(new Result(note.hit(), rank));
        }
        // List.sort is stable, so shared pages keep the journal's original chapter and entry order.
        results.sort(Comparator.comparingInt(Result::rank));
        return results.stream().map(Result::hit).toList();
    }
}
