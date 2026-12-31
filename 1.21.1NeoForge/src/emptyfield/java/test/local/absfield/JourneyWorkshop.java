package test.local.absfield;

import static test.local.absfield.Journey.*;
import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.client.ResonanceScreen;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.ResonanceMenu;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;

import java.util.function.Consumer;

/**
 * Transfer the original items through the actual resonance screen and press its existing button.
 */
final class JourneyWorkshop {
    private static volatile Consumer<Minecraft> intent;
    private final Journey j;
    private final Company owner;
    private final ServerPlayer player;
    private int slot;
    private long revision;
    private final boolean pay;
    private final int from;
    private final int bond;
    private final String mode;
    private static final Item SECOND = item("meow_blade_stage_2");

    JourneyWorkshop(Journey journey, String phase) {
        j = journey;
        owner = new Company(journey);
        player = j.p;
        mode = phase;
        pay = phase.equals("upgrade");
        from = phase.equals("reload") ? 2 : 1;
        bond = phase.equals("blocked") ? 4 : 10;
    }

    static void control(Minecraft client) {
        var next = intent;
        if (next != null) {
            intent = null;
            next.accept(client);
        }
    }

    void send(Consumer<Minecraft> step) {
        j.action(
                () -> {
                    check(intent == null, "Unsent action");
                    intent = step;
                    j.until = j.now + 9;
                });
    }

    static int source(ResonanceMenu menu, Item item) {
        for (int i = 27; i < menu.slots.size(); i++)
            if (menu.getSlot(i).getItem().is(item)) return i;
        throw new IllegalStateException("Missing " + item);
    }

    private void move(Item item, int destination, boolean release) {
        send(
                mc -> {
                    var menu = ((ResonanceScreen) mc.screen).getMenu();
                    if (!release && destination == 0) slot = source(menu, item);
                    int src = release ? destination : source(menu, item);
                    int dst = release ? slot : destination;
                    check(
                            menu.getCarried().isEmpty()
                                    && menu.getSlot(src).getItem().is(item)
                                    && !menu.getSlot(dst).hasItem(),
                            "Missing actual stack " + src + "/" + dst);
                    for (int n : new int[] {src, dst})
                        mc.gameMode.handleInventoryMouseClick(
                                menu.containerId, n, 0, ClickType.PICKUP, mc.player);
                    check(
                            menu.getCarried().isEmpty()
                                    && menu.getSlot(dst).getItem().is(item)
                                    && !menu.getSlot(src).hasItem(),
                            "Client transfer failed");
                });
    }

    private void button(boolean ready) {
        send(
                mc -> {
                    var screen = (ResonanceScreen) mc.screen;
                    int x = screen.getGuiLeft() + 130;
                    int y = screen.getGuiTop() + 111;
                    var button =
                            screen.children().stream()
                                    .filter(Button.class::isInstance)
                                    .map(Button.class::cast)
                                    .filter(b -> b.getX() == x && b.getY() == y)
                                    .findFirst()
                                    .orElseThrow();
                    check(
                            button.visible && button.active == ready,
                            "Unexpected confirmation availability");
                    boolean accepted = screen.mouseClicked(x + 32, y + 9, 0);
                    screen.mouseReleased(x + 32, y + 9, 0);
                    check(!ready || accepted, "Confirmation rejected");
                    System.out.println("PATH_BUTTON enabled=" + ready + " accepted=" + accepted);
                });
    }

    void inspect(int tier, boolean paid) {
        j.action(
                () -> {
                    var m = (ResonanceMenu) player.containerMenu;
                    var original = m.getSlot(0).getItem();
                    var preview = m.getSlot(10).getItem();
                    var soul = owner.soul();
                    check(
                            m.getCarried().isEmpty()
                                    && m.currentAffection() == bond
                                    && m.isComplete() == paid
                                    && original.is(tier == 1 ? BLADE : SECOND)
                                    && original.getDamageValue() == 0
                                    && original.get(BladeSoulComponents.REFERENCE)
                                            .soulId()
                                            .equals(soul.soulId())
                                    && soul.stage() == tier
                                    && soul.revision() == revision + (paid ? 1 : 0)
                                    && preview.is(item("meow_blade_stage_" + (tier + 1)))
                                    && !preview.has(BladeSoulComponents.REFERENCE),
                            "Invalid preview or soul");
                    var gems = m.getSlot(1).getItem();
                    var copper = m.getSlot(2).getItem();
                    if (tier == 1)
                        check(
                                gems.is(SHARD)
                                        && gems.getCount() == 8
                                        && copper.is(Items.COPPER_INGOT)
                                        && copper.getCount() == 8
                                        && m.hasMaterials(ResonanceMenu.costs(2)),
                                "Wrong inputs");
                    else check(gems.isEmpty() && copper.isEmpty(), "Incorrect payment");
                    System.out.println(
                            "PATH_WORKSHOP tick="
                                    + j.now
                                    + " soul="
                                    + soul.soulId()
                                    + " tier="
                                    + tier
                                    + " bond="
                                    + bond
                                    + " revision="
                                    + soul.revision()
                                    + " paid="
                                    + paid
                                    + " gems="
                                    + gems.getCount()
                                    + " copper="
                                    + copper.getCount());
                });
    }

    void stock(int tier) {
        owner.identity(false, tier, bond);
        int amount = tier == 1 ? 8 : 0;
        check(
                j.hands.count(tier == 1 ? BLADE : SECOND) == 1
                        && j.hands.count(CORE) == 1
                        && j.hands.count(SHARD) == amount
                        && j.hands.count(Items.COPPER_INGOT) == amount
                        && player.getInventory().items.stream()
                                .filter(st -> st.getItem() instanceof MeowBladeItem)
                                .allMatch(st -> st.getDamageValue() == 0),
                "Wrong main inventory");
    }

    void schedule() {
        j.visit(j.table);
        j.action(
                () -> {
                    stock(from);
                    revision = owner.soul().revision();
                    j.hands.select(CORE);
                    j.until = j.now + 10;
                });
        send(mc -> mc.player.setXRot(-50));
        send(
                mc -> {
                    check(
                            mc.player.getMainHandItem().is(CORE)
                                    && mc.hitResult.getType() == HitResult.Type.MISS,
                            "Cannot open workshop");
                    KeyMapping.click(mc.options.keyUse.getKey());
                });
        j.steps.add(() -> player.containerMenu instanceof ResonanceMenu);
        j.action(() -> j.until = j.now + 10);
        move(from == 1 ? BLADE : SECOND, 0, false);
        if (from == 1) {
            move(SHARD, 1, false);
            move(Items.COPPER_INGOT, 2, false);
        }
        inspect(from, false);
        j.photo("bench-" + mode);
        button(pay);
        int after = pay ? 2 : from;
        if (pay) {
            inspect(2, true);
            j.photo("bench-paid");
            button(false);
        }
        inspect(after, pay);
        move(after == 1 ? BLADE : SECOND, 0, true);
        send(mc -> mc.screen.onClose());
        j.steps.add(() -> player.containerMenu == player.inventoryMenu);
        j.action(
                () -> {
                    stock(after);
                    check(owner.soul().revision() == revision + (pay ? 1 : 0), "Charged twice");
                    j.hands.select(after == 1 ? BLADE : SECOND);
                    j.mark(mode + "-after");
                });
        j.photo("return-" + mode);
    }
}
