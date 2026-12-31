package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.SupplyPlan.Selection;
import com.abyssredemption.absmod.growth.SupplyReview.Action;
import com.abyssredemption.absmod.growth.SupplyReview.Kind;
import com.abyssredemption.absmod.growth.WeaponPaths.Path;
import com.abyssredemption.absmod.item.BladeRoute;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;

/** Exercise the five-tag format, candidate comparisons, remaining bills and button codec without a world. */
public final class SupplyReviewCheck {
    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    private static List<Path> weapons() {
        var paths = new ArrayList<Path>();
        for (var role : Role.values()) {
            for (var route : BladeRoute.values()) {
                for (int stage = 1; stage <= (route == BladeRoute.DARK ? 8 : 9); stage++)
                    paths.add(new Path(role, route, stage));
            }
        }
        return paths;
    }

    private static void readLegacy(Selection saved) {
        var row = new CompoundTag();
        row.putString("role", saved.source().role().name().toLowerCase(Locale.ROOT));
        row.putString("route", saved.source().route().getSerializedName());
        row.putInt("stage", saved.source().stage());
        row.putBoolean("convert", saved.convert());
        row.putInt("target", saved.target());
        var before = row.copy();
        check(SupplyPlan.read(row) == saved.value() && row.equals(before), "legacy fields");
        row.putInt("future", 2);
        before = row.copy();
        check(SupplyPlan.read(row) < 0 && row.equals(before), "future record");
        row.remove("future");
        row.putInt("convert", 1);
        check(SupplyPlan.read(row) < 0, "wrong tag type");
    }

    private static void packets(int saved, Set<Integer> actions) {
        for (var action : Action.values()) {
            for (int version : new int[]{1, 2, 32765, 32766, 32767}) {
                int value = action.code(version, saved);
                check(value >= 1 << 29 && (value & 4095) == saved && ((value >>> 12) & 32767) == version
                        && actions.add(value), "overlapping button");
                var bytes = new FriendlyByteBuf(Unpooled.buffer());
                try {
                    var codec = ServerboundContainerButtonClickPacket.STREAM_CODEC;
                    var sent = new ServerboundContainerButtonClickPacket(91, value);
                    codec.encode(bytes, sent);
                    check(sent.equals(codec.decode(bytes)) && bytes.readableBytes() == 0, "button protocol");
                } finally {
                    bytes.release();
                }
            }
            check(action.code(0, saved) < 0 && action.code(32768, saved) < 0 && action.code(1, 0) < 0
                    && action.code(1, -1) < 0 && action.code(1, 4096) < 0, "invalid button fields");
        }
    }

    private static boolean compare(Selection saved, Path item) {
        var start = saved.source();
        boolean onRoute = start.role() == item.role() && (saved.convert() ? item.route() == BladeRoute.DARK
                : item.route() == start.route() && item.stage() > start.stage());
        boolean atCap = item.stage() == (item.route() == BladeRoute.DARK ? 8 : 9);
        Kind expected = !onRoute ? Kind.CURRENT : atCap ? Kind.FINAL
                : item.stage() >= saved.target() ? Kind.REACHED : Kind.PARTIAL;
        var result = SupplyReview.compare(saved, List.of(item));
        check(result.kind() == expected && result.stage() == (onRoute ? item.stage() : 0), "tier classification");
        var next = SupplyReview.next(saved, item);
        if (onRoute) {
            check(SupplyReview.compare(saved, List.of(item, start)).kind() == Kind.MULTIPLE, "starting copy");
            check(SupplyReview.compare(saved, List.of(start, item)).kind() == Kind.MULTIPLE, "inventory order");
            check(SupplyReview.compare(saved, List.of(item, item)).kind() == Kind.MULTIPLE, "duplicate weapons");
        }
        if (!onRoute || atCap) {
            check(next == null, "unrelated or terminal weapon");
            return false;
        }
        int goal = item.stage() < saved.target() ? saved.target() : item.stage() + 1;
        check(next != null && next.source().equals(item) && !next.convert() && next.target() == goal, "replacement");
        check(SupplyReview.next(next, item) == null, "repeat replacement");
        var plan = new UpgradePlan(next.source(), next.convert(), next.target());
        check(plan.steps() == goal - item.stage() && plan.route() == item.route(), "remaining steps");
        var costs = plan.costs(true);
        if (saved.convert()) {
            check(costs.stream().noneMatch(c -> c.item() == Items.CRYING_OBSIDIAN), "conversion charged again");
            if (item.stage() == 1 && goal == 2)
                check(costs.size() == 2 && costs.getFirst().item() == Items.PINK_PETALS
                        && costs.getLast().item() == Items.OBSIDIAN, "dark II");
        }
        if (item.role() == Role.BLADE && item.route() == BladeRoute.NORMAL && item.stage() == 2 && goal == 3)
            check(plan.requiredBond() == 25 && costs.size() == 2 && costs.getFirst().item() == Items.DIAMOND
                    && costs.getFirst().count() == 2 && costs.getLast().item() == Items.LAPIS_LAZULI
                    && costs.getLast().count() == 16, "normal blade II to III");
        return true;
    }

    public static void main(String[] args) {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var paths = weapons();
        int plans = 0, checks = 0, proposals = 0;
        var actions = new HashSet<Integer>();
        for (int value = -1; value <= 4096; value++) {
            var saved = SupplyPlan.unpack(value);
            if (saved == null) continue;
            check(value == saved.value(), "noncanonical choice");
            readLegacy(saved);
            packets(value, actions);
            check(SupplyReview.next(saved, null) == null && !SupplyReview.compare(saved, List.of()).needsReview(),
                    "absent gear");
            plans++;
            for (var item : paths) {
                if (compare(saved, item)) proposals++;
                checks++;
            }
        }
        check(paths.size() == 68 && plans == 280 && actions.size() == 4200, "incomplete matrix");
        System.out.println("SUPPLY_REVIEW_PASS plans=" + plans + " pairs=" + checks
                + " proposals=" + proposals + " packets=" + actions.size());
    }
}
