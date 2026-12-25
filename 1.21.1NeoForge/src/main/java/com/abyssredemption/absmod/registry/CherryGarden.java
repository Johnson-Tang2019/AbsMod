package com.abyssredemption.absmod.registry;

import com.abyssredemption.absmod.garden.*;
import com.mojang.serialization.MapCodec;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.loot.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.registries.*;

public final class CherryGarden {
    public static final DeferredBlock<GiantCherrySapling> SAPLING = ModBlocks.BLOCKS.registerBlock("giant_cherry_sapling",
            GiantCherrySapling::new, BlockBehaviour.Properties.of().instabreak().noCollission().sound(SoundType.GRASS)
                    .pushReaction(PushReaction.BLOCK));
    public static final DeferredBlock<DiffuserBlock> DIFFUSER = ModBlocks.BLOCKS.registerBlock("incense_diffuser",
            DiffuserBlock::new, BlockBehaviour.Properties.of().strength(1).noOcclusion().sound(SoundType.CHERRY_WOOD)
                    .lightLevel(state -> state.getValue(BlockStateProperties.LIT) ? 10 : 0).pushReaction(PushReaction.BLOCK));
    private CherryGarden() {}

    public static void register(IEventBus bus) {
        var items = ModItems.ITEMS;
        items.registerSimpleBlockItem(SAPLING);
        items.registerSimpleBlockItem(DIFFUSER);
        items.registerItem("cherry_axe", CherryAxeItem::new);
        items.registerSimpleItem("cherry_crystal");
        items.registerSimpleItem("raw_rose_gold");
        items.registerSimpleItem("incense_base");
        items.registerItem("cherry_incense", p -> new IncenseItem(MobEffects.REGENERATION, p));
        items.registerItem("rose_incense", p -> new IncenseItem(MobEffects.DAMAGE_BOOST, p));
        items.registerItem("sun_incense", p -> new IncenseItem(MobEffects.MOVEMENT_SPEED, p));
        items.registerItem("twilight_incense", p -> new IncenseItem(MobEffects.NIGHT_VISION, p));
        items.registerItem("meadow_incense", p -> new IncenseItem(MobEffects.DIG_SPEED, p));
        items.registerItem("tide_incense", p -> new IncenseItem(MobEffects.WATER_BREATHING, p));
        for (var id : new String[]{"cherry_ore", "rose_gold_ore"}) {
            var ore = ModBlocks.BLOCKS.registerSimpleBlock(id, BlockBehaviour.Properties.ofFullCopy(Blocks.GOLD_ORE));
            items.registerSimpleBlockItem(ore);
        }
        var modifiers = DeferredRegister.create(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, "absmod");
        modifiers.register("giant_seed", () -> GiantSeed.CODEC);
        modifiers.register(bus);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.BreakSpeed event) -> {
            if (event.getEntity().getMainHandItem().getItem() instanceof CherryAxeItem && CherryAxeItem.cherry(event.getState()))
                event.setNewSpeed(Math.max(1000F, event.getNewSpeed()));
        });
    }

    public static final class GiantSeed extends LootModifier {
        private static final MapCodec<GiantSeed> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.mapCodec(
                instance -> codecStart(instance).apply(instance, GiantSeed::new));

        public GiantSeed(LootItemCondition[] conditions) { super(conditions); }
        @Override public MapCodec<GiantSeed> codec() { return CODEC; }

        @Override protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
            int extra = 0;
            for (var stack : loot) {
                if (!stack.is(Items.CHERRY_SAPLING)) continue;
                for (int i = 0; i < stack.getCount(); i++) if (context.getRandom().nextInt(520) == 0) extra++;
            }
            if (extra > 0) loot.add(new ItemStack(SAPLING.get(), extra));
            return loot;
        }
    }
}
