package test.local.absfield;

import static test.local.absfield.Journey.CORE;
import static test.local.absfield.Journey.SHARD;
import static test.local.absfield.Journey.item;
import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.client.SupplyPlanScreen;
import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.SupplyPlanMenu;
import com.abyssredemption.absmod.growth.SupplyReview;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

/**
 * Use the original blade, the crafted heart and the field guide. Never write a supply plan
 * directly.
 */
final class ThirdPlan {
    private static final UUID ORIGINAL = UUID.fromString("5a3d361f-ec26-4c61-bc99-74fe3a622687");
    private final Journey j;
    private final Company owner;
    private final JourneyWorkshop client;
    private final ServerPlayer p;
    private final Item guide = item("field_guide");
    private int xp, selected, swap, bond, diamonds, lapis, shards;
    private long revision;
    private List<ItemStack> stock;

    ThirdPlan(Journey journey) {
        j = journey;
        p = j.p;
        owner = new Company(j);
        client = new JourneyWorkshop(j, "plan");
    }

    private boolean awarded(String path) {
        var id = ResourceLocation.parse("absmod:progression/" + path);
        var node = p.server.getAdvancements().get(id);
        check(node != null, "Missing advancement " + id);
        return p.getAdvancements().getOrStartProgress(node).isDone();
    }

    private void ledger(boolean paid, boolean saved, String event) {
        var record = owner.soul();
        var data = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
        boolean opened = paid || saved;
        check(
                record.soulId().equals(ORIGINAL)
                        && record.stage() == (paid ? 3 : 2)
                        && record.form().equals("sword")
                        && record.affection().orElseThrow() == bond
                        && record.revision() == revision
                        && p.totalExperience == xp
                        && p.containerMenu == p.inventoryMenu
                        && p.getOffhandItem().isEmpty()
                        && p.inventoryMenu.getCarried().isEmpty()
                        && p.getInventory().selected == selected
                        && IntStream.range(0, stock.size())
                                .allMatch(
                                        i ->
                                                ItemStack.matches(
                                                        stock.get(i), p.getInventory().getItem(i)))
                        && awarded("tempering/open") == opened
                        && !awarded("tempering/plan")
                        && awarded("normal_stage_3") == paid
                        && data.getCompletedTime(0x56D0715C11000044L).isPresent() == opened
                        && data.getCompletedTime(0x56D0715C22000044L).isPresent() == opened
                        && data.getCompletedTime(0x56D0715C1100004CL).isEmpty()
                        && data.getCompletedTime(0x56D0715C2200004CL).isEmpty(),
                "Plan changed inventory or unrelated progress");
        System.out.println(
                "PLAN_STOCK event="
                        + event
                        + " tick="
                        + j.now
                        + " stage="
                        + record.stage()
                        + " bond="
                        + bond
                        + " revision="
                        + revision
                        + " xp="
                        + xp
                        + " shards="
                        + shards
                        + " diamonds="
                        + diamonds
                        + " lapis="
                        + lapis
                        + " opened="
                        + opened
                        + " combined=false");
    }

    private void begin(boolean paid) {
        j.action(
                () -> {
                    // A queued post-purchase review must observe the committed version, not the
                    // pre-click state.
                    stock =
                            IntStream.range(0, p.getInventory().getContainerSize())
                                    .mapToObj(i -> p.getInventory().getItem(i).copy())
                                    .toList();
                    selected = p.getInventory().selected;
                    xp = p.totalExperience;
                    bond = owner.bond();
                    revision = owner.soul().revision();
                    diamonds = j.hands.count(Items.DIAMOND);
                    lapis = j.hands.count(Items.LAPIS_LAZULI);
                    shards = j.hands.count(SHARD);
                    check(
                            shards >= 2
                                    && j.hands.count(guide) == 1
                                    && j.hands.count(CORE) == 1
                                    && (paid
                                            ? diamonds == 0 && lapis <= 8 && bond == 25
                                            : diamonds == 2
                                                    && lapis >= 16
                                                    && lapis <= 24
                                                    && bond >= 10
                                                    && bond < 25),
                            "Wrong materials for plan");
                    check(
                            SupplyPlan.snapshot(p).status()
                                    == (paid ? SupplyPlan.Status.ACTIVE : SupplyPlan.Status.NONE),
                            "Unexpected prior saved plan");
                    ledger(paid, false, "source");
                });
    }

    private static Button button(Minecraft mc, String key) {
        var label = Component.translatable(key).getString();
        var buttons =
                mc.screen.children().stream()
                        .filter(Button.class::isInstance)
                        .map(Button.class::cast)
                        .filter(b -> b.visible && b.getMessage().getString().equals(label))
                        .toList();
        check(
                !label.equals(key) && buttons.size() == 1,
                "Missing or ambiguous planner control " + key);
        return buttons.getFirst();
    }

