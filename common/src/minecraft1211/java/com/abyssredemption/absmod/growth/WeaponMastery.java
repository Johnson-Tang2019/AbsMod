package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** A weapon's own history travels with its components. Reading an old item never gives it an identity. */
public final class WeaponMastery {
    public record Progress(int kills, int points, int rank, int art) {
        private static final Progress EMPTY = new Progress(0, 0, 0, 0);

        Progress defeated(int earned) {
            return new Progress(Math.min(kills, Integer.MAX_VALUE - 1) + 1,
                    Math.min(points, Integer.MAX_VALUE - earned) + earned, rank, art);
        }
    }

    /** Separate from blade_soul. Unbound swords and all ranged weapons remain freely transferable. */
    public record Record(UUID id, Progress progress) {
        private static final Codec<Integer> TOTAL = Codec.intRange(0, Integer.MAX_VALUE);
        private static final Codec<Integer> CHOICE = Codec.intRange(0, 3);
        private static final Codec<Record> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                UUIDUtil.CODEC.fieldOf("id").forGetter(Record::id),
                TOTAL.fieldOf("kills").forGetter(value -> value.progress().kills()),
                TOTAL.fieldOf("points").forGetter(value -> value.progress().points()),
                CHOICE.fieldOf("rank").forGetter(value -> value.progress().rank()),
                CHOICE.fieldOf("art").forGetter(value -> value.progress().art())
        ).apply(instance, (id, kills, points, rank, art) -> new Record(id, new Progress(kills, points, rank, art))));
    }

    @FunctionalInterface
    public interface OnDefeat {
        void accept(ServerPlayer player, LivingEntity target, ItemStack weapon, int pointsEarned, boolean triggered);
    }

    /** Optional richer callback. Existing integrations can continue accepting a boolean. */
    @FunctionalInterface
    public interface ArtFeedback extends OnDefeat {
        void acceptArt(ServerPlayer player, LivingEntity target, ItemStack weapon, int pointsEarned, int activatedArt);

        @Override
        default void accept(ServerPlayer player, LivingEntity target, ItemStack weapon, int pointsEarned, boolean triggered) {
            acceptArt(player, target, weapon, pointsEarned, triggered ? read(weapon).art() : 0);
        }
    }

    public static final DataComponentType<Record> COMPONENT =
            DataComponentType.<Record>builder().persistent(Record.CODEC).build();
    private WeaponMastery() {}

    static Role role(ItemStack stack) {
        var path = WeaponPaths.identify(stack);
        return path == null ? null : path.role();
    }

    public static boolean supports(ItemStack stack) {
        return role(stack) != null;
    }

    public static Progress read(ItemStack stack) {
        var record = stack.get(COMPONENT);
        return record == null || !supports(stack) ? Progress.EMPTY : record.progress();
    }

    public static boolean hasHistory(ItemStack stack) {
        return stack.has(COMPONENT) && supports(stack);
    }

    /** Mutate only the selected stack or a preview copy. Costs and authority belong to the workshop. */
    public static boolean imprint(ItemStack stack, int rank, int art) {
        if (rank < 0 || rank > WeaponPaths.MAX_RANK || art < 0 || art > WeaponPaths.ARTS
                || (rank == 0) != (art == 0) || !supports(stack)) return false;
        var old = read(stack);
        if (rank < old.rank()) return false;
        write(stack, new Progress(old.kills(), old.points(), rank, art));
        return true;
    }

    static UUID identify(ItemStack stack) {
        var record = stack.get(COMPONENT);
        return record != null ? record.id() : write(stack, Progress.EMPTY);
    }

    static UUID write(ItemStack stack, Progress next) {
        var previous = stack.get(COMPONENT);
        var id = previous == null ? UUID.randomUUID() : previous.id();
        stack.set(COMPONENT, new Record(id, next));
        return id;
    }

    /** Compare only legal combat changes. Actual slot and object replacement are still gated by the server. */
    public static boolean synchronizedKill(ItemStack before, ItemStack after) {
        var old = before.get(COMPONENT);
        var update = after.get(COMPONENT);
        if (update == null || old != null && !old.id().equals(update.id())
                || !before.is(after.getItem()) || before.getDamageValue() > after.getDamageValue()) return false;
        var current = old == null ? Progress.EMPTY : old.progress();
        var next = update.progress();
        long kills = (long) next.kills() - current.kills();
        long points = (long) next.points() - current.points();
        if (current.rank() != next.rank() || current.art() != next.art()
                || kills <= 0 || points < 0 || points > 5L * kills
                || points < kills && next.points() != Integer.MAX_VALUE) return false;
        var copy = before.copy();
        copy.set(COMPONENT, update);
        copy.setDamageValue(after.getDamageValue());
        if (old != null) ReserveArts.projectSpend(copy, after, kills);
        return ItemStack.isSameItemSameComponents(copy, after);
    }
}
