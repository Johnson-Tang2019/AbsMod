package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.growth.BlossomBowRecipe;
import com.abyssredemption.absmod.item.BlossomBowItem;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/** Only associates reading steps with recipe IDs. The server supplies the actual patterns and outputs. */
final class GuideRecipeCards {
    private GuideRecipeCards() {}

    static List<ResourceLocation> ids(GuideRoutes.Step step) {
        if (!step.iconId().getNamespace().equals("absmod")) return List.of();
        return switch (step.key()) {
            case "guide", "crystal", "estimate", "resonance", "mirror", "palette", "bow", "staff",
                    "temper", "lens", "camp", "patrol", "collection", "bell", "nest", "outing",
                    "cordial", "table", "tea", "spring" -> List.of(step.iconId());
            case "sweets" -> List.of(step.iconId(), ResourceLocation.fromNamespaceAndPath("absmod", "blossom_dumplings"));
            default -> List.of();
        };
    }

    record Cell(int slot, Ingredient ingredient, List<ItemStack> options) {}
    record Card(boolean shaped, boolean transfersBow, List<Cell> cells, ItemStack result) {}
    record Supply(boolean[] covered, int missing) {}

    /** Called only after the local player's recipe book confirms this holder. Never assemble a result. */
    static Card read(RecipeHolder<?> holder, ClientLevel level) {
        if (!holder.id().getNamespace().equals("absmod")) return null;
        var recipe = holder.value();
        boolean shaped = recipe.getClass() == ShapedRecipe.class;
        boolean transfersBow = recipe instanceof BlossomBowRecipe;
        if (!shaped && recipe.getClass() != ShapelessRecipe.class && !transfersBow) return null;
        if (recipe.isSpecial() || !recipe.canCraftInDimensions(3, 3)) return null;
        var ingredients = recipe.getIngredients();
        if (ingredients.isEmpty() || ingredients.size() > 9) return null;
        int width = 3;
        if (recipe instanceof ShapedRecipe pattern) {
            width = pattern.getWidth();
            int height = pattern.getHeight();
            if (width < 1 || width > 3 || height < 1 || height > 3 || ingredients.size() != width * height)
                return null;
        }
        var result = recipe.getResultItem(level.registryAccess());
        if (result.isEmpty() || !result.isItemEnabled(level.enabledFeatures())
                || !holder.id().equals(BuiltInRegistries.ITEM.getKey(result.getItem()))) return null;
        var cells = new ArrayList<Cell>();
        for (int i = 0; i < ingredients.size(); i++) {
            var ingredient = ingredients.get(i);
            if (ingredient.isCustom()) return null;
            if (shaped && ingredient.isEmpty()) continue;
            if (ingredient.isEmpty() || ingredient.hasNoItems()) return null;
            var options = new ArrayList<ItemStack>();
            for (var item : ingredient.getItems()) {
                if (!item.isEmpty() && item.isItemEnabled(level.enabledFeatures()))
                    options.add(item.copyWithCount(1));
            }
            if (options.isEmpty()) return null;
            cells.add(new Cell(i / width * 3 + i % width, ingredient, List.copyOf(options)));
        }
        // The carrier recipe cannot assemble without a real bow, even if a replacement
        // data pack lists another ingredient. Never promise that an alternative will work.
        if (transfersBow && (!(result.getItem() instanceof BlossomBowItem bow) || bow.stage().dark()
                || bow.stage().number() != 1 || result.getCount() != 1
                || cells.stream().noneMatch(cell -> cell.options().stream().allMatch(option -> option.is(Items.BOW)))))
            return null;
        return cells.isEmpty() ? null : new Card(shaped, transfersBow, List.copyOf(cells), result.copy());
    }

    /** At most nine units of a stack can matter. Matching uses stack references without splitting or moving them. */
    static Supply compare(Card card, ClientLevel level, List<ItemStack> inventory) {
        var cells = card.cells();
        var units = new ArrayList<ItemStack>();
        for (var stack : inventory) {
            if (stack.isEmpty() || !stack.isItemEnabled(level.enabledFeatures())) continue;
            for (int i = 0; i < Math.min(stack.getCount(), cells.size()); i++) units.add(stack);
        }
        int[] owners = new int[units.size()];
        Arrays.fill(owners, -1);
        var covered = new boolean[9];
        int missing = 0;
        for (int i = 0; i < cells.size(); i++) {
            if (reserve(i, cells, units, owners, new boolean[units.size()])) covered[cells.get(i).slot()] = true;
            else missing++;
        }
        return new Supply(covered, missing);
    }

    // A specific plank and a generic plank may compete for the same stack. Relocate a prior match if possible.
    private static boolean reserve(int cell, List<Cell> cells, List<ItemStack> units, int[] owners, boolean[] visited) {
        var ingredient = cells.get(cell).ingredient();
        for (int i = 0; i < units.size(); ++i) {
            if (visited[i] || !ingredient.test(units.get(i))) continue;
            visited[i] = true;
            if (owners[i] < 0 || reserve(owners[i], cells, units, owners, visited)) {
                owners[i] = cell;
                return true;
            }
        }
        return false;
    }
}
