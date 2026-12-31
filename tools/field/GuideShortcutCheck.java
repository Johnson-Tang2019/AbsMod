package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.commission.JourneyLog;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.client.KeyMapping;
import net.neoforged.neoforge.client.settings.IKeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/** JVM-only shortcut checks against the real NeoForge key bindings, without a keyboard or a running client. */
public final class GuideShortcutCheck {
    private static void check(boolean pass) {
        if (!pass) throw new AssertionError("guide shortcut");
    }

    private static int operations(String locale) throws IOException {
        String file = "/assets/absmod/lang/" + locale + ".json";
        var pages = new ArrayList<String>();
        try (var raw = Objects.requireNonNull(GuideShortcutCheck.class.getResourceAsStream(file), file);
                var text = new InputStreamReader(raw, StandardCharsets.UTF_8)) {
            var words = JsonParser.parseReader(text).getAsJsonObject();
            for (int page = 1; page <= JourneyLog.LAST_GUIDE_PAGE; page++) {
                pages.add(words.get("guide.absmod.page." + page).getAsString());
            }
            var titles = GuideSearch.titles(JourneyLog.PAGES, JourneyLog.Entry::page, JourneyLog.Entry::key,
                    key -> words.has(key) ? words.get(key).getAsString() : key);
            int count = 0;
            for (var group : JourneyLog.PAGES) {
                for (var row : group) {
                    String query = words.get("journey.absmod." + row.key() + ".action").getAsString();
                    check(!query.isBlank() && query.length() <= 80);
                    var hits = GuideSearch.select(pages, query, page -> true, titles);
                    if (hits.stream().filter(hit -> hit.page() == row.page()).count() != 1) {
                        throw new AssertionError(locale + " " + row.key() + " " + query + " " + hits);
                    }
                    if (row.page() >= 233) {
                        check(hits.getFirst().page() == row.page());
                        check(GuideSearch.select(pages.subList(0, 232), query, p -> true, titles).stream()
                                .noneMatch(hit -> hit.page() == row.page()));
                    }
                    ++count;
                }
            }
            return count;
        }
    }

    public static void main(String[] args) throws IOException {
        int cases = 0;
        for (boolean mac : new boolean[]{false, true}) {
            int control = mac ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL;
            for (int mask = 0; mask < 64; ++mask) {
                for (int state = 0; state < 8; ++state) {
                    boolean held = (state & 1) != 0, extra = (state & 2) != 0, focus = (state & 4) != 0;
                    int pressed = mask & 15;
                    boolean allowed = focus && !extra && (pressed == control || pressed == 0 && held);
                    check(GuideShortcut.accepts(mac, mask, held, extra, focus) == allowed);
                    ++cases;
                }
            }
        }
        var swap = new KeyMapping("test.swap", GLFW.GLFW_KEY_F, "test");
        var other = new KeyMapping("test.other", GLFW.GLFW_KEY_R, "test");
        check(!GuideShortcut.conflict(swap, swap));
        check(GuideShortcut.conflict(other, swap));
        other.setKeyModifierAndCode(KeyModifier.CONTROL, other.getKey());
        check(GuideShortcut.conflict(other, swap));
        swap.setKeyModifierAndCode(KeyModifier.CONTROL, swap.getKey());
        check(GuideShortcut.conflict(swap, swap));
        other.setKeyConflictContext(new IKeyConflictContext() {
            @Override public boolean isActive() { return false; }
            @Override public boolean conflicts(IKeyConflictContext context) { return false; }
        });
        check(!GuideShortcut.conflict(other, swap));
        for (int key : List.of(GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_R)) {
            String id = key == GLFW.GLFW_KEY_F ? "key.ftbquests.gui.search" : "key.ftbquests.gui_editor.toggle_crosshairs";
            var local = new KeyMapping(id, KeyConflictContext.GUI, KeyModifier.CONTROL,
                    com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM, key, "test");
            check(!GuideShortcut.conflict(local, swap));
            local.setKeyConflictContext(KeyConflictContext.UNIVERSAL);
            check(GuideShortcut.conflict(local, swap));
        }
        int queries = 0;
        for (String locale : List.of("zh_cn", "en_us")) queries += operations(locale);
        System.out.println("GUIDE_SHORTCUT_PASS modifiers=" + cases + " mappings=9 queries=" + queries);
    }
}
