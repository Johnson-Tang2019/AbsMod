package test.local.absfield;

import static test.local.absfield.UpgradeChecks.*;

import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.neoforge.arsenal.PetalGuns;
import com.abyssredemption.absmod.neoforge.arsenal.PetalUpgradePayload;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.inventory.GunSmithTableMenu;
import com.tacz.guns.util.DefaultGunAttachments;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/** Two independent, fired guns. Never call the upgrade handler or change the live GunId from the test. */
final class GunBranchChecks {
    private static final int DARK = 3, DAY = 4;
    private static final List<Item> DARK_COST = List.of(Items.CRYING_OBSIDIAN, Items.OBSIDIAN, Items.MAGMA_CREAM,
            Items.WITHER_SKELETON_SKULL, Items.SCULK_CATALYST, Items.ANCIENT_DEBRIS, Items.NETHERITE_INGOT, Items.NETHER_STAR);
    private static final List<Item> DAY_COST = List.of(Items.COPPER_INGOT, Items.AMETHYST_BLOCK, Items.GOLD_INGOT,
            Items.DIAMOND, Items.BLAZE_ROD, Items.ECHO_SHARD, Items.NETHERITE_INGOT, Items.NETHER_STAR);
    private final Map<Item, Integer> balance = new LinkedHashMap<>();
    private ItemStack darkOriginal, dayOriginal;
    private volatile int paid = -1;
    private int sent;

    static ItemStack secondGun(ServerPlayer player, ItemStack first) {
        var key = Petalweaver.id("blossom_gun");
        var gun = GunItemBuilder.create().setId(key).setCount(1).setFireMode(FireMode.SEMI)
                .putAllVirtualAttachment(DefaultGunAttachments.defaults(key)).setAmmoCount(13).build(player.registryAccess());
        first.set(DataComponents.CUSTOM_NAME, Component.literal("Moonrise"));
        gun.set(DataComponents.CUSTOM_NAME, Component.literal("Sunrise"));
        check(WeaponMastery.imprint(gun, 3, 3), "second gun imprint");
        return gun;
    }

    private static ResourceLocation id(int slot, int completed) {
        int stage = slot == DARK ? Math.min(completed, 8) : Math.max(1, completed - 7);
        return Petalweaver.id((slot == DARK && completed > 0 ? "dark_" : "") + "blossom_gun"
                + (stage <= 1 ? "" : "_stage_" + stage));
    }

    private static Item catalyst(int step) {
        return step == 0 ? Items.ECHO_SHARD : Items.PINK_PETALS;
    }

    private static Item material(int step) {
        return step < 8 ? DARK_COST.get(step) : DAY_COST.get(step - 8);
    }

    void begin(ServerPlayer player, ItemStack dark, ItemStack day) {
        var bag = player.getInventory();
        check(bag.getItem(DARK) == dark && player.getMainHandItem() == day, "wrong combat originals");
        darkOriginal = dark.copy();
        dayOriginal = day.copy();
        bag.clearContent();
        bag.setItem(DARK, dark);
        bag.setItem(DAY, day);
        for (int i = 0; i < 16; i++) {
            balance.merge(catalyst(i), 1, Integer::sum);
            balance.merge(material(i), 1, Integer::sum);
        }
        // Keep one spare of every ingredient, so an erroneous replay can actually debit the inventory.
        balance.replaceAll((key, count) -> key == Items.COPPER_INGOT ? 0 : count + 1);
        int slot = 10;
        for (var entry : balance.entrySet()) {
            if (entry.getValue() > 0) bag.setItem(slot++, new ItemStack(entry.getKey(), entry.getValue()));
        }
        verify(player, 0);
        openBench(player);
        paid = 0;
    }

    /** Wait for each real inventory update before sending the next pair of identical requests. */
    void client(LocalPlayer player, GunSmithTableMenu table) {
        int step = paid;
        if (sent != step || step < 0 || step > 16) return;
        var bag = player.getInventory();
        for (int slot : new int[]{DARK, DAY})
            if (!id(slot, step).equals(PetalGuns.source(bag.getItem(slot)))) return;
        sent++;
        if (step == 0) {
            // The first successful conversion is an ordered barrier after this copper-free request.
            send(player, table, DAY, false);
        }
        if (step == 16) {
            for (int slot : new int[]{DARK, DAY}) {
                send(player, table, slot, false);
                send(player, table, slot, true);
            }
            player.closeContainer();
            return;
        }
        int slot = step < 8 ? DARK : DAY;
        var request = new PetalUpgradePayload(table.containerId, slot, PetalGuns.source(bag.getItem(slot)), step == 0);
        PacketDistributor.sendToServer(request);
        PacketDistributor.sendToServer(request);
    }

