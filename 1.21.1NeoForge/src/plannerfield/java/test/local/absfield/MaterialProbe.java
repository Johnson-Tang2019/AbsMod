package test.local.absfield;

import static test.local.absfield.PlannerField.capture;
import static test.local.absfield.PlannerField.check;
import static test.local.absfield.PlannerField.item;
import static test.local.absfield.PlannerField.server;

import com.abyssredemption.absmod.client.SupplyPlanScreen;
import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.SupplyPlanMenu;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

/** Click real material cells in the existing server menus. Supply changes below are isolated test fixtures. */
final class MaterialProbe {
    private final EchoHints tips = new EchoHints();
    private List<ItemStack> original;
    private ItemStack offhand;
    private AbstractContainerScreen<?> menu;
    private int width;

    private void remember(ServerPlayer player) {
        original = player.getInventory().items.stream().map(ItemStack::copy).toList();
        offhand = player.getOffhandItem().copy();
    }

    private void verify(ServerPlayer player) {
        for (int i = 0; i < original.size(); i++)
            check(ItemStack.matches(original.get(i), player.getInventory().getItem(i)), "changed inventory " + i);
        check(player.experienceLevel == 12 && ItemStack.matches(offhand, player.getOffhandItem()), "payment");
        check(player.containerMenu.getCarried().isEmpty(), "carried a stack");
        if (player.containerMenu instanceof TemperingMenu m) check(!m.done(), "unexpected purchase");
        for (var id : List.of("tempering/rank_3", "nether_echoes/exchange")) {
            var entry = player.server.getAdvancements().get(Petalweaver.id("progression/" + id));
            check(entry != null && !player.getAdvancements().getOrStartProgress(entry).isDone(), "progress " + id);
        }
    }

    private void prepare(ServerPlayer p) {
        check(p.containerMenu == p.inventoryMenu, "old menu open");
        var bag = p.getInventory();
        bag.clearContent();
        bag.selected = 0;
        bag.setItem(0, item("resonance_heart"));
        var blade = item("meow_blade");
        blade.set(WeaponMastery.COMPONENT, new WeaponMastery.Record(UUID.randomUUID(),
                new WeaponMastery.Progress(30, 30, 2, 1)));
        bag.setItem(1, blade);
        bag.setItem(2, item("blossom_bow"));
        bag.setItem(3, item("cherry_crystal").copyWithCount(4));
        bag.setItem(4, item("rose_gold_ingot").copyWithCount(2));
        bag.setItem(5, new ItemStack(Items.ECHO_SHARD));
        p.setExperienceLevels(12);
        p.inventoryMenu.broadcastChanges();
        p.setShiftKeyDown(true);
        p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        p.setShiftKeyDown(false);
        remember(p);
    }

    private void giveEcho(ServerPlayer p, boolean available) {
        verify(p);
        p.getInventory().setItem(5, available ? new ItemStack(Items.ECHO_SHARD) : ItemStack.EMPTY);
        p.containerMenu.broadcastChanges();
        remember(p);
    }

