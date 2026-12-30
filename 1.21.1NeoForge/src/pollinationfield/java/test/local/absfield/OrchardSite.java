package test.local.absfield;

import com.abyssredemption.absmod.block.HangingCherriesBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The same block positions and physical planting surface are used on both sides of the upgrade. */
final class OrchardSite {
    enum Scenario {
        LEGACY, UPGRADE, REOPEN, FRESH, CONTROLS;
        boolean copy() { return this == UPGRADE || this == REOPEN; }
    }

    static final Vec3 HOME = new Vec3(8.5, 100, 10.5);
    static final BlockPos[] FRUIT = {new BlockPos(6, 101, 8), new BlockPos(7, 101, 8),
            new BlockPos(9, 101, 8), new BlockPos(10, 101, 8)};
    static final String[] TASKS = {"gather", "pair", "pick"};
    static final Scenario MODE = Scenario.valueOf(System.getProperty("absmod.pollenMode", "").toUpperCase(java.util.Locale.ROOT));
    static final int EMPTY = 8, FLOWER = 1, BRUSH = 2, MEAL = 3, SPARE = 4, STICK = 5;

    private OrchardSite() {}

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static Item item(String key) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", key)).orElseThrow();
    }

    static int age(BlockState state) {
        return state.getBlock() instanceof HangingCherriesBlock ? state.getValue(HangingCherriesBlock.AGE) : -1;
    }

    static boolean marked(BlockState state) {
        if (age(state) < 0) return false;
        // Resolve the new property by its saved name so the fixture can also run on an unchanged old JAR.
        var flag = state.getBlock().getStateDefinition().getProperty("pollinated");
        check((flag == null) == (MODE == Scenario.LEGACY), "Unexpected property schema " + state);
        return flag != null && Boolean.TRUE.equals(state.getValue(flag));
    }
}
