package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.commission.JourneyLog;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** One screen's local vocabulary. Only open handbook text and public topic labels are searchable. */
final class JournalLexicon {
    private final Map<String, String> chinese;
    private final Map<String, String> english;

    JournalLexicon(ResourceManager resources) {
        chinese = read(resources, "zh_cn");
        english = read(resources, "en_us");
    }

    private static Map<String, String> read(ResourceManager resources, String code) {
        var words = new HashMap<String, String>();
        var path = ResourceLocation.fromNamespaceAndPath("absmod", "lang/" + code + ".json");
        for (var resource : resources.getResourceStack(path)) {
            try (var stream = resource.open()) {
                Language.loadFromJson(stream, (key, value) -> {
                    if (key.startsWith("journey.absmod.") || key.startsWith("guide.absmod.page.")
                            || key.startsWith("guide.absmod.journal.tags.")
                            || (key.startsWith("advancement.absmod.") && key.endsWith(".title"))) words.put(key, value);
                });
            } catch (IOException | RuntimeException failure) {
                // A malformed optional translation must not prevent reading the current language.
                LogUtils.getLogger().warn("Could not index field notes from {}", path, failure);
            }
        }
        return words;
    }

    private String terms(String key) {
        String local = I18n.exists(key) ? I18n.get(key) : "";
        return local + " " + chinese.getOrDefault(key, "") + " " + english.getOrDefault(key, "");
    }

    List<JournalSearch.Note> index(List<List<JourneyLog.Entry>> topics, List<String> pages) {
        var notes = new ArrayList<JournalSearch.Note>();
        for (int chapter = 0; chapter < topics.size(); chapter++) {
            String heading = terms("journey.absmod.chapter." + chapter)
                    + " " + terms("journey.absmod.tabs.title." + chapter);
            var entries = topics.get(chapter);
            for (int row = 0; row < entries.size(); row++) {
                var entry = entries.get(row);
                int page = entry.page();
                if (page < 1 || page > pages.size()) continue;
                String prefix = "journey.absmod." + entry.key();
                String title = terms("advancement.absmod." + entry.key() + ".title");
                String tags = terms("guide.absmod.journal.tags." + entry.key());
                String action = terms(prefix + ".action");
                String body = pages.get(page - 1) + " " + terms("guide.absmod.page." + page);
                notes.add(new JournalSearch.Note(new JournalSearch.Hit(chapter, row, page),
                        terms(prefix + ".name") + " " + title + " " + tags, action + " " + heading, body));
            }
        }
        return List.copyOf(notes);
    }
}
