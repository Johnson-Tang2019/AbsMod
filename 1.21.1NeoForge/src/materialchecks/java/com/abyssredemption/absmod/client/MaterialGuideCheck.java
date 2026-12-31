package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.SupplyPlan.Line;
import com.abyssredemption.absmod.growth.UpgradePlan;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;

/** Exercise the compiled client navigation model without opening a game or constructing a player. */
public final class MaterialGuideCheck {
    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    private static int plans() {
        int plans = 0, costs = 0;
        var ids = new HashSet<String>();
        for (var role : Role.values()) {
            for (var route : BladeRoute.values()) {
                for (int stage = 1; route.accepts(stage); stage++) {
                    var source = new WeaponPaths.Path(role, route, stage);
                    for (boolean turn : List.of(false, true)) {
                        for (int end = 1; end <= 9; ++end) {
                            if (!source.reaches(turn, end)) continue;
                            var plan = new UpgradePlan(source, turn, end);
                            ++plans;
                            for (boolean cumulative : List.of(false, true)) {
                                var origin = !cumulative && plan.steps() > 1
                                        ? new WeaponPaths.Path(role, plan.route(), end - 1) : source;
                                for (var cost : plan.costs(cumulative)) {
                                    var pages = MaterialPages.forItem(cost.item(), origin, turn, end);
                                    check(!pages.isEmpty() && pages.size() <= 4
                                            && pages.stream().distinct().count() == pages.size(), "links");
                                    var id = BuiltInRegistries.ITEM.getKey(cost.item()).getPath();
                                    if (cost.item() == Items.ECHO_SHARD)
                                        check(pages.equals(List.of(151, 119, 120, 109)), "echo sources");
                                    if (cost.item() == Items.AMETHYST_SHARD || cost.item() == Items.AMETHYST_BLOCK)
                                        check(pages.equals(List.of(233, 235, 236, 238)), "crystal route");
                                    if (ids.add(id)) System.out.println("MATERIAL_SOURCE " + id);
                                    costs++;
                                }
                            }
                        }
                    }
                }
            }
        }
        check(plans == 280 && ids.size() == 24, "plans " + plans + ", materials " + ids);
        System.out.println("MATERIAL_BILLS plans=" + plans + " costs=" + costs + " items=" + ids.size());
        return plans;
    }

    private static int skipReady() {
        int checks = 0;
        for (int size = 1; size <= 13; size++) {
            for (int mask = 0; mask < (1 << size); mask++) {
                var bill = new ArrayList<Line>();
                var missing = new ArrayList<Integer>();
                for (int i = 0; i < size; i++) {
                    boolean shortfall = (mask & 1 << i) != 0;
                    bill.add(new Line(Items.STONE, 4, shortfall ? 3 : 4));
                    if (shortfall) missing.add(i);
                }
                for (int i = 0; i < size; i++) {
                    int next = -1, previous = -1;
                    for (int j : missing) {
                        if (j == i) continue;
                        if (next < 0 || (next < i && j > i)) next = j;
                        if (previous < 0 || j < i || previous > i) previous = j;
                    }
                    check(MaterialGuideScreen.neighbor(bill, i, 1) == next, "next missing");
                    check(MaterialGuideScreen.neighbor(bill, i, -1) == previous, "previous missing");
                    checks += 2;
                }
            }
        }
        check(MaterialGuideScreen.neighbor(List.of(), 0, 1) == -1, "empty bill");
        return checks + 1;
    }

    private static final int HANDBOOK_PAGES = 256;

    private static void handbooks() {
        var expected = List.of(1, 113, 159, 161, 101, 191, 147, 104, 209, 158, 167, 173, 160, 227, 72, 109, 251);
        for (int pages = 0; pages <= HANDBOOK_PAGES; ++pages) {
            int last = pages;
            var actual = GuideCompanionCards.shortcuts(pages);
            check(actual.stream().map(row -> row.page()).toList().equals(
                    expected.stream().filter(id -> id <= last).toList()), "short book " + pages);
        }
        var rows = GuideCompanionCards.shortcuts(HANDBOOK_PAGES);
        check(rows.get(14).icon().toString().equals("absmod:dew_cherries")
                && rows.get(15).icon().toString().equals("absmod:rose_gold_ingot")
                && rows.get(16).icon().toString().equals("minecraft:bowl"), "offhand icons");
    }

    public static void main(String[] args) {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        com.abyssredemption.absmod.garden.SpringCreelCheck.run();
        com.abyssredemption.absmod.garden.SupperOrderCheck.run();
        com.abyssredemption.absmod.spirit.BondAdviceCheck.run();
        com.abyssredemption.absmod.spirit.LedgerCheck.run();
        int bills = plans(), skipped = skipReady();
        handbooks();
        System.out.println("MATERIAL_GUIDE_PASS plans=" + bills + " navigation=" + skipped + " books=" + (HANDBOOK_PAGES + 1) + " shortcuts=17");
    }
}
