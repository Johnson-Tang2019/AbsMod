package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.growth.SupplyPlan.Selection;
import com.abyssredemption.absmod.growth.WeaponPaths.Path;
import com.abyssredemption.absmod.item.BladeRoute;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Compare visible tiers with a fixed bill. This is never proof of payment or of an item's identity. */
public record SupplyReview(Kind kind, int stage) {
    public enum Kind { CURRENT, MULTIPLE, PARTIAL, REACHED, FINAL }

    /** Separate from normal planning, list edits, payments and reserve arts. All three IDs are positive. */
    public enum Action {
        PREVIEW, REPLACE, BACK;

        static final int FIRST = 1 << 29;

        int code(int version, int saved) {
            if (version < 1 || version > Short.MAX_VALUE || saved < 1 || saved > 4095) return -1;
            return (ordinal() + 1) * FIRST | (version << 12) | saved;
        }
    }

    private static final SupplyReview CURRENT = new SupplyReview(Kind.CURRENT, 0);
    private static final SupplyReview MULTIPLE = new SupplyReview(Kind.MULTIPLE, 0);

    static boolean advanced(Selection saved, Path item) {
        return item.role() == saved.source().role()
                && item.route() == (saved.convert() ? BladeRoute.DARK : saved.source().route())
                && saved.source().reaches(saved.convert(), item.stage());
    }

    /** Only the player-selected weapon can be a new starting point. Never repeat a conversion. */
    @Nullable
    static Selection next(@Nullable Selection saved, @Nullable Path selected) {
        if (saved == null || selected == null || !advanced(saved, selected) || selected.terminal()) return null;
        return new Selection(selected, false, Math.max(saved.target(), selected.stage() + 1));
    }

    /** A second possible starting weapon makes a completion claim ambiguous, even at the same tier. */
    static SupplyReview compare(Selection saved, List<Path> weapons) {
        Path found = null;
        int matches = 0;
        for (var item : weapons) {
            if (advanced(saved, item)) {
                found = item;
                matches++;
            } else if (saved.source().equals(item)) matches++;
        }
        if (found == null) return CURRENT;
        if (matches > 1) return MULTIPLE;
        Kind kind = found.terminal() ? Kind.FINAL : found.stage() >= saved.target() ? Kind.REACHED : Kind.PARTIAL;
        return new SupplyReview(kind, found.stage());
    }

    /** Include a weapon in the offhand, but keep the existing main-inventory-only material counts. */
    public static SupplyReview inspect(SupplyPlan.Snapshot plan, Inventory inventory) {
        if (plan.selection() == null || plan.lines().isEmpty()) return CURRENT;
        var paths = new ArrayList<Path>();
        for (int i = 0; i <= inventory.items.size(); ++i) {
            int slot = i == inventory.items.size() ? Inventory.SLOT_OFFHAND : i;
            var path = WeaponPaths.identify(inventory.getItem(slot));
            if (path != null) paths.add(path);
        }
        return compare(plan.selection(), paths);
    }

    public boolean needsReview() { return kind != Kind.CURRENT; }

    public Component hint() {
        if (!needsReview()) return Component.empty();
        var key = "supply.absmod.hud." + kind.name().toLowerCase(Locale.ROOT);
        return kind == Kind.MULTIPLE ? Component.translatable(key) : Component.translatable(key, stage);
    }
}