    private static void send(LocalPlayer player, GunSmithTableMenu table, int slot, boolean convert) {
        PacketDistributor.sendToServer(new PetalUpgradePayload(table.containerId, slot,
                PetalGuns.source(player.getInventory().getItem(slot)), convert));
    }

    boolean complete(ServerPlayer player) {
        int step = paid;
        var bag = player.getInventory();
        if (step == 16) {
            if (player.containerMenu != player.inventoryMenu) return false;
            verify(player, 16);
            check(balance.values().stream().allMatch(left -> left == 1), "wrong material remainder");
            System.out.println("FIELD_RESULT gunBench=network payments=16 replays=16 missing=blocked caps=4 spareEach=1");
            return true;
        }
        check(player.containerMenu instanceof GunSmithTableMenu, "gun menu closed early at " + step);
        int slot = step < 8 ? DARK : DAY;
        var current = PetalGuns.source(bag.getItem(slot));
        if (id(slot, step).equals(current)) return false;
        balance.merge(catalyst(step), -1, Integer::sum);
        balance.merge(material(step), -1, Integer::sum);
        verify(player, step + 1);
        if (step == 0) {
            balance.put(Items.COPPER_INGOT, 2);
            bag.setItem(8, new ItemStack(Items.COPPER_INGOT, 2));
            player.inventoryMenu.broadcastFullState();
        }
        System.out.println("FIELD_RESULT gunPayment=" + (step + 1) + " id=" + current + " catalyst=" + catalyst(step)
                + " material=" + material(step) + " ammo=" + IGun.getIGunOrNull(bag.getItem(slot)).getCurrentAmmoCount(bag.getItem(slot)));
        paid = step + 1;
        return false;
    }

    private void verify(ServerPlayer player, int completed) {
        var bag = player.getInventory();
        balance.forEach((item, count) -> check(bag.countItem(item) == count, "wrong debit " + item + " at " + completed));
        guns(player, DAY, completed);
        for (int slot : new int[]{DARK, DAY}) {
            var copy = bag.getItem(slot).copy();
            IGun.getIGunOrNull(copy).setGunId(copy, id(slot, 0));
            check(ItemStack.matches(copy, slot == DARK ? darkOriginal : dayOriginal), "changes beyond GunId " + slot);
        }
    }

    private static void guns(ServerPlayer player, int daySlot, int completed) {
        var bag = player.getInventory();
        check(bag.items.stream().filter(s -> PetalGuns.source(s) != null).count() == 2, "wrong number of guns");
        for (int slot : new int[]{DARK, DAY}) {
            boolean dark = slot == DARK;
            var stack = bag.getItem(dark ? DARK : daySlot);
            var gun = IGun.getIGunOrNull(stack);
            expect(stack, 1, 1, dark ? 2 : 3, dark ? 2 : 3);
            check(stack.getCount() == 1 && id(slot, completed).equals(PetalGuns.source(stack))
                    && stack.getHoverName().getString().equals(dark ? "Moonrise" : "Sunrise")
                    && gun.getCurrentAmmoCount(stack) == (dark ? 19 : 12)
                    && gun.getFireMode(stack) == (dark ? FireMode.AUTO : FireMode.SEMI)
                    && Petalweaver.id("snowfall").equals(gun.getAttachmentId(stack, AttachmentType.SCOPE)), "gear " + slot);
        }
        check(!bag.getItem(DARK).get(WeaponMastery.COMPONENT).id().equals(
                bag.getItem(daySlot).get(WeaponMastery.COMPONENT).id()), "shared gun identity");
    }

    static String snapshot(ServerPlayer player, int daySlot) {
        guns(player, daySlot, 16);
        System.out.println("FIELD_RESULT gunSave=normal_IX+dark_VIII unique=2 ammo=12+19 modes=semi+auto scopes=snowfall");
        return player.getInventory().getItem(DARK).save(player.registryAccess()) + "\n"
                + player.getInventory().getItem(daySlot).save(player.registryAccess()) + "\n";
    }
}
