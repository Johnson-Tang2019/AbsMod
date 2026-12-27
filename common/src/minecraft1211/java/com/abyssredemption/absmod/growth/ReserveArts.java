package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** One optional, weapon-bound fallback. PROPOSED batch size and capacity. */
public final class ReserveArts {
    public static final int MIN_RANK = 2, BATCH = 6, CAPACITY = 12;
    public static final String KEY = "absmod:reserve_art";
    private static final Slot EMPTY = new Slot(true, 0, 0), INVALID = new Slot(false, 0, 0);

    public enum State {
        READY, EMPTY, CHANGED, OWNER, BUSY, FINISHED, MODE, INVALID, RANK, PRIMARY, OCCUPIED, FULL, MATERIAL
    }

    public record Slot(boolean valid, int art, int uses) {
        public boolean present() { return valid && uses > 0; }
    }

    private ReserveArts() {}

    public static Item material(int art) {
        return BuiltInRegistries.ITEM.get(Petalweaver.id(switch (art) {
            case 1 -> "dawn_opal";
            case 2 -> "star_tide_crystal";
            case 3 -> "ember_silver_ingot";
            default -> throw new IllegalArgumentException("Unknown reserve art " + art);
        }));
    }

    public static Slot read(ItemStack weapon) {
        var data = weapon.get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(KEY)) return EMPTY;
        var owner = weapon.get(WeaponMastery.COMPONENT);
        return decode(data.copyTag(), owner == null ? null : owner.id());
    }

    static Slot decode(CompoundTag data, @Nullable UUID owner) {
        if (!data.contains(KEY)) return EMPTY;
        if (owner == null || !data.contains(KEY, Tag.TAG_COMPOUND)) return INVALID;
        var tag = data.getCompound(KEY);
        if (tag.size() != 4 || !tag.contains("v", Tag.TAG_INT) || tag.getInt("v") != 1
                || !tag.hasUUID("id") || !owner.equals(tag.getUUID("id"))
                || !tag.contains("art", Tag.TAG_INT) || !tag.contains("uses", Tag.TAG_INT)) return INVALID;
        int art = tag.getInt("art"), uses = tag.getInt("uses");
        return art < 1 || art > 3 || uses < 1 || uses > CAPACITY ? INVALID : new Slot(true, art, uses);
    }

    /** A malformed, foreign or future subrecord is never repaired implicitly. */
    static boolean replace(CompoundTag data, UUID owner, Slot expected, Slot next) {
        if (!expected.valid() || !next.valid() || !decode(data, owner).equals(expected)) return false;
        if (next.equals(EMPTY)) {
            data.remove(KEY);
        } else {
            if (next.art() < 1 || next.art() > 3 || next.uses() < 1 || next.uses() > CAPACITY) return false;
            var tag = new CompoundTag();
            tag.putInt("v", 1);
            tag.putUUID("id", owner);
            tag.putInt("art", next.art());
            tag.putInt("uses", next.uses());
            data.put(KEY, tag);
        }
        return true;
    }

    private static boolean write(ItemStack weapon, UUID owner, Slot expected, Slot next) {
        var mastery = weapon.get(WeaponMastery.COMPONENT);
        if (mastery == null || !mastery.id().equals(owner)) return false;
        var data = weapon.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!replace(data, owner, expected, next)) return false;
        if (data.isEmpty()) weapon.remove(DataComponents.CUSTOM_DATA);
        else weapon.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return true;
    }

    static State choice(Slot slot, int rank, int primary, int art) {
        if (!slot.valid() || art < 1 || art > 3) return State.INVALID;
        if (rank < MIN_RANK) return State.RANK;
        if (rank > WeaponPaths.MAX_RANK || primary < 1 || primary > 3) return State.INVALID;
        if (slot.present() && slot.art() != art) return State.OCCUPIED;
        if (primary == art) return State.PRIMARY;
        return slot.uses() > CAPACITY - BATCH ? State.FULL : State.READY;
    }

    public static int available(Inventory inventory, int art) {
        var wanted = material(art).getDefaultInstance();
        int count = 0;
        for (var stack : inventory.items) {
            if (!stack.isEmpty() && ItemStack.isSameItemSameComponents(stack, wanted)) count += stack.getCount();
        }
        return count;
    }

    static State check(Inventory inventory, ItemStack weapon, int art) {
        if (inventory.player.isSpectator() || inventory.player.isCreative()) return State.MODE;
        var progress = WeaponMastery.read(weapon);
        var state = choice(read(weapon), progress.rank(), progress.art(), art);
        if (state != State.READY) return state;
        var id = weapon.get(WeaponMastery.COMPONENT).id();
        for (int i = 0; i < inventory.getContainerSize(); ++i) {
            var other = inventory.getItem(i);
            var record = other.get(WeaponMastery.COMPONENT);
            if (other != weapon && record != null && id.equals(record.id())) return State.OWNER;
        }
        if (!MineralSteps.holdsWeapon(weapon)) return State.CHANGED;
        return available(inventory, art) > 0 ? State.READY : State.MATERIAL;
    }

    /** Only the currently open, version-checked workshop invokes this method. No slot swaps or item creation. */
    static boolean install(ServerPlayer player, ItemStack weapon, int art) {
        if (!Expedition.eligible(player) || check(player.getInventory(), weapon, art) != State.READY
                || !MineralSteps.original(player, weapon) || WeaponPaths.busy(player)) return false;
        var old = read(weapon);
        var wanted = material(art).getDefaultInstance();
        for (var stack : player.getInventory().items) {
            if (stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, wanted)) continue;
            var owner = weapon.get(WeaponMastery.COMPONENT).id();
            if (!write(weapon, owner, old, new Slot(true, art, old.uses() + BATCH))) return false;
            stack.shrink(1);
            return true;
        }
        return false;
    }

    static int fallback(Slot slot, int rank, int primary) {
        return rank >= MIN_RANK && rank <= WeaponPaths.MAX_RANK && primary >= 1 && primary <= 3
                && slot.present() && slot.art() != primary ? slot.art() : 0;
    }

    static Slot spend(Slot slot) {
        if (!slot.present()) throw new IllegalArgumentException("Empty reserve");
        return slot.uses() == 1 ? EMPTY : new Slot(true, slot.art(), slot.uses() - 1);
    }

    /** Reserve before callbacks so a successful activation cannot leave a copied stack fully charged. */
    static boolean attempt(ServerPlayer player, ItemStack weapon, Slot slot, java.util.function.BooleanSupplier effect) {
        if (!MineralSteps.original(player, weapon)) return false;
        var owner = weapon.get(WeaponMastery.COMPONENT).id();
        var pending = spend(slot);
        if (!write(weapon, owner, slot, pending)) return false;
        boolean applied = false;
        try {
            applied = effect.getAsBoolean();
            return applied;
        } finally {
            if (!applied) write(weapon, owner, pending, slot);
        }
    }

    static void record(ServerPlayer player, int art) {
        BladeAdvancements.award(player, "reserve/trigger");
        BladeAdvancements.award(player, "reserve/" + switch (art) {
            case 1 -> "dawn";
            case 2 -> "tide";
            case 3 -> "ember";
            default -> throw new IllegalArgumentException("Unknown reserve art " + art);
        });
    }

    static boolean legalSpend(Slot old, Slot next, int rank, int primary, long kills) {
        if (fallback(old, rank, primary) == 0 || !next.valid() || next.present() && next.art() != old.art())
            return false;
        int used = old.uses() - next.uses();
        return used > 0 && used <= kills;
    }

    /** Normalize only a proved decrease on the comparison copy. All other component differences still break a hold. */
    static void projectSpend(ItemStack copy, ItemStack after, long kills) {
        var old = read(copy);
        if (!old.present()) return;
        var next = read(after);
        var owner = copy.get(WeaponMastery.COMPONENT);
        if (owner != null && legalSpend(old, next, owner.progress().rank(), owner.progress().art(), kills))
            write(copy, owner.id(), old, next);
    }
}
