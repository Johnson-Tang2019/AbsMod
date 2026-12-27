package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.growth.WeaponPaths.Path;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.spirit.ResonanceMenu.Cost;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.ToIntFunction;
import net.minecraft.world.item.Item;

/** A shopping list over the existing recipes. This never creates a stack or performs an upgrade. */
public final class UpgradePlan {
    private final Path source;
    private final boolean convert;
    private final int target;
    private final Path lastInput;
    private final List<Cost> lastStep, total;

    public UpgradePlan(Path source, boolean convert, int target) {
        if (!source.reaches(convert, target)) throw new IllegalArgumentException("Unreachable upgrade target");
        this.source = source;
        this.convert = convert;
        this.target = target;
        // Keep the first appearance order so that extending a route never reshuffles earlier materials.
        var quantities = new LinkedHashMap<Item, Integer>();
        Path input = source;
        List<Cost> bill = List.of();
        for (int tier = source.firstTarget(convert); tier <= target; ++tier) {
            if (tier > source.firstTarget(convert)) input = new Path(source.role(), route(), tier - 1);
            bill = input.next(convert && tier == 1);
            for (var cost : bill) quantities.merge(cost.item(), cost.count(), Integer::sum);
        }
        lastInput = input;
        lastStep = List.copyOf(bill);
        total = quantities.entrySet().stream().map(e -> new Cost(e.getKey(), e.getValue())).toList();
    }

    public Path source() { return source; }
    public int target() { return target; }
    public BladeRoute route() { return convert ? BladeRoute.DARK : source.route(); }
    public int steps() { return target - source.firstTarget(convert) + 1; }
    public boolean startsWithConversion() { return convert; }
    public boolean hasNext() { return source.reaches(convert, target + 1); }
    public int lastTier() {
        int result = target;
        while (source.reaches(convert, result + 1)) result++;
        return result;
    }

    // Bond is a threshold on the same soul, not a fee to sum across tiers.
    public int requiredBond() { return lastInput.requiredBond(); }
    public boolean needsMirror() { return lastInput.needsMirror(); }
    public List<Cost> costs(boolean cumulative) { return cumulative ? total : lastStep; }

    public int missingKinds(boolean cumulative, ToIntFunction<Item> available) {
        int missing = 0;
        for (Cost cost : costs(cumulative)) if (available.applyAsInt(cost.item()) < cost.count()) missing++;
        return missing;
    }
}
