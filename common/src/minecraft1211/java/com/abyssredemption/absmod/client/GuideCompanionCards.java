package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.network.GuideCompanionPayload;
import com.abyssredemption.absmod.network.GuideCompanionPayload.Row;
import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Pure presentation for one ordinary-book session. The owning screen controls the lifetime of the snapshot. */
public final class GuideCompanionCards {
    private GuideCompanionCards() {}

    public record Card(Row row, @Nullable GuideRoutes.Step recipe) {}

    private static Component text(String key, Object... args) {
        return Component.translatable("guide.absmod.companion." + key, args);
    }

    /** Re-evaluate when opening the suggestions, not in the render loop. Recipe details perform their own live checks. */
    public static List<Card> collect(Minecraft mc, @Nullable GuideCompanionPayload payload, int pageCount) {
        var cards = new ArrayList<Card>();
        if (payload != null) {
            for (var row : payload.rows()) {
                if (row.page() <= pageCount && !contains(cards, row.page())) cards.add(new Card(row, null));
            }
        }
        var recipe = recipe(mc, cards, pageCount);
        if (recipe != null) {
            if (cards.size() == GuideCompanionPayload.LIMIT) cards.removeLast();
            cards.add(recipe);
        }
        return List.copyOf(cards);
    }

    private static boolean contains(List<Card> cards, int page) {
        for (var card : cards) if (card.row().page() == page) return true;
        return false;
    }

    /** Prefer a ready workbench pattern, then one uncovered grid slot. Never count equipment or the offhand. */
    @Nullable
    private static Card recipe(Minecraft mc, List<Card> cards, int pageCount) {
        var connection = mc.getConnection();
        if (mc.player == null || mc.level == null || connection == null || !connection.getConnection().isConnected()
                || mc.player.isSpectator()) return null;
        var bag = mc.player.getInventory().items;
        Card partial = null;
        for (var route : GuideRoutes.all()) {
            for (var step : route.steps()) {
                if (step.page() > pageCount || contains(cards, step.page())) continue;
                var ids = GuideRecipeCards.ids(step);
                if (ids.isEmpty()) continue;
                // The existing recipe screen opens at the first pattern, including multi-recipe routes.
                var holder = connection.getRecipeManager().byKey(ids.getFirst()).orElse(null);
                if (holder == null || !mc.player.getRecipeBook().contains(holder)) continue;
                var card = GuideRecipeCards.read(holder, mc.level);
                if (card == null || bag.stream().anyMatch(stack -> stack.is(card.result().getItem()))) continue;
                var supply = GuideRecipeCards.compare(card, mc.level, bag);
                int missing = supply.missing();
                if (missing > 1 || missing == card.cells().size()) continue;
                var row = new Row(ids.getFirst(), step.page(), card.result().getItem().getDescription(),
                        text(missing == 0 ? "recipe.ready" : "recipe.one"));
                if (missing == 0) return new Card(row, step);
                if (partial == null) partial = new Card(row, step);
            }
        }
        return partial;
    }

    private static Row shortcut(String id, String key, int page) {
        return new Row(ResourceLocation.parse(id), page, text("hand." + key), text("use." + key));
    }

    /** Each link reads a guide page. It never invokes the actual offhand action or imitates a right click. */
    public static List<Row> shortcuts(int pageCount) {
        return List.of(
                shortcut("absmod:field_guide", "empty", 1),
                shortcut("minecraft:paper", "paper", 113),
                shortcut("minecraft:amethyst_shard", "amethyst", 159),
                shortcut("minecraft:feather", "feather", 161),
                shortcut("minecraft:compass", "compass", 101),
                shortcut("minecraft:spyglass", "spyglass", 191),
                shortcut("absmod:cherry_crystal", "crystal", 147),
                shortcut("minecraft:map", "map", 104),
                shortcut("minecraft:flint", "flint", 209),
                shortcut("absmod:cherry_blossom_lantern", "lantern", 158),
                shortcut("absmod:vein_lens", "lens", 167),
                shortcut("absmod:ember_honing_file", "file", 173),
                shortcut("absmod:aurora_geode", "geode", 160),
                shortcut("absmod:dawn_opal", "opal", 227),
                shortcut("absmod:dew_cherries", "cherries", 72),
                shortcut("absmod:rose_gold_ingot", "rose_gold", 109),
                shortcut("minecraft:bowl", "bowl", 251)
        ).stream().filter(row -> row.page() <= pageCount).toList();
    }
}
