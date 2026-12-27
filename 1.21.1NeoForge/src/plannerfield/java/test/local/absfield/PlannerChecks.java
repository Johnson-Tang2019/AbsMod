package test.local.absfield;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.UpgradePlan;
import com.abyssredemption.absmod.growth.WeaponPaths.Path;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.spirit.ResonanceMenu.Cost;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import static test.local.absfield.PlannerField.check;

/** Walk every valid source and destination, including the irreversible tier-one branch. */
final class PlannerChecks {
    private static final Item[] DAY = {Items.COPPER_INGOT, Items.AMETHYST_BLOCK, Items.GOLD_INGOT, Items.DIAMOND,
            Items.BLAZE_ROD, Items.ECHO_SHARD, Items.NETHERITE_INGOT, Items.NETHER_STAR};
    private static final Item[] DARK = {Items.OBSIDIAN, Items.MAGMA_CREAM, Items.WITHER_SKELETON_SKULL,
            Items.SCULK_CATALYST, Items.ANCIENT_DEBRIS, Items.NETHERITE_INGOT, Items.NETHER_STAR};

    private static List<Cost> bill(Role role, boolean dark, int tier) {
        if (tier == 1) return List.of(new Cost(Items.ECHO_SHARD, 1), new Cost(Items.CRYING_OBSIDIAN, 1));
        if (role != Role.BLADE) return List.of(new Cost(Items.PINK_PETALS, 1),
                new Cost((dark ? DARK : DAY)[tier - 2], 1));
        if (dark) return switch (tier) {
            case 2 -> List.of(new Cost(Items.OBSIDIAN, 8));
            case 3 -> List.of(new Cost(Items.GOLD_INGOT, 8), new Cost(Items.BLAZE_ROD, 2));
            case 4 -> List.of(new Cost(Items.CRYING_OBSIDIAN, 8));
            case 5 -> List.of(new Cost(Items.GHAST_TEAR, 2));
            case 6 -> List.of(new Cost(Items.NETHERITE_SCRAP, 2));
            case 7 -> List.of(new Cost(Items.BLAZE_ROD, 8), new Cost(Items.ENDER_PEARL, 8));
            case 8 -> List.of(new Cost(Items.NETHERITE_INGOT, 1));
            default -> throw new AssertionError("Invalid dark tier");
        };
        return switch (tier) {
            case 2 -> List.of(new Cost(Items.AMETHYST_SHARD, 8), new Cost(Items.COPPER_INGOT, 8));
            case 3 -> List.of(new Cost(Items.DIAMOND, 2), new Cost(Items.LAPIS_LAZULI, 16));
            case 4 -> List.of(new Cost(Items.AMETHYST_BLOCK, 4), new Cost(Items.ENDER_PEARL, 4));
            case 5 -> List.of(new Cost(Items.DIAMOND, 4), new Cost(Items.BLAZE_ROD, 4));
            case 6 -> List.of(new Cost(Items.GHAST_TEAR, 2), new Cost(Items.PHANTOM_MEMBRANE, 4),
                    new Cost(Items.AMETHYST_BLOCK, 8));
            case 7 -> List.of(new Cost(Items.CHORUS_FRUIT, 16), new Cost(Items.SHULKER_SHELL, 2),
                    new Cost(Items.DIAMOND, 4));
            case 8 -> List.of(new Cost(Items.NETHER_STAR, 1), new Cost(Items.HEART_OF_THE_SEA, 1));
            case 9 -> List.of(new Cost(Items.AMETHYST_BLOCK, 16));
            default -> throw new AssertionError("Invalid ordinary tier");
        };
    }

    static void allRoutes() {
        int checked = 0;
        var sources = new java.util.HashSet<Item>();
        for (var role : Role.values()) for (var route : BladeRoute.values()) {
            for (int stage = 1; route.accepts(stage); stage++) {
                var source = new Path(role, route, stage);
                for (boolean turn : List.of(false, true)) {
                    boolean dark = turn || route == BladeRoute.DARK;
                    int end = dark ? 8 : 9;
                    boolean allowed = !turn || role != Role.BLADE && stage == 1 && route == BladeRoute.NORMAL;
                    int first = turn ? 1 : stage + 1;
                    Map<Item, Integer> expected = new LinkedHashMap<>();
                    for (int target = 0; target <= 10; target++) {
                        boolean valid = allowed && target >= first && target <= end;
                        check(source.reaches(turn, target) == valid, "reachability " + source + " target=" + target);
                        if (!valid) continue;
                        var plan = new UpgradePlan(source, turn, target);
                        var step = bill(role, dark, target);
                        check(plan.lastTier() == end && plan.steps() == target - first + 1
                                && plan.hasNext() == (target < end), "route bounds");
                        check(plan.costs(false).equals(step), "last step " + source);
                        for (Cost cost : step) expected.merge(cost.item(), cost.count(), Integer::sum);
                        var costs = expected.entrySet().stream().map(e -> new Cost(e.getKey(), e.getValue())).toList();
                        check(plan.costs(true).equals(costs) && costs.size() <= 14, "total " + source + " to " + target);
                        check(plan.needsMirror() == (role == Role.BLADE && target == 9), "mirror gate");
                        int[] thresholds = dark ? new int[]{0, 0, 5, 12, 22, 35, 50, 70, 100}
                                : new int[]{0, 0, 10, 25, 45, 70, 100, 140, 190, 250};
                        check(plan.requiredBond() == (role == Role.BLADE ? thresholds[target] : 0), "bond gate");
                        check(plan.missingKinds(true, item -> 0) == costs.size()
                                && plan.missingKinds(true, expected::get) == 0, "pack comparison");
                        sources.addAll(expected.keySet());
                        ++checked;
                    }
                }
            }
        }
        for (var item : sources) {
            String key = "mastery.absmod.plan.source." + BuiltInRegistries.ITEM.getKey(item).getPath();
            check(!Component.translatable(key).getString().equals(key), "no source tip " + key);
        }
        check(checked == 280 && sources.size() == 24, "route matrix count " + checked + " / " + sources.size());
        System.out.println("FIELD_RESULT routes=" + checked + " sources=" + sources.size());
    }
}
