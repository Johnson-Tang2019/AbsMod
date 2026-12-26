package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.spirit.ResonanceMenu;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.SmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;

/** Cross-check every vanilla workshop preview against the loaded recipes, without optional mods. */
final class TemperingPathsTest {
    private TemperingPathsTest() {}

    private static void check(boolean valid, Object description) {
        if (!valid) throw new IllegalStateException("Tempering preview " + description);
    }

    static void run(MinecraftServer server) {
        check(WeaponPaths.identify(new ItemStack(Items.DIAMOND_SWORD)) == null, "vanilla weapon");
        int weapons = 0, smithing = 0, resonance = 0, finalForms = 0;
        for (var item : BuiltInRegistries.ITEM) {
            var stack = new ItemStack(item);
            var path = WeaponPaths.identify(stack);
            if (path == null) continue;
            ++weapons;
            check(!stack.has(WeaponMastery.COMPONENT), item);
            check(!WeaponMastery.imprint(stack, 1, 0) && !WeaponMastery.imprint(stack, 0, 1)
                    && !stack.has(WeaponMastery.COMPONENT), "invalid art");
            check(WeaponMastery.imprint(stack, 1, 2), item);
            check(path.canConvert() == (path.role() != Role.BLADE
                    && path.route() == BladeRoute.NORMAL && path.stage() == 1), path);
            check(path.needsMirror() == (path.role() == Role.BLADE
                    && path.route() == BladeRoute.NORMAL && path.stage() == 8), path);
            if (path.terminal()) {
                check(path.next(false).isEmpty() && path.next(true).isEmpty() && path.requiredBond() == 0, path);
                ++finalForms;
            } else if (path.role() == Role.BLADE) {
                check(path.next(true).isEmpty() && !path.next(false).isEmpty()
                        && path.next(false).equals(ResonanceMenu.costs(path.route(), path.stage() + 1))
                        && path.requiredBond() == ResonanceMenu.affection(path.route(), path.stage() + 1), path);
                ++resonance;
            } else {
                for (boolean convert : new boolean[]{false, true}) {
                    var costs = path.next(convert);
                    if (convert && !path.canConvert()) {
                        check(costs.isEmpty(), path);
                        continue;
                    }
                    check(costs.size() == 2 && costs.stream().allMatch(c -> c.count() == 1), path);
                    var input = new SmithingRecipeInput(new ItemStack(costs.getFirst().item()), stack,
                            new ItemStack(costs.getLast().item()));
                    var next = convert ? new WeaponPaths.Path(path.role(), BladeRoute.DARK, 1)
                            : new WeaponPaths.Path(path.role(), path.route(), path.stage() + 1);
                    String name = (next.route() == BladeRoute.DARK ? "dark_" : "") + "blossom_"
                            + (next.role() == Role.BOW ? "bow" : "staff")
                            + (next.stage() > 1 ? "_stage_" + next.stage() : "");
                    var key = ResourceLocation.fromNamespaceAndPath("absmod", name);
                    var recipe = (SmithingRecipe) server.getRecipeManager().byKey(key).orElseThrow().value();
                    check(recipe.matches(input, server.overworld()), key);
                    var upgraded = recipe.assemble(input, server.registryAccess());
                    check(next.equals(WeaponPaths.identify(upgraded))
                            && stack.get(WeaponMastery.COMPONENT).equals(upgraded.get(WeaponMastery.COMPONENT)), key);
                    ++smithing;
                }
            }
        }
        check(weapons == 51 && resonance == 15 && smithing == 32 && finalForms == 6, "route totals");
        System.out.println("TEMPERING_STANDALONE_PASS 51 weapons, 15 blade steps, 32 recipes, 6 final forms");
    }
}
