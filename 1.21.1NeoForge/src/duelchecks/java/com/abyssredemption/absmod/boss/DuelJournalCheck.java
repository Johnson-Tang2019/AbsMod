package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.DuelRecords.Summary;
import com.abyssredemption.absmod.network.DuelHintPayload.Cue;
import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.network.Filterable;

/** Offline navigation, data extremes and default font estimate. Client layout requires a game run. */
public final class DuelJournalCheck {
    private static final String PREFIX = "guide.absmod.duel.";
    private static final List<String> IDS = List.of("hare_draw", "wing_cast", "fox_reload", "hart_return");
    private static final Summary[] CASES = {null, new Summary(0, 0, 0), new Summary(1, 0, 0),
            new Summary(Integer.MAX_VALUE, 5999, 6000)};
    private static final int[] WIDTHS = new int[128];
    private static final Set<String> USED = new HashSet<>();
    private static int maxRows, maxWidth;

    private static void check(boolean valid, String detail) {
        if (!valid) throw new AssertionError(detail);
    }

    private static Map<String, String> language(Path file) throws IOException {
        var entries = new HashMap<String, String>();
        try (var input = new JsonReader(Files.newBufferedReader(file))) {
            input.beginObject();
            while (input.hasNext()) {
                var name = input.nextName();
                check(entries.putIfAbsent(name, input.nextString()) == null, "duplicate " + name);
            }
            input.endObject();
        }
        return entries;
    }

