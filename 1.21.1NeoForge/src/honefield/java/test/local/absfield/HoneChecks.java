package test.local.absfield;

import com.abyssredemption.absmod.command.SoulCommands;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.item.SpectralBladeItem;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulRecord;
import com.abyssredemption.absmod.spirit.BladeSoulReference;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.abyssredemption.absmod.spirit.ResonanceEscrow;
import com.abyssredemption.absmod.spirit.SpiritTransformationService;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.util.DefaultGunAttachments;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;

/** Controlled inventory and combat history. The approved repairs still go through the real item. */
final class HoneChecks {
    private static final int SILVER_SLOT = 10;
    private static final int SUPPLY = 7;
    private static final String READY = "absmod:ember_honing_file_ready";
    private ItemStack file, named, original, expected;
    private BladeSoulRecord soul;
    private int rejected;

    static void check(boolean condition, String note) {
        if (!condition) throw new AssertionError(note);
    }

    static ItemStack item(String path) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(path)).orElseThrow().getDefaultInstance();
    }

    private static boolean awarded(ServerPlayer p) {
        var entry = p.server.getAdvancements().get(Petalweaver.id("progression/survey/hone"));
        check(entry != null, "hone advancement missing");
        return p.getAdvancements().getOrStartProgress(entry).isDone();
    }

    private static ItemStack wear(ItemStack target, int damage) {
        target.setDamageValue(damage);
        target.set(DataComponents.CUSTOM_NAME, Component.literal("Rowan"));
        target.set(DataComponents.REPAIR_COST, 7);
        var tag = new CompoundTag();
        tag.putString("field", "keep");
        target.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return target;
    }

    private static void history(ServerPlayer p, ItemStack target) {
        target.set(WeaponMastery.COMPONENT, new WeaponMastery.Record(UUID.randomUUID(),
                new WeaponMastery.Progress(37, 47, 2, 1)));
        target.enchant(p.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.UNBREAKING), 2);
    }

    private static void use(ServerPlayer p, InteractionHand hand) {
        p.setShiftKeyDown(true);
        try {
            p.gameMode.useItem(p, p.serverLevel(), p.getItemInHand(hand), hand);
        } finally {
            p.stopUsingItem();
            p.setShiftKeyDown(false);
        }
    }

    private void supplies(ServerPlayer p, int count) {
        var material = count == 0 ? ItemStack.EMPTY : item("ember_silver_ingot").copyWithCount(count);
        check(ItemStack.matches(p.getInventory().getItem(SILVER_SLOT), material)
                && ItemStack.matches(p.getInventory().getItem(1), named)
                && p.getMainHandItem() == file && ItemStack.matches(file, item("ember_honing_file")), "inventory changed");
    }

    private void deny(ServerPlayer p, ItemStack target, String reason) {
        var before = target.copy();
        p.setItemInHand(OFF_HAND, target);
        use(p, MAIN_HAND);
        check(p.getOffhandItem() == target && ItemStack.matches(before, target)
                && !awarded(p) && !p.getPersistentData().contains(READY), "unexpected repair " + reason);
        supplies(p, SUPPLY);
        p.setItemInHand(OFF_HAND, ItemStack.EMPTY);
        rejected++;
        System.out.println("HONE_DENIED " + reason);
    }

    void setup(ServerPlayer p) {
        var bag = p.getInventory();
        var floor = new BlockPos(0, 131, 0);
        for (var pos : BlockPos.betweenClosed(floor.offset(-4, 0, -4), floor.offset(4, 0, 4)))
            p.serverLevel().setBlockAndUpdate(pos, Blocks.CHERRY_PLANKS.defaultBlockState());
        p.serverLevel().setDayTime(2000);
        p.teleportTo(p.serverLevel(), .5, 132, .5, Set.of(), 0, -18);
        bag.clearContent();
        bag.selected = 0;
        file = item("ember_honing_file");
        p.setItemInHand(OFF_HAND, file);
        use(p, OFF_HAND);
        check(p.getOffhandItem() == file && !awarded(p) && !p.getPersistentData().contains(READY), "offhand file");
        p.setItemInHand(OFF_HAND, ItemStack.EMPTY);
        p.setItemInHand(MAIN_HAND, file);
        named = item("ember_silver_ingot");
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Gift"));
        bag.setItem(1, named.copy());
        bag.setItem(SILVER_SLOT, item("ember_silver_ingot").copyWithCount(SUPPLY));
        p.inventoryMenu.broadcastFullState();
    }

    void negative(ServerPlayer p) {
        var store = BladeSoulStore.forInitialization(p.server);
        deny(p, ItemStack.EMPTY, "empty");
        deny(p, new ItemStack(Items.IRON_PICKAXE), "intact");
        deny(p, wear(new ItemStack(Items.ELYTRA), 20), "special");
        var fixed = wear(new ItemStack(Items.IRON_AXE), 93);
        fixed.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        deny(p, fixed, "unbreakable");
        var gun = Petalweaver.id("blossom_gun");
        deny(p, GunItemBuilder.create().setId(gun).setCount(1)
                .putAllVirtualAttachment(DefaultGunAttachments.defaults(gun))
                .setFireMode(FireMode.SEMI).setAmmoCount(13).build(p.registryAccess()), "tacz");
        var foreign = wear(item("meow_blade_stage_2"), 100);
        BladeSoulService.initialize(store, foreign, UUID.randomUUID());
        deny(p, foreign, "foreign");
        var absent = wear(item("dark_meow_blade"), 100);
        absent.set(BladeSoulComponents.REFERENCE, new BladeSoulReference(UUID.randomUUID()));
        deny(p, absent, "missing");
        var owner = wear(item("meow_blade"), 1561);
        history(p, owner);
        BladeSoulService.initialize(store, owner, p.getUUID());
        BladeSoulService.setTestAffection(store, owner, 43);
        p.getInventory().setItem(23, owner.copy());
        deny(p, owner, "duplicate");
        p.getInventory().setItem(23, ItemStack.EMPTY);
        var escrow = ((ResonanceEscrow.Holder) p).absmod$resonance();
        escrow.setItem(0, new ItemStack(Items.PAPER));
        deny(p, owner, "escrow");
        escrow.setItem(0, ItemStack.EMPTY);
        p.setItemInHand(MAIN_HAND, owner);
        var spirit = SpiritTransformationService.manifest(p);
        var projection = p.getMainHandItem();
        check(projection.getItem() instanceof SpectralBladeItem, "missing projection");
        p.setItemInHand(MAIN_HAND, file);
        deny(p, projection, "spectral");
        deny(p, owner, "active_spirit");
        p.setItemInHand(MAIN_HAND, projection);
        SpiritTransformationService.recall(p, spirit, 0);
        original = p.getMainHandItem();
        check(ItemStack.matches(original, owner), "recall changed sword");
        p.setItemInHand(MAIN_HAND, file);
        p.setGameMode(GameType.CREATIVE);
        deny(p, original, "creative");
        p.setGameMode(GameType.SURVIVAL);
        p.getInventory().setItem(SILVER_SLOT, ItemStack.EMPTY);
        p.setItemInHand(OFF_HAND, original);
        expected = original.copy();
        soul = BladeSoulService.requireRecord(store, original);
        use(p, MAIN_HAND);
        unchanged(p, 0);
        p.inventoryMenu.broadcastFullState();
        System.out.println("HONE_NEGATIVE rejected=" + rejected + " named=protected");
    }

    void unchanged(ServerPlayer p, int count) {
        check(!awarded(p) && !p.getPersistentData().contains(READY), "preview charged");
        verify(p, count);
    }

    void restock(ServerPlayer p) {
        p.getInventory().setItem(SILVER_SLOT, item("ember_silver_ingot").copyWithCount(SUPPLY));
        p.inventoryMenu.broadcastFullState();
    }

    private void verify(ServerPlayer p, int count) {
        check(p.getOffhandItem() == original && ItemStack.matches(expected, original), "changed identity or components");
        check(BladeSoulService.requireRecord(BladeSoulStore.find(p.server).orElseThrow(), original).equals(soul), "soul edited");
        check(SoulCommands.findLoadedCopies(p.server, soul.soulId()).size() == 1, "not one original");
        supplies(p, count);
    }

    void bound(ServerPlayer p) {
        expected.setDamageValue(1171);
        check(awarded(p), "survival advancement missing");
        verify(p, SUPPLY - 1);
    }

    private ItemStack staff, staffAfter;

    void staff(ServerPlayer p) {
        bound(p);
        p.setItemInHand(OFF_HAND, ItemStack.EMPTY);
        p.getInventory().setItem(14, original);
        staff = wear(item("dark_blossom_staff"), 700);
        history(p, staff);
        staffAfter = staff.copy();
        staffAfter.setDamageValue(508);
        p.setItemInHand(OFF_HAND, staff);
        p.inventoryMenu.broadcastFullState();
    }

    void staffResult(ServerPlayer p) {
        check(p.getOffhandItem() == staff && ItemStack.matches(staffAfter, staff)
                && !p.getCooldowns().isOnCooldown(staff.getItem()), "offhand staff cast or replaced");
        supplies(p, SUPPLY - 2);
    }

    boolean extra(ServerPlayer p, int index) {
        if (p.server.overworld().getGameTime() < p.getPersistentData().getLong(READY)) return false;
        if (index == 0) {
            staffResult(p);
            p.setGameMode(GameType.ADVENTURE);
        }
        var target = switch (index) {
            case 0 -> wear(item("blossom_bow"), 260);
            case 1 -> wear(item("dark_meow_blade_stage_8"), 1810);
            case 2 -> wear(item("rose_gold_pickaxe"), 661);
            case 3 -> wear(new ItemStack(Items.DIAMOND_HELMET), 7);
            default -> throw new AssertionError("unknown gear");
        };
        if (index < 2) history(p, target);
        var expectedGear = target.copy();
        expectedGear.setDamageValue(Math.max(0, target.getDamageValue() - target.getMaxDamage() / 4));
        p.setItemInHand(OFF_HAND, target);
        use(p, MAIN_HAND);
        check(p.getOffhandItem() == target && ItemStack.matches(expectedGear, target), "repair failed " + index);
        long ready = p.getPersistentData().getLong(READY);
        check(ready == p.server.overworld().getGameTime() + 20, "wrong lock time");
        use(p, MAIN_HAND);
        check(p.getOffhandItem() == target && ItemStack.matches(expectedGear, target)
                && p.getPersistentData().getLong(READY) == ready, "second charge or item replacement");
        supplies(p, SUPPLY - 3 - index);
        System.out.println("HONE_EXTRA index=" + index + " same=true cooldown=20");
        return true;
    }

    void checkpoint(ServerPlayer p, Path path) {
        p.setGameMode(GameType.SURVIVAL);
        p.getInventory().setItem(14, ItemStack.EMPTY);
        p.setItemInHand(OFF_HAND, original);
        verify(p, 1);
        try {
            NbtIo.writeCompressed((CompoundTag) expected.save(p.registryAccess()), path);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        p.server.saveEverything(true, true, true);
    }

    void reopen(ServerPlayer p, Path path) {
        try {
            expected = ItemStack.parseOptional(p.registryAccess(), NbtIo.readCompressed(path, NbtAccounter.create(32768)));
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        file = p.getMainHandItem();
        original = p.getOffhandItem();
        named = item("ember_silver_ingot");
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Gift"));
        soul = BladeSoulService.requireRecord(BladeSoulStore.find(p.server).orElseThrow(), original);
        check(soul.ownerId().orElseThrow().equals(p.getUUID()) && soul.affection().orElseThrow() == 43
                && original.getDamageValue() == 1171 && awarded(p), "incorrect saved state");
        verify(p, 1);
    }
}