    private void press(String key) {
        client.send(
                mc -> {
                    var button = button(mc, key);
                    int x = button.getX() + button.getWidth() / 2,
                            y = button.getY() + button.getHeight() / 2;
                    check(
                            button.active && mc.screen.mouseClicked(x, y, 0),
                            "Unavailable planner control " + key);
                    mc.screen.mouseReleased(x, y, 0);
                    System.out.println("PLAN_PRESS key=" + key);
                });
    }

    private static int source(Minecraft mc, Item item) {
        return mc.player.inventoryMenu.slots.stream()
                .filter(s -> s.index >= 9 && s.index < 45 && s.getItem().is(item))
                .findFirst()
                .orElseThrow()
                .index;
    }

    private void stage(boolean reading, boolean equip) {
        Item hand = reading ? guide : CORE;
        client.send(
                mc -> {
                    check(mc.screen == null, "Expected closed menu");
                    KeyMapping.click(mc.options.keyInventory.getKey());
                });
        client.send(
                mc -> {
                    check(
                            mc.screen instanceof InventoryScreen
                                    && mc.player.getInventory().selected == selected,
                            "Lost inventory");
                    var menu = mc.player.inventoryMenu;
                    if (equip) swap = mc.player.getMainHandItem().is(hand) ? -1 : source(mc, hand);
                    if (equip && swap >= 0)
                        mc.gameMode.handleInventoryMouseClick(
                                menu.containerId, swap, selected, ClickType.SWAP, mc.player);
                    check(
                            mc.player.getMainHandItem().is(hand),
                            "Failed to stage the requested item");
                    if (reading) {
                        int slot = source(mc, SHARD);
                        check(
                                menu.getSlot(slot).getItem().getCount() == shards - (equip ? 0 : 1)
                                        && menu.getSlot(45).getItem().getCount() == (equip ? 0 : 1),
                                "Unexpected amethyst stacks");
                        for (int index :
                                equip ? new int[] {slot, 45, slot} : new int[] {45, slot}) {
                            mc.gameMode.handleInventoryMouseClick(
                                    menu.containerId,
                                    index,
                                    equip && index == 45 ? 1 : 0,
                                    ClickType.PICKUP,
                                    mc.player);
                        }
                    }
                    if (!equip && swap >= 0)
                        mc.gameMode.handleInventoryMouseClick(
                                menu.containerId, swap, selected, ClickType.SWAP, mc.player);
                    check(menu.getCarried().isEmpty(), "Left items on the cursor");
                });
        j.action(
                () -> {
                    check(
                            (equip
                                            ? p.getMainHandItem().is(hand)
                                            : ItemStack.matches(
                                                    p.getMainHandItem(), stock.get(selected)))
                                    && (reading && equip
                                            ? p.getOffhandItem().is(SHARD)
                                                    && p.getOffhandItem().getCount() == 1
                                            : p.getOffhandItem().isEmpty())
                                    && p.inventoryMenu.getCarried().isEmpty()
                                    && j.hands.count(SHARD) == shards,
                            "Wrong temporary equipment");
                    System.out.println(
                            "PLAN_HAND item="
                                    + hand
                                    + " equipped="
                                    + equip
                                    + " off="
                                    + p.getOffhandItem().getCount()
                                    + " tick="
                                    + j.now);
                });
        client.send(mc -> mc.screen.onClose());
    }

    private void open(boolean reading) {
        stage(reading, true);
        client.send(
                mc -> {
                    mc.player.setXRot(-70);
                    mc.options.keyShift.setDown(!reading);
                });
        j.action(() -> check(p.isShiftKeyDown() != reading, "Missing server crouch transition"));
        client.send(
                mc -> {
                    check(
                            mc.screen == null
                                    && mc.player.isShiftKeyDown() != reading
                                    && mc.hitResult.getType() == HitResult.Type.MISS,
                            "Aim at open sky");
                    KeyMapping.click(mc.options.keyUse.getKey());
                    System.out.println(
                            "PLAN_USE reading=" + reading + " crouch=" + !reading + " hit=MISS");
                });
        j.steps.add(
                () -> {
                    check(j.now - j.start < 1800, "Planner did not open");
                    return reading
                            ? p.containerMenu instanceof SupplyPlanMenu
                            : p.containerMenu instanceof TemperingMenu;
                });
        client.send(mc -> mc.options.keyShift.setDown(false));
    }

    private void close(boolean reading) {
        client.send(mc -> mc.screen.onClose());
        j.steps.add(
                () -> {
                    check(j.now - j.start < 2000, "Planner did not close");
                    return p.containerMenu == p.inventoryMenu;
                });
        stage(reading, false);
    }

