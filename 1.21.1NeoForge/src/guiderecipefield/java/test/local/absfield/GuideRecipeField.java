package test.local.absfield;

import com.abyssredemption.absmod.client.GuideRecipeScreen;
import com.abyssredemption.absmod.client.GuideRouteScreen;
import com.abyssredemption.absmod.client.GuideRoutes;
import java.util.Arrays;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Read real recipe cards, test actual inventory triggers and remove one old control while its screen stays open. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class GuideRecipeField extends RouteProbe {
    private static final String[][] CARDS = {
        {"field_guide", "", "cherry_crystal", "", "resonance_heart", ""},
        {"", "", "", "resonance_heart", "heart_mirror", "aurora_geode"},
        {"blossom_bow", "blossom_staff", "", "", "", ""},
        {"resonance_heart", "", "", "", "", ""},
        {"vein_lens", "", "rose_wayfinder", "", "", "cherry_blossom_lantern"},
        {"", "", "field_guide", "bond_bell", "cat_nest", "gentle_brush"},
        {"", "dew_cherry_cordial", "cherry_tart", "cherry_tea_table", "milkshake_tray", "blossom_spring_stone"},
        {"", "", "", "", "", ""}
    };
    private static final int ALL = (1 << 18) - 1;
    private final RecipeDiscovery audit = new RecipeDiscovery();
    private RecipeViewProbe pending;
    private Throwable failed;
    private CompletableFuture<?> response;

    public GuideRecipeField() {
        super("guide-recipe");
        NeoForge.EVENT_BUS.addListener(this::painted);
        act("initial locked", 2, mc -> {
            openRoutes(mc);
            key(mc, GLFW.GLFW_KEY_5);
            key(mc, GLFW.GLFW_KEY_HOME);
            key(mc, GLFW.GLFW_KEY_C);
        });
        inspect("initial", "vein_lens", 0, false, 0, "01-locked");
        closeBook(4, 0);

        sample("old-guide", 0);
        boolean chinese = "zh_cn".equals(System.getProperty("absmod.testLocale"));
        sample(chinese ? "book" : "cod", 1, chinese ? "minecraft:book" : "minecraft:cod");
        sample("shard", 3, "minecraft:amethyst_shard");
        sample("fruit", 3, "absmod:dew_cherries");
        sample("removed-fruit", 3);
        openGuide(false);
        act("first dessert", 2, mc -> {
            openRoutes(mc);
            key(mc, GLFW.GLFW_KEY_7);
            panel(mc, 278, 105);
        });
        inspect("partial", "cherry_tart", 0, true, -1, "02-tart");
        act("second dessert", 2, mc -> panel(mc, 137, 204));
        inspect("unknown", "blossom_dumplings", 1, false, 0, "03-unknown");
        closeBook(6, 2);

        sample("flower", 7, RecipeDiscovery.FLOWERS[0]);
        sample("crystal", 31, "absmod:cherry_crystal");
        sample("honey", 63, "minecraft:honeycomb");
        sample("six-flowers", 63, RecipeDiscovery.FLOWERS);
        sample("base", 63, "absmod:incense_base");
        for (int i = 0; i < RecipeDiscovery.FLOWERS.length; ++i) {
            sample("incense-" + i, (1 << (7 + i)) - 1, "absmod:incense_base", RecipeDiscovery.FLOWERS[i]);
        }
        sample("cherry-ore", (1 << 14) - 1, "absmod:cherry_ore");
        sample("raw", (1 << 16) - 1, "absmod:raw_rose_gold");
        sample("rose-ore", ALL, "absmod:rose_gold_ore");
        sample("more", ALL, "minecraft:cherry_planks", "minecraft:white_wool", "minecraft:amethyst_block",
                "minecraft:copper_ingot", "absmod:dawn_opal", "absmod:star_tide_crystal");
        sample("removed", ALL);
        openGuide(false);
        act("known recipes", 40, mc -> {
            audit.client(mc, ALL);
            openRoutes(mc);
        });
        photo("00-grid");
        for (int i = 0; i < CARDS.length; ++i) topic(i);
        act("back to text", 2, mc -> {
            key(mc, GLFW.GLFW_KEY_5);
            panel(mc, 120, 57);
            check(mc.screen == book && page(mc) == 129, "Ordinary row no longer opens page 129");
            audit.client(mc, ALL);
        });
        photo("13-page");
        act("close main", 6, mc -> book.onClose());
        sample("untouched", ALL);
        repeatPlanks();
        revoke();
        sample("final", ALL);
        finish("discoveries=18 entries=21 recipes=19");
    }

    private void sample(String label, int expected, String... items) {
        act("supply " + label, 5, mc -> {
            check(mc.screen == null, "Unexpected open screen " + label);
            server(mc, p -> audit.provide(p, items));
        });
        act("audit " + label, 1, mc -> {
            server(mc, p -> audit.inspect(p, label, expected));
            audit.client(mc, expected);
        });
    }

    private void inspect(String name, String path, int index, boolean learned, int gap, String picture) {
        act("observe " + name, 0, mc -> pending = new RecipeViewProbe(name, path, index, learned, gap));
        await("inspect " + name, mc -> {
            if (failed != null) throw new AssertionError("Rendered " + name, failed);
            return pending == null;
        });
        if (picture != null) photo(picture);
    }

    private void painted(RenderFrameEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (pending == null || mc.getOverlay() != null) return;
        try {
            pending.inspect(mc);
        } catch (Throwable problem) {
            failed = problem;
        }
        pending = null;
    }

    private static void row(Minecraft mc, int topic, int step) {
        check(mc.screen instanceof GuideRouteScreen && mc.screen.getFocused() instanceof Button button
                && button.getMessage().equals(GuideRoutes.all().get(topic).steps().get(step).name()),
                "Did not return to " + topic + "/" + step);
    }

    private void closeBook(int topic, int step) {
        act("return and exit", 7, mc -> {
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            row(mc, topic, step);
            panel(mc, 253, 205);
            check(mc.screen == book && page(mc) == 1, "Changed the open text");
            book.onClose();
        });
    }

    private void topic(int i) {
        act("all buttons " + i, 1, mc -> {
            key(mc, GLFW.GLFW_KEY_1 + i);
            check(mc.screen instanceof GuideRouteScreen, "Wrong screen");
            String label = Component.translatable("guide.absmod.recipe.open").getString();
            check(buttons(mc).stream().filter(b -> label.equals(b.getMessage().getString())).count()
                    == Arrays.stream(CARDS[i]).filter(s -> !s.isEmpty()).count(), "Wrong card count " + i);
            for (int j = 0; j < 6; ++j) {
                int x = (mc.screen.width - 308) / 2 + 278, y = (mc.screen.height - 224) / 2 + 57 + 24 * j;
                boolean active = buttons(mc).stream().anyMatch(b -> b.active && b.isMouseOver(x, y)
                        && label.equals(b.getMessage().getString()));
                check(active == !CARDS[i][j].isEmpty(), "Misplaced recipe button " + i + "/" + j);
            }
        });
        if (i == 4) photo("04-buttons");
        for (int j = 0; j < 6; ++j) {
            String path = CARDS[i][j];
            if (path.isEmpty()) continue;
            int step = j;
            String label = "tile-" + i + "-" + j;
            act("open " + label, 1, mc -> panel(mc, 278, 57 + 24 * step));
            String picture = switch (path) {
                case "blossom_bow" -> "05-bow";
                case "vein_lens" -> "06-lens";
                case "rose_wayfinder" -> "07-camp";
                case "cat_nest" -> "08-nest";
                case "gentle_brush" -> "09-brush";
                case "cherry_tea_table" -> "11-table";
                case "blossom_spring_stone" -> "12-spring";
                default -> null;
            };
            inspect(label, path, 0, true, -1, picture);
            if (path.equals("cherry_tart")) {
                act("more sweets", 1, mc -> key(mc, GLFW.GLFW_KEY_PAGE_DOWN));
                inspect("next", "blossom_dumplings", 1, true, -1, "10-dumplings");
                act("previous sweets", 1, mc -> key(mc, GLFW.GLFW_KEY_LEFT));
                inspect("previous", "cherry_tart", 0, true, -1, null);
            }
            act("back " + label, 1, mc -> {
                if (step % 2 == 0) key(mc, GLFW.GLFW_KEY_BACKSPACE);
                else panel(mc, 253, 204);
                row(mc, i, step);
            });
        }
        act("grid", 1, mc -> key(mc, GLFW.GLFW_KEY_ESCAPE));
    }

    private void deliver(String label, Consumer<ServerPlayer> operation) {
        // Submit without blocking the render thread. Book screens can pause a solo world's ticking.
        act(label, 1, mc -> {
            var game = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            response = game.submit(() -> operation.accept(game.getPlayerList().getPlayer(id)));
        });
        await(label + " delivery", mc -> {
            if (!response.isDone()) return false;
            response.join();
            return true;
        });
    }

    private void repeatPlanks() {
        openGuide(false);
        act("nest hotkey", 1, mc -> {
            openRoutes(mc);
            key(mc, GLFW.GLFW_KEY_6);
            key(mc, GLFW.GLFW_KEY_HOME);
            for (int i = 0; i < 4; ++i) key(mc, GLFW.GLFW_KEY_DOWN);
            key(mc, GLFW.GLFW_KEY_C);
        });
        deliver("one oak, two offhand", p -> audit.nest(p, false));
        await("offhand birch", mc -> mc.player.getOffhandItem().is(Items.BIRCH_PLANKS)
                && mc.player.getInventory().getItem(12).is(Items.OAK_PLANKS));
        act("protected offhand", 2, mc -> audit.client(mc, ALL));
        inspect("partial-nest", "cat_nest", 0, true, 2, "14-short");
        deliver("move two birch into inventory", p -> audit.nest(p, true));
        await("inventory birch", mc -> mc.player.getOffhandItem().isEmpty()
                && mc.player.getInventory().getItem(13).is(Items.BIRCH_PLANKS));
        act("protected satisfied", 2, mc -> audit.client(mc, ALL));
        inspect("full-nest", "cat_nest", 0, true, 0, "15-enough");
        closeBook(5, 4);
        sample("removed-nest", ALL);
    }

    private void revoke() {
        openGuide(false);
        act("open dessert control", 1, mc -> {
            openRoutes(mc);
            key(mc, GLFW.GLFW_KEY_7);
            panel(mc, 278, 105);
            key(mc, GLFW.GLFW_KEY_RIGHT);
        });
        inspect("control", "blossom_dumplings", 1, true, -1, null);
        deliver("revoke old control", RecipeDiscovery::revokeControl);
        await("loss of control", mc -> mc.screen instanceof GuideRecipeScreen
                && !mc.player.getRecipeBook().contains(RecipeDiscovery.id("blossom_dumplings")));
        inspect("removed", "blossom_dumplings", 1, false, 0, "16-removed");
        act("first still available", 1, mc -> panel(mc, 33, 204));
        inspect("remaining", "cherry_tart", 0, true, -1, null);
        closeBook(6, 2);
    }
}
