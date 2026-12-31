package test.local.absfield;

import static test.local.absfield.Journey.CORE;
import static test.local.absfield.Journey.item;
import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.client.ResonanceScreen;
import com.abyssredemption.absmod.command.SoulCommands;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.SpectralBladeItem;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.ResonanceMenu;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;

import java.util.UUID;

/**
 * Confirm the original blade once, then exercise both the disabled widget and a delayed request.
 */
final class ThirdWorkshop {
    private static final UUID ORIGINAL = UUID.fromString("5a3d361f-ec26-4c61-bc99-74fe3a622687");
    private final Journey j;
    private final ServerPlayer p;
    private final Company owner;
    private final JourneyWorkshop client;
    private final int[] sources = new int[3];
    private final int xp, lapis, diamonds;
    private final long revision;
    private int bond;

    ThirdWorkshop(Journey journey) {
        j = journey;
        p = j.p;
        owner = new Company(j);
        client = new JourneyWorkshop(j, "third");
        xp = p.totalExperience;
        lapis = j.hands.count(Items.LAPIS_LAZULI);
        diamonds = j.hands.count(Items.DIAMOND);
        revision = owner.soul().revision();
    }

    private static Item blade(int stage) {
        return item("meow_blade_stage_" + stage);
    }

    private static boolean matches(ItemStack stack, Item item, int count) {
        return count == 0 ? stack.isEmpty() : stack.is(item) && stack.getCount() == count;
    }

    private void identity(ItemStack stack, int stage, boolean paid) {
        var soul = owner.soul();
        check(
                matches(stack, blade(stage), 1)
                        && stack.getDamageValue() == 0
                        && stack.get(BladeSoulComponents.REFERENCE).soulId().equals(ORIGINAL)
                        && ORIGINAL.equals(soul.soulId())
                        && soul.route() == BladeRoute.NORMAL
                        && soul.form().equals("sword")
                        && soul.stage() == stage
                        && soul.carrier().isEmpty()
                        && soul.affection().orElseThrow() == bond
                        && soul.revision() == revision + (paid ? 1 : 0)
                        && p.totalExperience == xp,
                "Original sword, bond, revision or experience changed");
    }

    private boolean completed(int stage) {
        var key = ResourceLocation.parse("absmod:progression/normal_stage_" + stage);
        var node = p.server.getAdvancements().get(key);
        check(node != null, "Missing advancement " + key);
        return p.getAdvancements().getOrStartProgress(node).isDone();
    }

    private void inventory(String event, int stage, boolean paid) {
        int found = 0;
        for (int slot = 0; slot < p.getInventory().getContainerSize(); ++slot) {
            var stack = p.getInventory().getItem(slot);
            check(!(stack.getItem() instanceof SpectralBladeItem), "Unexpected spectral link");
            if (stack.getItem() instanceof MeowBladeItem) {
                identity(stack, stage, paid);
                ++found;
            }
        }
        boolean third = stage == 3;
        var team = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
        check(
                found == 1
                        && SoulCommands.findLoadedCopies(p.server, ORIGINAL).size() == 1
                        && p.containerMenu == p.inventoryMenu
                        && p.inventoryMenu.getCarried().isEmpty()
                        && j.hands.count(CORE) == 1
                        && j.hands.count(Items.DIAMOND) == diamonds - (paid ? 2 : 0)
                        && j.hands.count(Items.LAPIS_LAZULI) == lapis - (paid ? 16 : 0)
                        && completed(2)
                        && completed(3) == third
                        && !completed(4)
                        && team.getCompletedTime(0x3FA472D83CF0C5FFL).isPresent()
                        && team.getCompletedTime(0x3AAF35B040478285L).isPresent() == third
                        && team.getCompletedTime(0x026C32A3E68F1BA1L).isPresent() == third
                        && team.getCompletedTime(0x12780AC709DDADD0L).isEmpty(),
                "Wrong inventory, personal progress or team stamp at " + event);
        System.out.println(
                "THIRD_STOCK event="
                        + event
                        + " tick="
                        + j.now
                        + " soul="
                        + ORIGINAL
                        + " stage="
                        + stage
                        + " bond="
                        + bond
                        + " revision="
                        + owner.soul().revision()
                        + " xp="
                        + xp
                        + " diamonds="
                        + j.hands.count(Items.DIAMOND)
                        + " lapis="
                        + j.hands.count(Items.LAPIS_LAZULI)
                        + " third="
                        + third);
    }

