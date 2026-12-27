package test.local.absfield;

import com.abyssredemption.absmod.growth.ReserveArts;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.BlossomWeaponStage;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeComponentTransfer;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;

/** Controlled copies only. No items enter the world, no ingredients are taken and no advancements are issued. */
final class ReserveTransferProbe {
    private ReserveTransferProbe() {}

    private static void require(boolean ok, String problem) {
        if (!ok) throw new AssertionError("Reserve transfer " + problem);
    }

    private static ItemStack item(String key) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(key)).orElseThrow().getDefaultInstance();
    }

    private static ItemStack sample(String key, ItemStack fitted) {
        var stack = item(key);
        var data = fitted.get(DataComponents.CUSTOM_DATA).copyTag();
        data.putString("probe:extra", "stay");
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        stack.set(WeaponMastery.COMPONENT, fitted.get(WeaponMastery.COMPONENT));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Reserve probe"));
        return stack;
    }

    private static ItemStack verify(ServerPlayer player, ItemStack source, ItemStack result, String expected) {
        require(result.is(item(expected).getItem()) && result.getCount() == 1, expected);
        require(ReserveArts.read(source).equals(ReserveArts.read(result)), "charge " + expected);
        require(source.get(WeaponMastery.COMPONENT).equals(result.get(WeaponMastery.COMPONENT)), "identity " + expected);
        require(source.get(DataComponents.CUSTOM_DATA).equals(result.get(DataComponents.CUSTOM_DATA)), "other NBT " + expected);
        require(source.getHoverName().equals(result.getHoverName()), "name " + expected);
        var saved = ItemStack.parse(player.registryAccess(), result.save(player.registryAccess())).orElseThrow();
        require(ItemStack.matches(result, saved), "round trip " + expected);
        return saved;
    }

    static void check(ServerPlayer player, ItemStack fitted) {
        var untouched = fitted.copy();
        require(ReserveArts.read(fitted).present(), "missing fitted reserve");
        int ranged = 0, blades = 0;
        var level = player.serverLevel();
        for (var route : BladeRoute.values()) {
            var blade = sample(BladeStage.of(route, 1).itemId(), fitted);
            for (int stage = 2; route.accepts(stage); stage++) {
                String expected = BladeStage.of(route, stage).itemId();
                var output = BladeComponentTransfer.transfer(blade, item(expected).getItem());
                blade = verify(player, blade, output, expected);
                blades++;
            }
            for (String family : List.of("bow", "staff")) {
                var piece = sample("blossom_" + family, fitted);
                for (int stage = route == BladeRoute.NORMAL ? 2 : 1; route.accepts(stage); stage++) {
                    String expected = new BlossomWeaponStage(route, stage).itemId(family);
                    var path = WeaponPaths.identify(piece);
                    var cost = path.next(stage == 1);
                    var input = new SmithingRecipeInput(cost.get(0).item().getDefaultInstance(), piece,
                            cost.get(1).item().getDefaultInstance());
                    var output = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, input, level)
                            .orElseThrow().value().assemble(input, player.registryAccess());
                    piece = verify(player, piece, output, expected);
                    ranged++;
                }
            }
        }
        require(ItemStack.matches(untouched, fitted), "real weapon modified");
        require(ranged == 32 && blades == 15, "route counts");
        System.out.println("RESERVE_TRANSFER ranged=32 blade=15");
    }
}
