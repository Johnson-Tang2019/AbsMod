package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import com.abyssredemption.absmod.item.BlossomWeaponStage;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.ResonanceMenu;
import com.abyssredemption.absmod.spirit.ResonanceMenu.Cost;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Views of existing tier recipes and an independent, non-destructive tempering track. */
public final class WeaponPaths {
    public static final int MAX_RANK = 3;
    public static final int ARTS = 3;
    private static Function<ItemStack, ResourceLocation> gunId = stack -> null;
    private static Predicate<ServerPlayer> reloading = player -> false;

    private WeaponPaths() {}

    public static void bindGuns(Function<ItemStack, ResourceLocation> source, Predicate<ServerPlayer> busy) {
        gunId = source;
        reloading = busy;
    }

    public static boolean busy(ServerPlayer player) {
        return reloading.test(player);
    }

    public record Path(Role role, BladeRoute route, int stage) {
        public boolean terminal() { return !route.accepts(stage + 1); }
        public boolean canConvert() { return role != Role.BLADE && route == BladeRoute.NORMAL && stage == 1; }
        public int requiredBond() {
            return role == Role.BLADE && !terminal() ? ResonanceMenu.affection(route, stage + 1) : 0;
        }
        public boolean needsMirror() { return role == Role.BLADE && route == BladeRoute.NORMAL && stage == 8; }

        public int firstTarget(boolean convert) { return convert ? 1 : stage + 1; }

        public boolean reaches(boolean convert, int target) {
            return (!convert || canConvert()) && target >= firstTarget(convert)
                    && (convert ? BladeRoute.DARK : route).accepts(target);
        }

        public List<Cost> next(boolean convert) {
            if (terminal() || (convert && !canConvert())) return List.of();
            if (role == Role.BLADE) return ResonanceMenu.costs(route, stage + 1);
            var current = new BlossomWeaponStage(route, stage);
            return Petalweaver.upgrade(Petalweaver.id(current.itemId("gun")), convert)
                    .map(plan -> List.of(new Cost(plan.catalyst(), 1), new Cost(plan.material(), 1)))
                    .orElseThrow();
        }
    }

    public static Path identify(ItemStack stack) {
        if (stack.isEmpty() || stack.getCount() != 1) return null;
        if (stack.getItem() instanceof MeowBladeItem blade)
            return new Path(Role.BLADE, blade.stage().route(), blade.stage().number());
        if (stack.getItem() instanceof BlossomBowItem bow)
            return new Path(Role.BOW, bow.stage().route(), bow.stage().number());
        if (stack.getItem() instanceof BlossomStaffItem staff)
            return new Path(Role.STAFF, staff.stage().route(), staff.stage().number());
        var id = gunId.apply(stack);
        return id == null ? null : Petalweaver.stage(id).map(stage ->
                new Path(Role.GUN, stage.route(), stage.number())).orElse(null);
    }

    public record Price(int points, int levels, List<Cost> items) {}

    private static Item local(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", id)).orElseThrow();
    }

    // PROPOSED. Points are lifetime milestones, not a second currency that is spent.
    public static Price price(int rank) {
        return switch (rank) {
            case 1 -> new Price(4, 1, List.of(new Cost(Items.PINK_PETALS, 2), new Cost(Items.AMETHYST_SHARD, 4)));
            case 2 -> new Price(12, 2, List.of(new Cost(local("cherry_crystal"), 2), new Cost(local("rose_gold_ingot"), 1)));
            case 3 -> new Price(30, 3, List.of(new Cost(local("cherry_crystal"), 4),
                    new Cost(local("rose_gold_ingot"), 2), new Cost(Items.ECHO_SHARD, 1)));
            default -> throw new IllegalArgumentException("Unknown temper rank " + rank);
        };
    }

    public static Price changeArt() {
        return new Price(0, 0, List.of(new Cost(Items.PINK_PETALS, 1)));
    }
}