    private void transfer(Item item, int count, int slot, boolean release) {
        if (count == 0) return;
        client.send(
                mc -> {
                    var menu = ((ResonanceScreen) mc.screen).getMenu();
                    if (!release) sources[slot] = JourneyWorkshop.source(menu, item);
                    int from = release ? slot : sources[slot];
                    int to = release ? sources[slot] : slot;
                    check(
                            sources[slot] >= 27
                                    && menu.getCarried().isEmpty()
                                    && matches(menu.getSlot(from).getItem(), item, count)
                                    && !menu.getSlot(to).hasItem(),
                            "Unexpected source or destination for " + item);
                    for (int n : new int[] {from, to}) {
                        mc.gameMode.handleInventoryMouseClick(
                                menu.containerId, n, 0, ClickType.PICKUP, mc.player);
                    }
                    check(
                            menu.getCarried().isEmpty()
                                    && !menu.getSlot(from).hasItem()
                                    && matches(menu.getSlot(to).getItem(), item, count),
                            "Transfer failed");
                    System.out.println(
                            "THIRD_MOVE from="
                                    + from
                                    + " to="
                                    + to
                                    + " item="
                                    + item
                                    + " count="
                                    + count);
                });
    }

    private void click(boolean ready) {
        client.send(
                mc -> {
                    var screen = (ResonanceScreen) mc.screen;
                    var button =
                            screen.children().stream()
                                    .filter(Button.class::isInstance)
                                    .map(Button.class::cast)
                                    .filter(
                                            b ->
                                                    b.getX() == screen.getGuiLeft() + 130
                                                            && b.getY() == screen.getGuiTop() + 111)
                                    .findFirst()
                                    .orElseThrow();
                    check(
                            button.visible && button.active == ready,
                            "Unexpected confirmation button");
                    int x = button.getX() + button.getWidth() / 2,
                            y = button.getY() + button.getHeight() / 2;
                    boolean handled = screen.mouseClicked(x, y, 0);
                    screen.mouseReleased(x, y, 0);
                    // The container can consume a click even when the button is disabled.
                    check(!ready || handled, "Enabled button did not accept the click");
                    System.out.println("THIRD_BUTTON enabled=" + ready + " handled=" + handled);
                });
    }

    private void replay() {
        client.send(
                mc -> {
                    var menu = ((ResonanceScreen) mc.screen).getMenu();
                    // An explicit stale confirmation via the normal client protocol is a separate
                    // negative control.
                    mc.gameMode.handleInventoryButtonClick(
                            menu.containerId, ResonanceMenu.CONFIRM_BUTTON);
                    System.out.println(
                            "THIRD_REPLAY id="
                                    + menu.containerId
                                    + " button="
                                    + ResonanceMenu.CONFIRM_BUTTON);
                });
    }

