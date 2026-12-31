package test.local.absfield;

import com.abyssredemption.absmod.client.GuideCompanionScreen;
import com.abyssredemption.absmod.client.GuideRecipeScreen;
import com.abyssredemption.absmod.client.GuideRouteScreen;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Drive only real book controls. All controlled inventory changes happen after closing the previous book. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class CompanionField extends RouteProbe {
    private static final String PREFIX = "guide.absmod.companion.";
    private static final List<Integer> SHORTCUTS = List.of(1, 113, 159, 161, 101, 191, 147, 104, 209, 158, 167, 173,
            160, 227, 72, 109);
    private static final String[] HAND = {"empty", "paper", "amethyst", "feather", "compass", "spyglass",
            "crystal", "map", "flint", "lantern", "lens", "file", "geode", "opal", "cherries", "rose_gold"};
    private static final List<Integer> START = List.of(2, 13, 113);
    private static final List<Integer> CRAFT = List.of(2, 13, 113, 117);
    private final CompanionInventory inventory = new CompanionInventory();
    private int pending = -1;
    private Throwable frameFailure;

    public CompanionField() {
        super("companion");
        NeoForge.EVENT_BUS.addListener(this::rendered);
        sample("fresh", START, false);
        shortcuts();
        closeBook();
        sample("shards", START, true);
        read(0, 2);
        closeBook();
        sample("mixed", CRAFT, true);
        pattern(1);
        closeBook();
        sample("stocked", CRAFT, true);
        pattern(0);
        closeBook();
        sample("revoked", START, false);
        closeBook();
        sample("blade", List.of(108, 141, 13, 113), false);
        read(1, 141);
        closeBook();
        sample("plan", List.of(159, 108, 141, 13), false);
        read(0, 159);
        closeBook();
        sample("pin", List.of(129, 159, 108, 141), false);
        read(0, 129);
        closeBook();
        act("no extra costs", 1, mc -> server(mc, inventory::finish));
        finish("snapshots=8 offhands=" + SHORTCUTS.size() + " recipes=2 workbench=1");
    }

    private static Component words(String part, Object... args) {
        return Component.translatable(PREFIX + part, args);
    }

    private static GuideCompanionScreen menu(Minecraft mc) {
        check(mc.screen instanceof GuideCompanionScreen, "Expected suggestions, got " + mc.screen);
        return (GuideCompanionScreen) mc.screen;
    }

    private static void action(Minecraft mc, int index, Component expected) {
        var actual = menu(mc).visibleActions().get(index).getString();
        check(!actual.isBlank() && !actual.contains("absmod.") && actual.equals(expected.getString()),
                "Row " + index + " action " + actual + " expected " + expected.getString());
    }

    private static void rows(Minecraft mc, List<Integer> expected) {
        var screen = menu(mc);
        int limit = screen.width - mc.font.width(Component.translatable("menu.savingLevel")) - 2;
        int top = screen.height - 35;
        for (var b : buttons(mc)) {
            int right = b.getX() + b.getWidth();
            boolean shared = b.getY() < top + mc.font.lineHeight && b.getY() + b.getHeight() > top;
            check(b.getX() >= 0 && right <= screen.width && (!shared || right <= limit),
                    "Unsafe suggestion button " + b.getMessage().getString() + " right=" + right + " limit=" + limit);
        }
        check(expected.equals(screen.visiblePages()) && expected.size() == screen.visibleActions().size(),
                "Displayed pages " + screen.visiblePages() + " expected " + expected);
        for (var text : screen.visibleActions())
            check(!text.getString().isBlank() && !text.getString().contains("absmod."), "Untranslated row " + text);
    }

    private static void suggestions(Minecraft mc) {
        openRoutes(mc);
        check(named(mc, "guide.absmod.next.open").active, "Suggestions not enabled");
        panel(mc, 49, 205);
        rows(mc, START);
    }

    private void sample(String name, List<Integer> pages, boolean learned) {
        if (!name.equals("fresh")) {
            act("setup " + name, 9, mc -> {
                check(mc.screen == null, "Previous book not closed");
                server(mc, p -> inventory.prepare(p, name));
            });
            openGuide(false);
        }
        act("suggestions " + name, 2, mc -> {
            check(mc.screen == book && mc.player.getRecipeBook().contains(CompanionInventory.HEART) == learned,
                    "Missing or stale recipe unlock at " + name);
            openRoutes(mc);
            panel(mc, 49, 205);
            rows(mc, pages);
            switch (name) {
                case "fresh" -> action(mc, 0, words("need", Items.DIAMOND_SWORD.getDescription(), 1));
                case "shards" -> action(mc, 0, words("need", Items.AMETHYST_SHARD.getDescription(), 1));
                case "mixed", "stocked" -> {
                    action(mc, 0, words("forge"));
                    action(mc, 3, words(name.equals("mixed") ? "recipe.one" : "recipe.ready"));
                }
                case "revoked" -> action(mc, 0, words("forge"));
                case "blade" -> {
                    action(mc, 0, words("points", 4));
                    action(mc, 1, words("build"));
                }
                case "plan" -> action(mc, 0, inventory.planCost);
                case "pin" -> {
                    action(mc, 0, Component.translatable("pin.absmod.hint.lens.amethyst"));
                    action(mc, 1, inventory.planCost);
                }
                default -> throw new AssertionError(name);
            }
            if (pages.equals(START)) {
                var previous = menu(mc);
                previous.keyPressed(GLFW.GLFW_KEY_C, 0, 0);
                check(mc.screen == previous, "C exposed a hidden pattern");
                previous.keyReleased(GLFW.GLFW_KEY_C, 0, 0);
            }
            System.out.println("READ_NEXT_ROWS " + name + " " + menu(mc).visiblePages() + " learned=" + learned);
        });
        photo("rows-" + name);
    }

    private void closeBook() {
        act("return and close", 7, mc -> {
            if (mc.screen instanceof GuideCompanionScreen) {
                key(mc, GLFW.GLFW_KEY_ESCAPE);
                check(mc.screen instanceof GuideRouteScreen, "Esc did not return to routes");
                key(mc, GLFW.GLFW_KEY_ESCAPE);
            }
            check(mc.screen == book, "Original handbook lost");
            book.onClose();
            check(mc.screen == null, "Closing the book left a screen");
        });
    }

    private void read(int row, int target) {
        act("read " + target, 2, mc -> {
            panel(mc, 88, 62 + 36 * row);
            check(mc.screen == book && page(mc) == target, "Suggestion link to " + target);
            System.out.println("READ_NEXT_LINK " + target);
        });
    }

    private static void group(Minecraft mc, int group) {
        int start = group * 5;
        var expected = SHORTCUTS.subList(start, Math.min(start + 5, SHORTCUTS.size()));
        rows(mc, expected);
        for (int i = 0; i < expected.size(); i++) {
            check(named(mc, PREFIX + "hand." + HAND[start + i]).active, "Disabled offhand guide " + (start + i));
            action(mc, i, words("use." + HAND[start + i]));
        }
    }

    private void shortcuts() {
        act("open quick reference", 2, mc -> {
            check(named(mc, "guide.absmod.next.shortcuts").active, "Missing offhand reference");
            panel(mc, 244, 14);
            group(mc, 0);
        });
        photo("hands-1");
        act("next keyboard", 1, mc -> {
            key(mc, GLFW.GLFW_KEY_PAGE_DOWN);
            group(mc, 1);
        });
        photo("hands-2");
        act("third mouse", 1, mc -> {
            panel(mc, 178, 205);
            group(mc, 2);
        });
        photo("hands-3");
        act("last offhand", 1, mc -> {
            key(mc, GLFW.GLFW_KEY_END);
            group(mc, 3);
        });
        photo("hands-4");
        act("return and escape", 1, mc -> {
            key(mc, GLFW.GLFW_KEY_PAGE_UP);
            group(mc, 2);
            key(mc, GLFW.GLFW_KEY_PAGE_UP);
            group(mc, 1);
            panel(mc, 102, 205);
            group(mc, 0);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            rows(mc, START);
            panel(mc, 244, 14);
            panel(mc, 221, 205);
            rows(mc, START);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            check(mc.screen instanceof GuideRouteScreen, "Did not return to themes");
            panel(mc, 49, 205);
            rows(mc, START);
        });
        for (int i = 0; i < SHORTCUTS.size(); i++) shortcut(i);
    }

    private void shortcut(int index) {
        act("offhand " + HAND[index], 1, mc -> {
            panel(mc, 244, 14);
            int current = SHORTCUTS.indexOf(menu(mc).visiblePages().getFirst());
            check(current >= 0 && current % 5 == 0, "Invalid quick reference offset");
            for (int i = current / 5; i < index / 5; i++) panel(mc, 178, 205);
            for (int i = current / 5; i > index / 5; i--) panel(mc, 102, 205);
            group(mc, index / 5);
            panel(mc, 88, 59 + 28 * (index % 5));
            check(mc.screen == book && page(mc) == SHORTCUTS.get(index), "Wrong page for " + HAND[index]);
            System.out.println("READ_NEXT_HAND " + HAND[index] + " " + page(mc));
        });
        act("resume after " + HAND[index], 1, CompanionField::suggestions);
    }

    private void pattern(int gap) {
        act("workbench pattern " + gap, 0, mc -> {
            if (gap == 1) panel(mc, 277, 62 + 36 * 3);
            else {
                key(mc, GLFW.GLFW_KEY_END);
                check(menu(mc).getFocused() == named(mc, "item.absmod.resonance_heart"), "Recipe row lost focus");
                key(mc, GLFW.GLFW_KEY_C);
            }
            check(mc.screen instanceof GuideRecipeScreen, "Missing learned recipe");
            pending = gap;
        });
        await("rendered supply", mc -> {
            if (frameFailure != null) throw new AssertionError("Recipe check", frameFailure);
            return pending < 0;
        });
        photo("recipe-" + gap);
        act("return to suggestions", 1, mc -> {
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            rows(mc, CRAFT);
            action(mc, 3, words(gap == 1 ? "recipe.one" : "recipe.ready"));
        });
    }

    private static Object field(Object owner, String key) throws ReflectiveOperationException {
        var member = owner.getClass().getDeclaredField(key);
        member.setAccessible(true);
        return member.get(owner);
    }

    // The recipe widget refreshes its stock while painting. Inspect only its rendered state, never drive a refresh.
    private void rendered(RenderFrameEvent.Post event) {
        if (pending < 0) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || !(mc.screen instanceof GuideRecipeScreen)) return;
        try {
            var holder = (RecipeHolder<?>) field(mc.screen, "holder");
            var supply = field(mc.screen, "supply");
            if (holder == null || supply == null) return;
            check(holder.id().equals(CompanionInventory.HEART) && (int) field(supply, "missing") == pending,
                    "Wrong recipe or gap " + holder.id());
            System.out.println("READ_NEXT_CARD " + holder.id() + " missing=" + pending);
            pending = -1;
        } catch (Throwable error) {
            frameFailure = error;
            pending = -1;
        }
    }
}
