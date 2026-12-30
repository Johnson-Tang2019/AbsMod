package test.local.absfield;

import static test.local.absfield.OrchardSite.*;

import com.abyssredemption.absmod.block.HangingCherriesBlock;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.EmptyBlockGetter;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Inspect the live baked model on the client without placing artificial marked states in the world. */
final class OrchardModels {
    private static Map<String,Integer> faces(Minecraft mc, BlockState state) {
        var model = mc.getBlockRenderer().getBlockModel(state);
        check(model != mc.getModelManager().getMissingModel(), "Missing model " + state);
        Map<String,Integer> counts = new HashMap<>();
        for (var quad : model.getQuads(state, null, RandomSource.create(408), ModelData.EMPTY, null)) {
            String name = quad.getSprite().contents().name().toString();
            check(!name.contains("missing"), "Missing texture " + name);
            counts.merge(name, 1, Integer::sum);
        }
        return counts;
    }

    static void inspect(Minecraft mc) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("absmod:hanging_cherries"));
        var mark = (BooleanProperty) block.getStateDefinition().getProperty("pollinated");
        check((mark == null) == (MODE == Scenario.LEGACY), "Unexpected client model states");
        for (int i = 0; i < 4; ++i) {
            var state = block.defaultBlockState().setValue(HangingCherriesBlock.AGE, i);
            var plain = faces(mc, state);
            var normalBox = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            check(normalBox.min(Direction.Axis.Y) == 4.0 / 16, "Changed ordinary selection");
            int count = plain.values().stream().mapToInt(Integer::intValue).sum();
            check(count > 0, "Empty cluster");
            int added = 0;
            if (mark != null) {
                check(!state.getValue(mark), "Source defaults to marked");
                var bonus = state.setValue(mark, true);
                var marked = faces(mc, bonus);
                var markedBox = bonus.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                check(markedBox.min(Direction.Axis.Y) == 2.0 / 16, "Missing low fruit selection");
                System.out.println("POLLEN_SHAPE stage=" + i + " ordinary=4 marked=2");
                plain.forEach((name, n) -> check(marked.getOrDefault(name, 0) >= n, "Missing original geometry"));
                added = marked.values().stream().mapToInt(Integer::intValue).sum() - count;
                check(added > 0, "Missing bonus geometry for " + i);
            }
            System.out.println("POLLEN_MODEL stage=" + i + " base=" + count + " added=" + added);
        }
    }
}