    private void inspect(String event, int stage, boolean paid, int d, int l) {
        j.action(
                () -> {
                    var menu = (ResonanceMenu) p.containerMenu;
                    identity(menu.getSlot(0).getItem(), stage, paid);
                    var next = menu.getSlot(10).getItem();
                    check(
                            menu.currentAffection() == bond
                                    && menu.isComplete() == paid
                                    && menu.getCarried().isEmpty()
                                    && matches(next, blade(stage + 1), 1)
                                    && !next.has(BladeSoulComponents.REFERENCE)
                                    && matches(menu.getSlot(1).getItem(), Items.DIAMOND, d)
                                    && matches(menu.getSlot(2).getItem(), Items.LAPIS_LAZULI, l)
                                    && menu.hasMaterials(ResonanceMenu.costs(3)) == (stage == 2)
                                    && completed(3) == (stage == 3)
                                    && !completed(4),
                            "Invalid payment or preview");
                    for (int i = 3; i < 9; i++)
                        check(!menu.getSlot(i).hasItem(), "Unaccounted material input");
                    var prices = ResonanceMenu.costs(stage + 1);
                    for (int i = 0; i < prices.size(); i++) {
                        var cost = prices.get(i);
                        check(
                                matches(menu.getSlot(12 + i).getItem(), cost.item(), cost.count()),
                                "Wrong quoted price");
                    }
                    System.out.println(
                            "THIRD_MENU event="
                                    + event
                                    + " tick="
                                    + j.now
                                    + " soul="
                                    + ORIGINAL
                                    + " stage="
                                    + stage
                                    + " next="
                                    + (stage + 1)
                                    + " bond="
                                    + bond
                                    + " revision="
                                    + owner.soul().revision()
                                    + " diamonds="
                                    + d
                                    + " lapis="
                                    + l
                                    + " paid="
                                    + paid
                                    + " id="
                                    + menu.containerId);
                });
    }

    void schedule(String part) {
        boolean buy = part.equals("buyThird"), reload = part.equals("reloadThird");
        check(buy || reload || part.equals("blockThird"), "Unknown workshop checkpoint");
        bond = part.equals("blockThird") ? 24 : 25;
        int from = reload ? 3 : 2, to = buy ? 3 : from;
        int inserted = reload ? 0 : lapis;
        int remaining = inserted - (buy ? 16 : 0);
        int left = diamonds - (buy ? 2 : 0);
        check(
                ResonanceMenu.affection(BladeRoute.NORMAL, 3) == 25
                        && (reload
                                ? diamonds == 0 && lapis <= 8
                                : diamonds == 2 && lapis >= 16 && lapis <= 24),
                "Missing cave stock or wrong cost");
        j.visit(j.table);
        j.action(
                () -> {
                    inventory("before", from, false);
                    j.hands.select(CORE);
                    j.until = j.now + 10;
                });
        client.send(mc -> mc.player.setXRot(-50));
        client.send(
                mc -> {
                    check(
                            mc.screen == null
                                    && mc.player.getMainHandItem().is(CORE)
                                    && mc.hitResult.getType() == HitResult.Type.MISS,
                            "Aim above the bench");
                    KeyMapping.click(mc.options.keyUse.getKey());
                });
        j.steps.add(
                () -> {
                    check(j.now - j.start < 250, "Workshop did not open");
                    return p.containerMenu instanceof ResonanceMenu;
                });
        j.action(() -> j.until = j.now + 10);
        transfer(blade(from), 1, 0, false);
        transfer(Items.DIAMOND, diamonds, 1, false);
        transfer(Items.LAPIS_LAZULI, inserted, 2, false);
        inspect("ready", from, false, diamonds, inserted);
        ThirdAdvice.preview(j, part);
        j.photo("bench-" + part);
        click(buy);
        inspect("clicked", to, buy, left, remaining);
        if (buy) {
            j.photo("bench-third-paid");
            click(false);
            inspect("repeat", to, true, left, remaining);
        }
        replay();
        inspect("late", to, buy, left, remaining);
        transfer(Items.LAPIS_LAZULI, remaining, 2, true);
        transfer(Items.DIAMOND, left, 1, true);
        transfer(blade(to), 1, 0, true);
        client.send(mc -> mc.screen.onClose());
        j.steps.add(
                () -> {
                    check(j.now - j.start < 750, "Workshop did not close");
                    return p.containerMenu == p.inventoryMenu;
                });
        j.action(
                () -> {
                    j.hands.select(blade(to));
                    j.until = j.now + 32;
                });
        j.action(
                () -> {
                    inventory("after", to, buy);
                    j.mark(part + "-after");
                });
        j.photo("return-" + part);
    }
}
