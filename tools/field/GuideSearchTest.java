package com.abyssredemption.absmod.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** JDK-only tests. Compile beside GuideSearch.java. No world, registries or client classes are needed. */
public final class GuideSearchTest {
    private record Entry(String key, int page) {}

    private static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }

    private static List<Integer> hits(List<String> book, GuideSearch.Titles titles, String query) {
        return GuideSearch.select(book, query, p -> true, titles).stream().map(GuideSearch.Match::page).toList();
    }

    public static void main(String[] args) {
        var pages = new ArrayList<>(Collections.nCopies(226, "General notes\nOther text."));
        pages.set(1, "Plans\nPlan supplies here. First Sample");
        pages.set(116, "Plan supplies\nLeft and right.");
        pages.set(118, "Echoes\nThree seals.");
        pages.set(192, "Treasure\nFirst sample was found.");
        pages.set(202, "织霞节拍\n打中同一个敌怪");
        pages.set(208, "Field Geology\nHold the guide with flint offhand.");
        pages.set(214, "给原件装一门备技\n一枚矿物加六次");
        pages.set(225, "A later release\nNew body.");
        var chapters = new ArrayList<List<Entry>>();
        chapters.add(List.of(new Entry("echoes.first", 119), new Entry("echoes.second", 119)));
        var text = Map.of(
                "journey.absmod.echoes.first.name", "Moon Seal",
                "journey.absmod.echoes.second.name", "Sun Seal",
                "journey.absmod.gun_practice.tempo.name", "双点听拍",
                "journey.absmod.geology.first.name", "First Sample",
                "advancement.absmod.geology.first.title", "Geology · First Sample",
                "journey.absmod.tabs.title.2", "岩页记录",
                "journey.absmod.reserve.fit.name", "初镶",
                "advancement.absmod.reserve.fit.title", "备技 · 初镶",
                "journey.absmod.future.new.name", "New Flight");
        chapters.add(List.of(new Entry("gun_practice.tempo", 203)));
        var old = GuideSearch.titles(chapters, Entry::page, Entry::key, k -> text.getOrDefault(k, k));
        check(hits(pages, old, "双点听拍").equals(List.of(203)), "pre-geology name");
        check(hits(pages, old, "初镶").isEmpty(), "old edition cannot know a future entry");
        chapters.add(List.of(new Entry("geology.first", 209)));
        chapters.add(List.of(new Entry("reserve.fit", 215)));
        chapters.add(List.of(new Entry("future.new", 226)));
        var titles = GuideSearch.titles(chapters, Entry::page, Entry::key, k -> text.getOrDefault(k, k));
        titles.add(117, "Costs", "First steps");
        check(hits(pages, titles, "ＦＩＲＳＴ   sample").equals(List.of(209, 2, 193)), "exact alias first");
        check(hits(pages, titles, "Geology · First Sample").equals(List.of(209)), "advancement title");
        check(hits(pages, titles, "岩页记录 flint").equals(List.of(209)), "topic and page terms");
        check(hits(pages, titles, "双点听拍 敌怪").equals(List.of(203)), "name and page terms");
        check(hits(pages, titles, "备技 · 初镶").equals(List.of(215)), "new chapter");
        check(hits(pages, titles, "new flight").equals(List.of(226)), "future chapter");
        check(hits(pages.subList(0, 220), titles, "new flight").isEmpty(), "shorter open book");
        check(hits(pages, titles, "journey.absmod").isEmpty(), "no untranslated keys");
        check(hits(pages, titles, "seal").equals(List.of(119)), "shared page once");
        check(hits(pages, titles, "sun seal").equals(List.of(119)), "second name on shared page");
        check(hits(pages, titles, "Costs").equals(List.of(117)), "route step");
        check(hits(pages, titles, "PLAN SUPPLIES").equals(List.of(117, 2)), "heading before paragraph");
        check(hits(pages, titles, "#２１５").equals(List.of(215)), "number");
        check(hits(pages, titles, "#99999999999999").isEmpty(), "invalid number");
        check(hits(pages, titles, "").size() == pages.size(), "empty search");
        check(GuideSearch.select(pages, "First Sample", p -> p == 193, titles).getFirst().page() == 193,
                "favorites filter");
        check(GuideSearch.select(pages, "初镶", p -> p != 215, titles).isEmpty(), "hidden favorite");
        var alias = GuideSearch.select(pages, "初镶", p -> true, titles);
        check(alias.equals(GuideSearch.select(pages, "#215", p -> true)), "real page heading and excerpt");
        var switched = GuideSearch.titles(chapters, Entry::page, Entry::key, k -> "Remapped");
        check(hits(pages, switched, "初镶").isEmpty(), "old language absent");
        var tray = List.of(List.of(new Entry("spring_tray.harmony", 238)));
        var full = Collections.nCopies(238, "Guide\nOutside the task wording");
        String action = "journey.absmod.spring_tray.harmony.action";
        for (String command : List.of("染樱并刷满，收双晶", "Tint, chime, take two")) {
            var local = GuideSearch.titles(tray, Entry::page, Entry::key, k -> k.equals(action) ? command : k);
            check(hits(full, local, command).equals(List.of(238)), "localized operation");
            check(hits(full.subList(0, 232), local, command).isEmpty(), "operation past last page");
            check(hits(full, local, action).isEmpty(), "raw operation key");
            check(GuideSearch.select(full, command, p -> p != 238, local).isEmpty(), "filtered operation");
        }
        System.out.println("GUIDE_SEARCH_OK");
    }
}
