package com.abyssredemption.absmod.neoforge.arsenal;

import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.attachment.AttachmentType;
import com.tacz.guns.api.item.builder.BlockItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.block.entity.GunSmithTableBlockEntity;
import com.tacz.guns.init.ModBlocks;
import com.tacz.guns.inventory.GunSmithTableMenu;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/** Called on the integrated server thread in a disposable survival world. */
public final class ArsenalChecks {
    private static final ResourceLocation FIRST = Petalweaver.id("blossom_gun");
    private static final ResourceLocation OPTIC = Petalweaver.id("snowfall");
    private static final ResourceLocation AMMO_BENCH = ResourceLocation.parse("tacz:ammo_workbench");
    private static final BlockPos BENCH_POS = new BlockPos(0, 215, 3);

    private ArsenalChecks() {}

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("Arsenal: " + label);
    }

    static boolean has(ServerPlayer player, String path) {
        var advancement = player.server.getAdvancements().get(Petalweaver.id("progression/" + path));
        check(advancement != null, "missing advancement " + path);
        return player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    public static void prepare(ServerPlayer player) {
        var file = ServerQuestFile.INSTANCE;
        check(file.getChapter(0x1C4E810187B7DDC2L).getQuests().size() == 175, "quest chapter");
        var bag = player.getInventory();
        bag.clearContent();
        bag.add(new ItemStack(Items.IRON_INGOT, 16));
        bag.add(new ItemStack(Items.CHERRY_PLANKS, 8));
        bag.add(new ItemStack(Items.AMETHYST_SHARD, 5));
        bag.add(new ItemStack(Items.PINK_PETALS, 9));
        bag.add(new ItemStack(Items.COPPER_INGOT, 2));
        player.inventoryMenu.broadcastFullState();
        for (String path : List.of("petal_hit", "petal_reload", "petal_charge", "blossom_gun_stage_9"))
            System.out.println("PETAL_PROGRESS " + path + "=" + has(player, path));
    }

    public static void craft(ServerPlayer player) {
        check(has(player, "petal_bench"), "visit bench");
        var menu = (GunSmithTableMenu) player.containerMenu;
        var bag = player.getInventory();
        var recipe = Petalweaver.id("arsenal/blossom_gun");
        var ammo = Petalweaver.id("arsenal/petal_charge");
        var ammoBench = new GunSmithTableMenu(81, bag, AMMO_BENCH);
        for (var key : List.of(recipe, recipe, ammo)) {
            var station = key.equals(ammo) ? ammoBench : menu;
            var recipes = player.level().getRecipeManager();
            var entry = (com.tacz.guns.crafting.GunSmithTableRecipe) recipes.byKey(key).orElseThrow().value();
            System.out.println("PETAL_STATION " + key + " " + entry.getTab() + " " + station.getBlockId());
            check(station.canSelectRecipe(key, recipes), "cannot select " + key);
            station.doCraft(key, player);
        }
        menu.doCraft(recipe, player);
        check(bag.isEmpty(), "recipe cost mismatch");
        for (var drop : player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                player.getBoundingBox().inflate(2))) {
            drop.setNoPickUpDelay();
            drop.playerTouch(player);
        }
        var guns = bag.items.stream().filter(s -> FIRST.equals(PetalGuns.source(s))).toList();
        var cells = bag.items.stream().filter(s -> IAmmo.getIAmmoOrNull(s) instanceof IAmmo
                && IAmmo.getIAmmoOrNull(s).getAmmoId(s).equals(Petalweaver.AMMO)).toList();
        System.out.println("PETAL_CRAFT " + guns.size() + " " + cells + " " + bag.items.stream()
                .filter(s -> !s.isEmpty()).toList());
        check(guns.size() == 2 && cells.size() == 1 && cells.getFirst().getCount() == 64
                && bag.items.stream().filter(s -> !s.isEmpty()).count() == 3, "native costs");
        var first = guns.getFirst();
        var weapon = IGun.getIGunOrNull(first);
        System.out.println("PETAL_NATIVE " + first.getComponents() + " zoom=" + weapon.getAimingZoom(first));
        check(OPTIC.equals(weapon.getAttachmentId(first, AttachmentType.SCOPE)), "scope on crafted gun");
        bag.clearContent();
        bag.setItem(0, first);
        bag.setItem(1, guns.getLast());
        bag.setItem(2, cells.getFirst());
        first.set(DataComponents.CUSTOM_NAME, Component.literal("初雪"));
        weapon.setFireMode(first, FireMode.SEMI);
        weapon.setCurrentAmmoCount(first, 5);
        int id = menu.containerId;
        var request = new PetalUpgradePayload(id, 0, FIRST, false);
        check(!PetalGuns.upgrade(player, request), "free upgrade");
        bag.add(new ItemStack(Items.COPPER_INGOT));
        bag.add(new ItemStack(Items.PINK_PETALS));
        check(!PetalGuns.upgrade(player, new PetalUpgradePayload(id - 1, 0, FIRST, false)), "foreign menu");
        check(!PetalGuns.upgrade(player, new PetalUpgradePayload(id, 36, FIRST, false)), "out of bounds");
        check(!PetalGuns.upgrade(player, new PetalUpgradePayload(id, 2, FIRST, false)), "wrong slot");
        check(!PetalGuns.upgrade(player, new PetalUpgradePayload(id, 0, OPTIC, false)), "wrong gun");
        checkBenchReplacement(player, menu, request);
        player.inventoryMenu.broadcastFullState();
    }

    private static void replaceBench(ServerPlayer player, BlockState state, ResourceLocation id) {
        var level = player.serverLevel();
        var stack = BlockItemBuilder.create(state.getBlock()).setId(id).build();
        check(level.setBlockAndUpdate(BENCH_POS, state), "replace station " + id);
        state.getBlock().setPlacedBy(level, BENCH_POS, state, player, stack);
        check(level.getBlockEntity(BENCH_POS) instanceof GunSmithTableBlockEntity table
                && id.equals(table.getId()), "live station " + id);
    }

    private static void checkBenchReplacement(ServerPlayer player, GunSmithTableMenu menu, PetalUpgradePayload request) {
        var bag = player.getInventory();
        var original = player.serverLevel().getBlockState(BENCH_POS);
        check(bag.countItem(Items.COPPER_INGOT) == 1 && bag.countItem(Items.PINK_PETALS) == 1, "full upgrade costs");
        var before = bag.items.stream().map(ItemStack::copy).toList();
        try {
            replaceBench(player, ModBlocks.WORKBENCH_111.get().defaultBlockState(), AMMO_BENCH);
            check(player.containerMenu == menu && Petalweaver.BENCH.equals(menu.getBlockId()), "stale gun menu");
            check(!PetalGuns.upgrade(player, request), "ammo station accepted upgrade from old menu");
            for (int slot = 0; slot < before.size(); ++slot) {
                check(ItemStack.matches(before.get(slot), bag.items.get(slot)), "station swap changed slot " + slot);
            }
        } finally {
            replaceBench(player, original, Petalweaver.BENCH);
        }
        // The next GUI click sends this exact request through the still-open menu.
        check(player.containerMenu == menu, "gun menu closed on station restore");
        System.out.println("PETAL_STATION_SWAP_REJECTED unchanged inventory, original menu restored");
    }

    public static void checkPanel(ServerPlayer player) {
        var bag = player.getInventory();
        var first = bag.getItem(0);
        check(Petalweaver.id("blossom_gun_stage_2").equals(PetalGuns.source(first)), "GUI upgrade");
        check(FIRST.equals(PetalGuns.source(bag.getItem(1))), "other gun");
        check(bag.countItem(Items.PINK_PETALS) == 0 && bag.countItem(Items.COPPER_INGOT) == 0, "GUI costs");
        bag.add(new ItemStack(Items.ECHO_SHARD));
        bag.add(new ItemStack(Items.CRYING_OBSIDIAN));
        player.inventoryMenu.broadcastFullState();
        System.out.println("PETAL_PANEL_PASS");
    }

    public static void stages(ServerPlayer player) {
        var bag = player.getInventory();
        int menu = player.containerMenu.containerId;
        check(Petalweaver.id("dark_blossom_gun").equals(PetalGuns.source(bag.getItem(1))), "GUI convert");
        check(bag.countItem(Items.ECHO_SHARD) == 0 && bag.countItem(Items.CRYING_OBSIDIAN) == 0, "convert costs");
        for (int slot = 0; slot < 2; ++slot) {
            for (int i = 0; i < 7; ++i) {
                var current = PetalGuns.source(bag.getItem(slot));
                var step = Petalweaver.upgrade(current, false).orElseThrow();
                var request = new PetalUpgradePayload(menu, slot, current, false);
                bag.add(new ItemStack(step.catalyst()));
                bag.add(new ItemStack(step.material()));
                check(PetalGuns.upgrade(player, request), "tier " + step);
                check(!PetalGuns.upgrade(player, request), "replay " + step);
                check(bag.countItem(step.catalyst()) == 0 && bag.countItem(step.material()) == 0, "cost " + step);
                check(has(player, step.result().getPath()), "progress " + step);
            }
            var end = PetalGuns.source(bag.getItem(slot));
            check(!PetalGuns.upgrade(player, new PetalUpgradePayload(menu, slot, end, false)), "cap");
            check(!PetalGuns.upgrade(player, new PetalUpgradePayload(menu, slot, end, true)), "branch at cap");
        }
        verifyGear(player);
        System.out.println("PETAL_STAGES_PASS ordinary=9 dusk=8");
    }

    public static void verifyGear(ServerPlayer player) {
        var bag = player.getInventory();
        var day = bag.getItem(0);
        var gun = IGun.getIGunOrNull(day);
        check(Petalweaver.id("blossom_gun_stage_9").equals(PetalGuns.source(day)), "day cap");
        check(Petalweaver.id("dark_blossom_gun_stage_8").equals(PetalGuns.source(bag.getItem(1))), "dusk cap");
        check(day.getHoverName().getString().equals("初雪") && gun.getCurrentAmmoCount(day) == 5
                && gun.getFireMode(day) == FireMode.SEMI && OPTIC.equals(gun.getAttachmentId(day, AttachmentType.SCOPE)),
                "state after upgrades");
    }

    public static void quests(ServerPlayer player) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(player).orElseThrow();
        for (int i = 1; i <= 25; ++i) {
            var quest = file.getQuest(0x56D0715C11000000L + i);
            check(team.isCompleted(quest), "FTB pending " + i);
        }
        System.out.println("PETAL_QUEST_PASS 25/25");
    }
}
