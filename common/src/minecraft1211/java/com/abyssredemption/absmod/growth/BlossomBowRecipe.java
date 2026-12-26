package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.spirit.BladeComponentTransfer;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/** Keep the original shapeless ingredients and book entry, but upgrade the player's actual bow. */
public final class BlossomBowRecipe extends ShapelessRecipe {
    public static final RecipeSerializer<BlossomBowRecipe> SERIALIZER = new RecipeSerializer<>() {
        @Override
        public MapCodec<BlossomBowRecipe> codec() {
            return SHAPELESS_RECIPE.codec().xmap(BlossomBowRecipe::new, recipe -> recipe);
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, BlossomBowRecipe> streamCodec() {
            return SHAPELESS_RECIPE.streamCodec().map(BlossomBowRecipe::new, recipe -> recipe);
        }
    };

    private BlossomBowRecipe(ShapelessRecipe recipe) {
        super(recipe.getGroup(), recipe.category(), recipe.getResultItem(RegistryAccess.EMPTY), recipe.getIngredients());
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER;
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        if (!matches(input, null)) return ItemStack.EMPTY;
        var output = getResultItem(registries);
        if (!(output.getItem() instanceof BlossomBowItem bow) || bow.stage().dark()
                || bow.stage().number() != 1 || output.getCount() != 1) return ItemStack.EMPTY;
        for (var source : input.items()) {
            if (!source.is(Items.BOW) || source.getCount() != 1) continue;
            var upgraded = BladeComponentTransfer.transfer(source, bow);
            upgraded.applyComponents(output.getComponentsPatch());
            return upgraded;
        }
        return ItemStack.EMPTY;
    }
}