    private void inspectPlanner(boolean saved) {
        j.action(
                () -> {
                    var menu = (TemperingMenu) p.containerMenu;
                    var stack = menu.weapon();
                    check(
                            menu.weapons().equals(List.of(menu.position()))
                                    && stack == p.getInventory().getItem(menu.position())
                                    && stack.is(item("meow_blade_stage_2"))
                                    && stack.get(BladeSoulComponents.REFERENCE)
                                            .soulId()
                                            .equals(ORIGINAL)
                                    && menu.affectionTenths() == bond * 10
                                    && !menu.done()
                                    && menu.writableSupplyPlan()
                                    && menu.tracks(false, 3) == saved
                                    && menu.hasSupplyPlan() == saved
                                    && !awarded("tempering/plan")
                                    && SupplyPlan.snapshot(p).status()
                                            == (saved
                                                    ? SupplyPlan.Status.READY
                                                    : SupplyPlan.Status.NONE),
                            "Wrong original or implicit save");
                    System.out.println(
                            "PLAN_PREVIEW saved="
                                    + saved
                                    + " slot="
                                    + menu.position()
                                    + " stage=2 target=3 bond="
                                    + bond
                                    + " soul="
                                    + ORIGINAL
                                    + " tick="
                                    + j.now);
                });
        client.send(
                mc -> {
                    var menu = ((TemperingScreen) mc.screen).getMenu();
                    check(
                            menu.tracks(false, 3) == saved
                                    && menu.affectionTenths() == bond * 10
                                    && !button(mc, "mastery.absmod.plan.sum").active
                                    && button(
                                                            mc,
                                                            saved
                                                                    ? "supply.absmod.kept"
                                                                    : "supply.absmod.keep")
                                                    .active
                                            != saved,
                            "Unexpected single-step controls");
                });
    }

    private void checkList(SupplyPlan.Snapshot snapshot, SupplyReview review, boolean paid) {
        var choice = snapshot.selection();
        check(
                choice != null
                        && choice.source().role() == Role.BLADE
                        && choice.source().route() == BladeRoute.NORMAL
                        && !choice.convert()
                        && choice.source().stage() == 2
                        && choice.target() == 3
                        && snapshot.requiredBond() == 25
                        && !snapshot.needsMirror()
                        && snapshot.missingKinds() == (paid ? 2 : 0)
                        && snapshot.status()
                                == (paid ? SupplyPlan.Status.ACTIVE : SupplyPlan.Status.READY)
                        && review.kind()
                                == (paid ? SupplyReview.Kind.REACHED : SupplyReview.Kind.CURRENT)
                        && review.stage() == (paid ? 3 : 0)
                        && snapshot.lines()
                                .equals(
                                        List.of(
                                                new SupplyPlan.Line(Items.DIAMOND, 2, diamonds),
                                                new SupplyPlan.Line(
                                                        Items.LAPIS_LAZULI, 16, lapis))),
                "Wrong stage III bill");
    }

    private void readList(boolean paid) {
        open(true);
        j.action(
                () -> {
                    var menu = (SupplyPlanMenu) p.containerMenu;
                    var snapshot = SupplyPlan.snapshot(p);
                    var review = SupplyReview.inspect(snapshot, p.getInventory());
                    check(
                            menu.stillValid(p)
                                    && menu.hasSupplyPlan()
                                    && snapshot.equals(menu.snapshot()),
                            "Unacknowledged bill");
                    checkList(snapshot, review, paid);
                    System.out.println(
                            "PLAN_BILL status="
                                    + snapshot.status()
                                    + " kind="
                                    + review.kind()
                                    + " stage="
                                    + review.stage()
                                    + " target=3 required=25 diamonds=2 lapis=16 shortDiamond="
                                    + snapshot.lines().getFirst().missing()
                                    + " shortLapis="
                                    + snapshot.lines().getLast().missing()
                                    + " tick="
                                    + j.now);
                });
        client.send(
                mc -> {
                    var menu = ((SupplyPlanScreen) mc.screen).getMenu();
                    var snapshot = menu.snapshot();
                    check(
                            menu.hasSupplyPlan() && button(mc, "supply.absmod.clear").active,
                            "Missing saved list");
                    checkList(
                            snapshot,
                            SupplyReview.inspect(snapshot, mc.player.getInventory()),
                            paid);
                    String key = paid ? "supply.absmod.paid" : "supply.absmod.bond";
                    var line = Component.translatable(key, 25).getString();
                    check(
                            !line.equals(key) && (paid || line.contains("25")),
                            "Missing localized rule");
                    System.out.println("PLAN_COPY key=" + key + " text=" + line);
                });
        j.photo(paid ? "plan-after-third" : "plan-ready");
        close(true);
        j.action(() -> ledger(paid, true, "after"));
    }

    void schedule() {
        begin(false);
        open(false);
        press("mastery.absmod.tab.2");
        j.photo("plan-route");
        press("mastery.absmod.plan.open");
        inspectPlanner(false);
        j.photo("plan-quote");
        press("supply.absmod.keep");
        inspectPlanner(true);
        j.photo("plan-kept");
        close(false);
        readList(false);
    }

    void review() {
        begin(true);
        readList(true);
    }
}