    private static void widths(Path resources) throws IOException {
        try (var jar = new ZipFile(resources.toFile());
             var in = jar.getInputStream(jar.getEntry("assets/minecraft/textures/font/ascii.png"))) {
            var image = ImageIO.read(in);
            check(image.getWidth() == 128 && image.getHeight() == 128, "unexpected font size");
            WIDTHS[32] = 4;
            for (int c = 33; c < 127; c++) {
                for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
                    if ((image.getRGB(c % 16 * 8 + x, c / 16 * 8 + y) >>> 24) != 0)
                        WIDTHS[c] = Math.max(WIDTHS[c], x + 2);
                }
                check(WIDTHS[c] > 0, "missing glyph " + c);
            }
        }
    }

    private static int width(String line) {
        return line.codePoints().map(c -> c < 128 ? WIDTHS[c] : 9).sum();
    }

    private static String render(Component part, Map<String, String> lang, List<Integer> links) {
        var event = part.getStyle().getClickEvent();
        if (event != null) {
            check(event.getAction() == ClickEvent.Action.CHANGE_PAGE, "non-page click");
            links.add(Integer.parseInt(event.getValue()));
        }
        var value = new StringBuilder();
        if (part.getContents() instanceof PlainTextContents text) {
            value.append(text.text());
        } else if (part.getContents() instanceof TranslatableContents tr) {
            var key = tr.getKey();
            if (key.startsWith(PREFIX)) USED.add(key);
            var format = lang.get(key);
            check(format != null && !format.isBlank(), "missing " + key);
            check(format.chars().filter(c -> c == '%').count() == tr.getArgs().length, "arguments " + key);
            value.append(String.format(Locale.ROOT, format, tr.getArgs()));
        } else throw new AssertionError("unexpected content");
        for (var sibling : part.getSiblings()) value.append(render(sibling, lang, links));
        return value.toString();
    }

    private static void layout(Map<String, String> lang, int mask) {
        var states = new HashMap<String, Summary>();
        for (int i = 0; i < IDS.size(); i++) states.put(IDS.get(i), CASES[mask >> (2 * i) & 3]);
        var pages = new ArrayList<Filterable<Component>>();
        var existing = Filterable.passThrough((Component) Component.literal("old"));
        for (int i = 0; i < 42; i++) pages.add(existing);
        DuelJournal.addPages(pages, id -> {
            check(states.containsKey(id), "wrong id " + id);
            return states.get(id);
        });
        check(pages.size() == 47 && pages.subList(0, 42).stream().allMatch(page -> page == existing), "old pages");
        String index = null;
        for (int i = -1; i < 4; i++) {
            var links = new ArrayList<Integer>();
            String value = render(pages.get(i + 43).raw(), lang, links);
            var lines = value.split("\n", -1);
            check(lines.length <= 14, "height " + value);
            maxRows = Math.max(maxRows, lines.length);
            for (var line : lines) {
                int px = width(line);
                check(px <= 114 && !line.isBlank(), "width " + px + " " + line);
                maxWidth = Math.max(maxWidth, px);
            }
            if (i == -1) {
                check(links.equals(List.of(44, 45, 46, 47, 1, 24)), "index " + links);
                index = value;
                continue;
            }
            check(links.equals(List.of(43, i + 3, i + 15)), "details " + links);
            var id = IDS.get(i);
            var score = states.get(id);
            String title = lang.get(PREFIX + "title." + id);
            String prefix = score == null ? "? " : score.wins() == 0 ? "- " : "+ ";
            check(index.contains(prefix + title) && lines[0].equals(title)
                    && value.contains(lang.get(PREFIX + "tips." + id)), id);
            if (score == null || score.wins() == 0) {
                check(value.contains(lang.get(PREFIX + (score == null ? "unreadable" : "empty"))), "empty " + id);
            } else {
                check(value.contains(lang.get(PREFIX + "wins").formatted(score.wins()))
                        && value.contains(lang.get(PREFIX + "best").formatted(score.best()))
                        && value.contains(lang.get(PREFIX + "last").formatted(score.last())), "wrong record");
            }
        }
    }

    private static void hints(Map<String, String> lang, String name) {
        int widest = 0;
        var expected = new HashSet<String>();
        for (var cue : Cue.values()) {
            if (cue == Cue.OFF) continue;
            String value = lang.get(cue.key());
            check(expected.add(cue.key()) && value != null && !value.isBlank() && !value.contains("%")
                    && value.lines().count() == 1 && width(value) <= 290, "invalid hint " + cue.key());
            widest = Math.max(widest, width(value));
        }
        check(expected.size() == 12 && lang.keySet().stream().filter(k -> k.startsWith("hud.absmod.duel."))
                .allMatch(expected::contains), "unexpected hint keys " + name);
        String result = lang.get("duel.absmod.result");
        check(result != null && result.chars().filter(c -> c == '%').count() == 4, "missing result arguments");
        String example = result.formatted("Hare", 305, 29, Integer.MAX_VALUE);
        for (String value : List.of("Hare", "305", "29", "2147483647"))
            check(example.contains(value), "missing personal result " + value);
        System.out.println("DUEL_HINT_OK " + name + " cues=" + expected.size() + " maxWidth=" + widest);
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 2 || args.length > 3) throw new IllegalArgumentException("resources.jar languageDir [patchDir]");
        widths(Path.of(args[0]));
        for (String name : List.of("zh_cn.json", "en_us.json")) {
            Map<String, String> lang = language(Path.of(args[1], name));
            Set<String> added = Set.of();
            if (args.length == 3) {
                var patch = language(Path.of(args[2], name));
                added = patch.keySet();
                for (var entry : patch.entrySet()) {
                    check(lang.putIfAbsent(entry.getKey(), entry.getValue()) == null, "overlap " + entry.getKey());
                }
            }
            USED.clear();
            maxRows = maxWidth = 0;
            check(width(lang.get(PREFIX + "open")) <= 36, "long home link");
            for (int mask = 0; mask < 256; mask++) layout(lang, mask);
            check(USED.size() == 18 && (args.length == 2 || USED.equals(added)), "unexpected keys " + name);
            if (args.length == 2) hints(lang, name);
            System.out.println("DUEL_JOURNAL_OK " + name + " keys=" + USED.size()
                    + " layouts=256 pages=1280 maxRows=" + maxRows + " maxWidth=" + maxWidth);
        }
    }
}
