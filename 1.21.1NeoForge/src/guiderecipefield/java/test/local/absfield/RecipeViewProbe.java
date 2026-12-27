package test.local.absfield;

import com.abyssredemption.absmod.client.GuideRecipeScreen;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapedRecipe;
import static test.local.absfield.RouteProbe.check;

/** Inspect only the active screen's already rendered state. Never call its refresh, compare or read methods. */
record RecipeViewProbe(String name, String path, int page, boolean learned, int gap) {
    private static Object member(Object object, String key) throws ReflectiveOperationException {
        var field = object.getClass().getDeclaredField(key);
        field.setAccessible(true);
        return field.get(object);
    }

    private static String expectedSlots(String path) {
        return switch (path) {
            case "field_guide" -> "01";
            case "cherry_crystal", "blossom_bow", "blossom_staff", "vein_lens",
                    "dew_cherry_cordial", "blossom_dumplings" -> "0123";
            case "resonance_heart", "aurora_geode", "cherry_tea_table" -> "012345";
            case "cherry_blossom_lantern", "heart_mirror", "blossom_spring_stone" -> "13457";
            case "rose_wayfinder" -> "012";
            case "bond_bell" -> "0123457";
            case "cat_nest", "milkshake_tray" -> "02345678";
            case "gentle_brush" -> "0147";
            case "cherry_tart" -> "01234";
            default -> throw new AssertionError("Not on a supported route " + path);
        };
    }

    void inspect(Minecraft mc) throws ReflectiveOperationException {
        check(mc.screen instanceof GuideRecipeScreen, "No recipe screen for " + path);
        var screen = mc.screen;
        var id = RecipeDiscovery.id(path);
        var synced = mc.getConnection().getRecipeManager().byKey(id).orElseThrow();
        var ids = (List<?>) member(screen, "ids");
        check((int) member(screen, "index") == page && ids.get(page).equals(id)
                && ids.size() == (path.equals("blossom_dumplings") || path.equals("cherry_tart") ? 2 : 1)
                && mc.player.getRecipeBook().contains(synced) == learned, "Wrong card, ID or state " + name);
        var card = member(screen, "card");
        var supply = member(screen, "supply");
        if (!learned) {
            check(card == null && supply == null && member(screen, "holder") == null && (int) member(screen, "hover") < 0,
                    "Locked card kept ingredients, stock or hover " + path);
            System.out.println("READ_CARD " + name + " " + path + " locked");
            return;
        }

        check(card != null && supply != null && member(screen, "holder") == synced,
                "Not the current server-supplied recipe " + path);
        var cells = (List<?>) member(card, "cells");
        var output = (ItemStack) member(card, "result");
        boolean shaped = (boolean) member(card, "shaped");
        boolean bow = (boolean) member(card, "transfersBow");
        check(shaped == (synced.value() instanceof ShapedRecipe) && bow == path.equals("blossom_bow")
                && ItemStack.matches(output, synced.value().getResultItem(mc.level.registryAccess()))
                && output.getCount() == 1 && output.is(RouteProbe.item(path).getItem()), "Wrong result " + path);
        boolean[] covered = (boolean[]) member(supply, "covered");
        int missing = (int) member(supply, "missing");
        StringBuilder slots = new StringBuilder();
        int matches = 0, alternatives = 0;
        for (var cell : cells) {
            int slot = (int) member(cell, "slot");
            slots.append(slot);
            int width = synced.value() instanceof ShapedRecipe recipe ? recipe.getWidth() : 3;
            Ingredient required = synced.value().getIngredients().get((slot / 3) * width + slot % 3);
            var options = (List<?>) member(cell, "options");
            check(!options.isEmpty() && options.stream().allMatch(option -> required.test((ItemStack) option)),
                    "Invalid material at " + path + " slot " + slot);
            if (options.size() > 1) ++alternatives;
            if (covered[slot]) ++matches;
        }
        check(expectedSlots(path).contentEquals(slots) && (gap < 0 ? cells.size() : gap) == missing
                && covered.length == 9 && matches + missing == cells.size(), "Layout or count " + path + " " + slots
                + " owned=" + matches + " gap=" + missing);
        if (path.equals("cat_nest")) check(alternatives == 3, "Missing wood tag alternatives");
        System.out.println("READ_CARD " + name + " " + path + " slots=" + slots + " gap=" + missing
                + " shape=" + shaped + " bow=" + bow);
    }
}
