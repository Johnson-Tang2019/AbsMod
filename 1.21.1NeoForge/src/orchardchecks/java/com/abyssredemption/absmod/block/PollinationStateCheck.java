package com.abyssredemption.absmod.block;

import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.LoadingModList;

import static com.abyssredemption.absmod.block.HangingCherriesBlock.AGE;
import static com.abyssredemption.absmod.block.HangingCherriesBlock.POLLINATED;

/** Standalone JVM only. Exercise both Minecraft's block state codec and its legacy NBT reader. */
public final class PollinationStateCheck {
    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static void read(CompoundTag saved, BlockState expected) {
        var original = saved.copy();
        var codec = BlockState.CODEC.parse(NbtOps.INSTANCE, saved).getOrThrow();
        var nbt = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), saved);
        require(codec == expected && nbt == expected && original.equals(saved), "wrong state " + saved);
    }

    @SuppressWarnings("deprecation") // Register only inside this throwaway process, never in a running game.
    private static HangingCherriesBlock registerBranch() {
        var blocks = (MappedRegistry<Block>) BuiltInRegistries.BLOCK;
        blocks.unfreeze();
        var branch = Registry.register(blocks, ResourceLocation.fromNamespaceAndPath("absmod", "hanging_cherries"),
                new HangingCherriesBlock(BlockBehaviour.Properties.of().noCollission().instabreak().randomTicks()));
        blocks.freeze();
        return branch;
    }

    public static void main(String[] args) {
        LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var branch = registerBranch();
        var fresh = branch.defaultBlockState();
        require(fresh.getValue(AGE) == 0 && !fresh.getValue(POLLINATED), "new branch has pollen");
        require(branch.getStateDefinition().getPossibleStates().size() == 8, "unexpected extra states");
        for (int age = 0; age <= 3; ++age) {
            var phase = fresh.setValue(AGE, age);
            var legacy = NbtUtils.writeBlockState(phase);
            var properties = legacy.getCompound("Properties");
            properties.remove("pollinated");
            require(properties.size() == 1 && Integer.toString(age).equals(properties.getString("age")),
                    "bad legacy input");
            read(legacy, phase);
            for (boolean marked : new boolean[] {false, true}) {
                var state = phase.setValue(POLLINATED, marked);
                var saved = NbtUtils.writeBlockState(state);
                require(Boolean.toString(marked).equals(saved.getCompound("Properties").getString("pollinated")),
                        "missing persisted marker");
                require(branch.isRandomlyTicking(state) == (age < 3), "incorrect natural growth");
                read(saved, state);
            }
        }
        System.out.println("POLLINATION_STATE_OK legacy=4 states=8 readers=2");
    }
}