    private void supplies(ServerPlayer p) {
        verify(p);
        check(p.containerMenu == p.inventoryMenu, "workshop left open");
        var plan = SupplyPlan.snapshot(p);
        check(plan.status() == SupplyPlan.Status.ACTIVE && plan.selection().target() == 8
                && plan.selection().convert() && plan.lines().size() == 10, "wrong saved target");
        p.setItemInHand(InteractionHand.MAIN_HAND, item("field_guide"));
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.AMETHYST_SHARD));
        p.inventoryMenu.broadcastChanges();
        p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        remember(p);
    }

    private Object read(Class<?> type, String field) {
        try {
            var member = type.getDeclaredField(field);
            member.setAccessible(true);
            return member.get(menu);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private Object reader(String field) { return read(menu.getClass().getSuperclass(), field); }

    private void pick(int x, int y) {
        int mx = menu.getGuiLeft() + x, my = menu.getGuiTop() + y;
        check(Minecraft.getInstance().screen == menu && menu.mouseClicked(mx, my, 0), "missed " + x + "," + y);
        menu.mouseReleased(mx, my, 0);
    }

    private void key(int key) {
        check(menu.keyPressed(key, 0, 0), "missed key " + key);
        menu.keyReleased(key, 0, 0);
    }

    private void checkReaderInput(Minecraft mc) {
        int page = (int) reader("page"), index = (int) reader("selected"), height = menu.height;
        // Exercise explicit GLFW modifier bits without changing the operator's OS keyboard state.
        for (var modifier : List.of(GLFW.GLFW_MOD_CONTROL, GLFW.GLFW_MOD_ALT, GLFW.GLFW_MOD_SUPER)) {
            for (var key : List.of(GLFW.GLFW_KEY_RIGHT, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_BACKSPACE)) {
                check(!menu.keyPressed(key, 0, modifier), "reader claimed a modified chord");
                menu.keyReleased(key, 0, modifier);
            }
        }
        menu.resize(mc, 512, 240);
        check(!(boolean) reader("compact"), "unnecessary compact footer");
        menu.resize(mc, width, height);
        check(menu == mc.screen && menu.getMenu() == mc.player.containerMenu
                && (int) reader("page") == page && (int) reader("selected") == index, "lost article");
    }

    private void label(String key) {
        var name = Component.translatable("guide.absmod.material." + key).getString();
        var button = menu.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && b.active && b.getMessage().getString().equals(name)).findFirst().orElseThrow();
        pick(button.getX() - menu.getGuiLeft() + button.getWidth() / 2,
                button.getY() - menu.getGuiTop() + button.getHeight() / 2);
    }

    private void card(Minecraft mc, String shot, String expected, int missing, int article) {
        check(menu == mc.screen && menu.getMenu() == mc.player.containerMenu && menu.width == width, "new menu");
        var line = (SupplyPlan.Line) ((List<?>) reader("bill")).get((int) reader("selected"));
        var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(line.item()).getPath();
        int tab = (int) reader("page");
        int page = tab == 0 ? 0 : (int) ((List<?>) reader("links")).get(tab - 1);
        check(id.equals(expected) && line.missing() == missing && page == article,
                "wrong material " + id + " missing=" + line.missing() + " page=" + page);
        check((int) reader("overflow") == 0, "unexpected scroll for " + id + " page " + page);
        if (article > 0) {
            String text = Component.translatable("guide.absmod.page." + article).getString();
            check(!text.isBlank() && !text.contains("absmod."), "missing page " + article);
        }
        int controls = 0;
        for (var child : menu.children()) {
            if (!(child instanceof Button b) || !b.visible) continue;
            var value = b.getMessage().getString();
            int right = b.getX() + b.getWidth();
            boolean reserve = b.getY() + b.getHeight() > menu.height - 37 && b.getY() < menu.height - 23;
            check(!value.isBlank() && !value.contains("absmod.") && mc.font.width(value) * .78 <= b.getWidth() - 6
                    && b.getX() >= 0 && b.getY() >= 0 && right <= menu.width && b.getY() + b.getHeight() <= menu.height
                    && (b.getY() >= 17 || b.getX() >= 52)
                    && (!reserve || right <= menu.width - 82), "button overlap " + value);
            ++controls;
        }
        check(controls == ((List<?>) reader("links")).size() + 4, "old controls left active");
        capture(mc, width + "-" + shot);
        System.out.println("FIELD_RESULT material=" + width + "-" + shot + " item=" + id + " missing="
                + missing + " page=" + page + " menu=" + menu.getMenu().containerId);
    }

    boolean step(Minecraft mc, int tick, boolean compact) {
        int length = 305;
        boolean second = tick > length, narrow = compact != second;
        width = narrow ? 320 : 440;
        switch (second ? tick - length : tick) {
            case 1 -> server(mc, this::prepare);
            case 18 -> {
                menu = (TemperingScreen) mc.screen;
                check(menu.width == width && menu.height == (narrow ? 240 : 272), "viewport");
                server(mc, p -> check(((TemperingMenu) p.containerMenu).check(false, 1) == TemperingMenu.State.READY,
                        "unaffordable live confirmation"));
                menu.mouseClicked(menu.getGuiLeft() + 101, menu.getGuiTop() + 148, 0);
                menu.mouseReleased(menu.getGuiLeft() + 101, menu.getGuiTop() + 148, 0);
                check(reader("receipt") == null, "gap opened material");
            }
            case 22 -> {
                pick(21, 148);
                // The workshop's original paid Confirm was active here. This new screen may only read materials.
                pick(207, 199);
            }
            case 27 -> {
                card(mc, "01-temper", "cherry_crystal", 0, 0);
                key(GLFW.GLFW_KEY_RIGHT);
            }
            case 32 -> {
                card(mc, "02-tint", "cherry_crystal", 0, 234);
                key(GLFW.GLFW_KEY_ESCAPE);
                check((int) reader("page") == 0, "Esc closed workshop");
                key(GLFW.GLFW_KEY_ESCAPE);
            }
            case 37 -> {
                pick(116, 148);
                label("page.45");
            }
            case 42 -> {
                card(mc, "03-alloy", "rose_gold_ingot", 0, 45);
                var back = (Button) reader("back");
                label("sources");
                label("back");
                // Another click at the same coordinate must land over an inert area of the original header.
                int x = back.getX() + back.getWidth() / 2, y = back.getY() + back.getHeight() / 2;
                check(menu.getChildAt(x, y).isEmpty(), "return overlaps workshop control");
                menu.mouseClicked(x, y, 0);
                menu.mouseReleased(x, y, 0);
                check(reader("receipt") == null, "stale material title");
                server(mc, this::verify);
                pick(270, 73);
                pick(278, 43);
            }
            case 58 -> {
                check(((TemperingMenu) menu.getMenu()).position() == 2, "wrong weapon");
                server(mc, p -> giveEcho(p, false));
                pick(41, 165);
                tips.hover(false, Items.ECHO_SHARD, 0);
            }
            case 72 -> {
                tips.verify(mc, "04-route-tooltip");
                pick(23, 117);
            }
            case 77 -> {
                card(mc, "05-route-source", "echo_shard", 1, 0);
                label("page.151");
            }
            case 82 -> {
                card(mc, "06-solos", "echo_shard", 1, 151);
                key(GLFW.GLFW_KEY_BACKSPACE);
                key(GLFW.GLFW_KEY_BACKSPACE);
                pick(50, 198);
                tips.hover(true, Items.ECHO_SHARD, 0);
            }
            case 92 -> {
                tips.verify(mc, "07-plan-tooltip");
                tips.hover(true, Items.CRYING_OBSIDIAN, 0);
            }
            case 98 -> {
                tips.verify(mc, "08-other");
                pick(142, 97);
                pick(246, 97);
            }
            case 109 -> {
                pick(21, 130);
                key(GLFW.GLFW_KEY_UP);
            }
            case 114 -> {
                card(mc, "09-last-gap", "nether_star", 1, 0);
                key(GLFW.GLFW_KEY_DOWN);
                label("page.119");
            }
            case 120 -> {
                card(mc, "10-six-sites", "echo_shard", 1, 119);
                checkReaderInput(mc);
                key(GLFW.GLFW_KEY_RIGHT);
            }
            case 126 -> {
                card(mc, "11-prize", "echo_shard", 1, 120);
                server(mc, p -> giveEcho(p, true));
            }
            case 138 -> {
                card(mc, "12-restock", "echo_shard", 0, 120);
                key(GLFW.GLFW_KEY_ESCAPE);
                key(GLFW.GLFW_KEY_ESCAPE);
                check((boolean) read(TemperingScreen.class, "cumulative"), "lost total");
                check(((com.abyssredemption.absmod.growth.UpgradePlan) read(TemperingScreen.class, "plan")).target() == 8,
                        "lost goal");
                if (!second) pick(125, 198); // One explicit Save Total action over the complete test.
            }
            case 155 -> {
                server(mc, this::verify);
                pick(233, 198);
            }
            case 168 -> server(mc, this::supplies);
            case 185 -> {
                menu = (SupplyPlanScreen) mc.screen;
                pick(224, 36);
                key(GLFW.GLFW_KEY_PAGE_DOWN);
            }
            case 191 -> {
                pick(32, 66);
                // Original Clear is behind Previous here and must stay unavailable.
                pick(28, 198);
            }
            case 198 -> {
                card(mc, "13-previous", "sculk_catalyst", 1, 0);
                checkReaderInput(mc);
                for (int i = 0; i < 4; ++i) key(GLFW.GLFW_KEY_DOWN);
            }
            case 204 -> {
                card(mc, "14-cross-page", "crying_obsidian", 1, 0);
                key(GLFW.GLFW_KEY_ESCAPE);
                check((int) read(SupplyPlanScreen.class, "page") == 1
                        && (boolean) read(SupplyPlanScreen.class, "missingOnly"), "lost filter/page");
            }
            case 210 -> {
                capture(mc, width + "-15-return");
                System.out.println("FIELD_RESULT material=" + width + "-15-return page=2 filter=true");
                key(GLFW.GLFW_KEY_PAGE_UP);
                int x = menu.getGuiLeft() + 32, y = menu.getGuiTop() + 66;
                menu.mouseClicked(x, y, 0);
                menu.mouseReleased(x, y, 0);
                check(reader("receipt") == null, "stale list row after page change");
                pick(235, 36);
            }
            case 215 -> {
                pick(32, 65);
                label("page.109");
            }
            case 220 -> {
                card(mc, "16-handbook", "echo_shard", 0, 109);
                server(mc, this::verify);
                label("sources");
                label("back");
                key(GLFW.GLFW_KEY_ESCAPE);
            }
            case 237 -> server(mc, p -> {
                verify(p);
                check(p.containerMenu == p.inventoryMenu && SupplyPlan.snapshot(p).lines().size() == 10,
                        "supply plan removed");
                p.setItemInHand(InteractionHand.MAIN_HAND, item("resonance_heart"));
                p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                p.getInventory().setItem(1, item("meow_blade"));
                p.inventoryMenu.broadcastChanges();
                p.setShiftKeyDown(true);
                p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
                p.setShiftKeyDown(false);
                remember(p);
            });
            case 253 -> {
                menu = (TemperingScreen) mc.screen;
                pick(168, 146);
                label("page.233");
            }
            case 260 -> {
                card(mc, "17-seed", "amethyst_shard", 4, 233);
                server(mc, p -> {
                    verify(p);
                    p.getInventory().setItem(1, p.getInventory().getItem(1).copy());
                    p.containerMenu.broadcastChanges();
                });
            }
            case 274 -> {
                check(((List<?>) reader("bill")).isEmpty(), "replaced weapon retained stale bill");
                int before = (int) reader("page");
                key(GLFW.GLFW_KEY_RIGHT);
                check(before == (int) reader("page"), "stale article advanced");
                for (Object tab : (List<?>) reader("tabs"))
                    check(!((Button) tab).active, "stale article tab enabled");
                capture(mc, width + "-18-stale");
                System.out.println("FIELD_RESULT material=" + width + "-18-stale stale=true");
                server(mc, this::verify);
                label("sources");
                label("back");
                key(GLFW.GLFW_KEY_ESCAPE);
            }
            case 288 -> {
                check(mc.screen == null, "material menu stayed open");
                if (!second) mc.getWindow().setWindowed(narrow ? 1320 : 960, narrow ? 816 : 720);
                else {
                    System.out.println("FIELD_PASS materials viewports=2 frames=36 menus=6 paid=0 saved=1");
                    mc.stop();
                    return true;
                }
            }
        }
        return false;
    }
}
