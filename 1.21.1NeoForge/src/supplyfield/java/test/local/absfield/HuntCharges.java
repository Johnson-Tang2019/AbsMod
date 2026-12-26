package test.local.absfield;

import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Keep a reference to the crafted staff, pay with real materials, then compare every price and the identity. */
final class HuntCharges {
    private static final Item STAFF = item("blossom_staff"), HEART = item("resonance_heart");
    private static final Item[] MATERIALS = {Items.PINK_PETALS, Items.AMETHYST_SHARD, item("cherry_crystal"),
            item("rose_gold_ingot"), Items.ECHO_SHARD};
    private static final int[] POINTS = {4, 12, 30};
    private static final int[][] COSTS = {{2, 4, 0, 0, 0}, {0, 0, 2, 1, 0}, {0, 0, 4, 2, 1}};
    final ServerPlayer player;
    final SupplyGather hands;
    final ItemStack staff;
    final int art;
    private UUID id;
    private int rank;

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", path)).orElseThrow();
    }

    HuntCharges(ServerPlayer player, int art) {
        this.player = player;
        this.art = art;
        hands = new SupplyGather(player);
        check(hands.count(STAFF) == 1 && hands.count(HEART) == 1, "Missing crafted kit");
        hands.select(STAFF);
        staff = player.getMainHandItem();
        check(!staff.isDamaged() && !staff.has(WeaponMastery.COMPONENT), "Unclean weapon");
        for (int i = 0; i < MATERIALS.length; ++i)
            check(hands.count(MATERIALS[i]) >= COSTS[0][i] + COSTS[1][i] + COSTS[2][i], "Missing " + MATERIALS[i]);
    }

    int rank() { return rank; }

    boolean due(int kills) { return rank < POINTS.length && kills == POINTS[rank]; }

    UUID verify(int kills) {
        var record = staff.get(WeaponMastery.COMPONENT);
        check(record != null && record.progress().kills() == kills && record.progress().points() == kills
                && record.progress().rank() == rank && record.progress().art() == (rank == 0 ? 0 : art), "Wrong credit " + record);
        if (id == null) id = record.id();
        check(record.id().equals(id) && hands.count(STAFF) == 1 && hands.count(HEART) == 1, "Changed weapon");
        return id;
    }

    void open() {
        hands.select(HEART);
        player.setShiftKeyDown(true);
        try {
            check(player.gameMode.useItem(player, player.serverLevel(), player.getMainHandItem(),
                    InteractionHand.MAIN_HAND).consumesAction(), "Rejected heart");
        } finally {
            player.setShiftKeyDown(false);
        }
        check(player.containerMenu instanceof TemperingMenu menu && menu.weapon() == staff, "No staff preview");
    }

    void pay(int kills, long elapsed) {
        verify(kills);
        var menu = (TemperingMenu) player.containerMenu;
        int[] bag = new int[MATERIALS.length];
        for (int i = 0; i < bag.length; ++i) bag[i] = hands.count(MATERIALS[i]);
        int level = player.experienceLevel, wear = staff.getDamageValue();
        float fraction = player.experienceProgress;
        check(due(kills) && menu.weapon() == staff && menu.check(false, art) == TemperingMenu.State.READY,
                "Cannot pay " + menu.check(false, art) + " at " + kills + " level " + level);
        int button = menu.action(false, art);
        check(menu.clickMenuButton(player, button) && menu.done() && !menu.clickMenuButton(player, button),
                "Wrong confirmation count");
        for (int i = 0; i < bag.length; ++i)
            check(hands.count(MATERIALS[i]) == bag[i] - COSTS[rank][i], "Wrong cost " + MATERIALS[i]);
        ++rank;
        check(player.experienceLevel == level - rank && player.experienceProgress == fraction
                && staff.getDamageValue() == wear, "Wrong experience or durability");
        System.out.println("HUNT_PAY kills=" + kills + " id=" + verify(kills) + " rank=" + rank + " art=" + art
                + " before=" + level + " after=" + player.experienceLevel + " wear=" + wear + " ticks=" + elapsed);
    }

    void close() {
        player.closeContainer();
        hands.select(STAFF);
        check(player.getMainHandItem() == staff, "Lost staff");
    }
}
