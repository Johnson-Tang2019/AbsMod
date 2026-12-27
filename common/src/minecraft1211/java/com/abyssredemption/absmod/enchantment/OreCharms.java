package com.abyssredemption.absmod.enchantment;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.survey.Geology;
import com.abyssredemption.absmod.survey.GeologyNotes.Family;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Read only the mineral entities produced by one synchronous, successful natural harvest. */
public final class OreCharms {
    public static final ResourceKey<Enchantment> VEIN_ECHO = key("vein_echo");
    public static final ResourceKey<Enchantment> GLIMMER_GATHERING = key("glimmer_gathering");
    private static final TagKey<Item> ROSE = TagKey.create(Registries.ITEM, Petalweaver.id("rose_patterned_gear"));
    private static final ThreadLocal<Harvest> CURRENT = new ThreadLocal<>();

    private OreCharms() {}

    private static ResourceKey<Enchantment> key(String name) {
        return ResourceKey.create(Registries.ENCHANTMENT, Petalweaver.id(name));
    }

    private static boolean eligible(ServerPlayer p) {
        return Expedition.eligible(p) && p.server.isSameThread() && !p.isRemoved() && !p.isChangingDimension()
                && p.connection.isAcceptingMessages() && p.server.getPlayerList().getPlayer(p.getUUID()) == p;
    }

    private static int level(ServerPlayer p, ItemStack stack, EquipmentSlot slot, ResourceKey<Enchantment> key) {
        if (stack.isEmpty()) return 0;
        return p.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolder(key)
                .filter(h -> h.value().matchingSlot(slot) && stack.supportsEnchantment(h))
                .map(h -> Math.clamp(stack.getEnchantmentLevel(h), 0, 2)).orElse(0);
    }

    public static int traceLevel(ServerPlayer p, ItemStack pick) {
        return pick.is(ItemTags.PICKAXES) ? level(p, pick, EquipmentSlot.MAINHAND, VEIN_ECHO) : 0;
    }

    public static int gatherLevel(ServerPlayer p) {
        return level(p, p.getItemBySlot(EquipmentSlot.CHEST), EquipmentSlot.CHEST, GLIMMER_GATHERING);
    }

    public static boolean patterned(ItemStack stack) {
        return stack.is(ROSE);
    }

    static int radius(int effective) {
        return effective > 1 ? 6 : effective == 1 ? 4 : 0;
    }

    static boolean within(double squared, int radius) {
        return radius > 0 && squared >= 0 && squared <= radius * radius;
    }

    @Nullable
    static Family family(BlockState state) {
        if (!(state.getBlock() instanceof VeinOreBlock) || !state.getValue(VeinOreBlock.NATURAL)) return null;
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!key.getNamespace().equals("absmod")) return null;
        return switch (key.getPath()) {
            case "dawn_opal_ore", "deepslate_dawn_opal_ore" -> Family.OPAL;
            case "ember_silver_ore" -> Family.SILVER;
            case "star_tide_ore" -> Family.TIDE;
            default -> null;
        };
    }

    private static void award(ServerPlayer player, String id) {
        BladeAdvancements.award(player, "ore_charms/" + id);
    }

    /** A real result-slot take. Grant neither a preview nor a book received from another player. */
    public static void crafted(ServerPlayer player, ItemStack output, CraftingContainer grid) {
        if (!output.is(Items.ENCHANTED_BOOK) || !eligible(player)) return;
        var stored = output.get(DataComponents.STORED_ENCHANTMENTS);
        if (stored == null || stored.size() != 1) return;
        for (var enchantment : List.of(VEIN_ECHO, GLIMMER_GATHERING)) {
            if (!stored.keySet().iterator().next().is(enchantment)) continue;
            var id = Petalweaver.id("ore_charms/" + enchantment.location().getPath());
            var holder = player.server.getRecipeManager().byKey(id).orElse(null);
            if (holder != null && holder.value() instanceof CraftingRecipe pattern
                    && pattern.matches(grid.asCraftInput(), player.level())
                    && ItemStack.isSameItemSameComponents(output, pattern.getResultItem(player.registryAccess()))) {
                award(player, "bind");
                return;
            }
        }
    }

    /** Run vanilla exactly once. Restore an enclosing harvest even if another mod breaks a second ore inline. */
    public static void harvest(Level level, Player player, BlockPos pos, BlockState state, ItemStack tool, Runnable vanilla) {
        if (!(level instanceof ServerLevel world) || !(player instanceof ServerPlayer owner)
                || !world.getServer().isSameThread() || !state.getValue(VeinOreBlock.NATURAL)) {
            vanilla.run();
            return;
        }
        var outer = CURRENT.get();
        var harvest = new Harvest(world, owner, pos.immutable(), state, tool);
        CURRENT.set(harvest);
        try {
            vanilla.run();
        } finally {
            if (outer == null) CURRENT.remove();
            else CURRENT.set(outer);
        }
        harvest.finish();
    }

    /** The platform sends the original event references before any spawn. Do not edit pending or canceled drops. */
    public static void capture(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state,
                               ItemStack tool, List<ItemEntity> drops, BooleanSupplier canceled) {
        var h = CURRENT.get();
        if (h == null || h.level != level || h.player != player || !h.pos.equals(pos)
                || h.state != state || h.tool != tool) return;
        if (h.canceled != null) {
            h.ambiguous = true;
            return;
        }
        h.canceled = canceled;
        h.drops = drops;
        for (var entity : drops) {
            if (entity == null || entity.getClass() != ItemEntity.class || entity.level() != level
                    || entity.isAddedToLevel() || !entity.blockPosition().equals(pos)
                    || entity.isRemoved() || entity.getAge() != 0 || entity.getTarget() != null
                    || entity.getOwner() != null || entity.getItem().isEmpty()) continue;
            h.minerals.add(new Mineral(entity, entity.getItem(), entity.getItem().getCount(), entity.position()));
        }
    }

    private record Mineral(ItemEntity entity, ItemStack stack, int count, Vec3 pos) {
        /** Never chase a replaced, moved, customized, claimed or unspawned drop. */
        boolean unchanged(Harvest h, Item expected) {
            return entity.isAddedToLevel() && entity.isAlive() && entity.level() == h.level
                    && h.level.getEntity(entity.getId()) == entity && h.drops.stream().anyMatch(e -> e == entity)
                    && entity.getAge() == 0 && entity.getTarget() == null && entity.getOwner() == null
                    && !entity.isPassenger() && entity.position().equals(pos)
                    && entity.getItem() == stack && stack.getCount() == count && stack.is(expected)
                    && stack.getComponentsPatch().isEmpty();
        }
    }

    private static final class Harvest {
        private final ServerLevel level;
        private final ServerPlayer player;
        private final BlockPos pos;
        private final BlockState state;
        private final ItemStack tool;
        private final List<Mineral> minerals = new ArrayList<>();
        private BooleanSupplier canceled;
        private List<ItemEntity> drops;
        private boolean ambiguous;

        Harvest(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state, ItemStack tool) {
            this.level = level;
            this.player = player;
            this.pos = pos;
            this.state = state;
            this.tool = tool;
        }

        void finish() {
            if (ambiguous || canceled == null || canceled.getAsBoolean() || minerals.isEmpty()
                    || player.serverLevel() != level || !eligible(player) || !tool.is(ItemTags.PICKAXES)
                    || !tool.isCorrectToolForDrops(state)) return;
            var kind = family(state);
            if (kind == null || kind != Geology.family(level)) return;
            var chest = player.getItemBySlot(EquipmentSlot.CHEST);
            int trace = traceLevel(player, tool), gather = gatherLevel(player);
            if (trace + gather == 0) return;
            var silk = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                    .getHolder(Enchantments.SILK_TOUCH).orElse(null);
            if (silk == null) return;
            boolean intact = tool.getEnchantmentLevel(silk) > 0;
            var expected = intact ? state.getBlock().asItem() : BuiltInRegistries.ITEM.get(Petalweaver.id(switch (kind) {
                case OPAL -> "dawn_opal";
                case SILVER -> "raw_ember_silver";
                case TIDE -> "star_tide_crystal";
            }));
            if (expected == Items.AIR) return;

            var eyes = player.getEyePosition();
            var center = Vec3.atCenterOf(pos);
            boolean canGather = within(eyes.distanceToSqr(center), radius(gather)) && safeFeet();
            boolean eligibleLoot = false, moved = false;
            for (var mineral : minerals) {
                if (!mineral.unchanged(this, expected)) continue;
                eligibleLoot = true;
                if (!canGather) continue;
                var entity = mineral.entity();
                entity.setPos(player.getX(), player.getY() + .08, player.getZ());
                entity.setDeltaMovement(Vec3.ZERO);
                entity.hasImpulse = true;
                moved = true;
            }
            if (!eligibleLoot) return;
            // Cap the entire line of sight for nonstandard mining reach as well as the scan around the ore.
            boolean found = trace > 0 && within(eyes.distanceToSqr(center), 7)
                    && OreEcho.reveal(player, pos, kind, radius(trace));
            if (found) award(player, "trace");
            if (moved) award(player, "gather");
            if (moved && intact) award(player, "silk");
            if (moved && found) award(player, "duet");
            if (found && trace == 2 && patterned(tool) || moved && gather == 2 && patterned(chest))
                award(player, "bloom");
        }

        private boolean safeFeet() {
            if (!player.onGround() || player.isPassenger() || player.isInWater() || player.isInLava()
                    || player.getAbilities().flying) return false;
            var here = player.blockPosition();
            var feet = OreEcho.loaded(level, here);
            var floor = OreEcho.loaded(level, here.below());
            return feet != null && feet.isAir() && floor != null && floor.getFluidState().isEmpty()
                    && !floor.is(BlockTags.FIRE) && !floor.is(Blocks.POWDER_SNOW)
                    && floor.isFaceSturdy(EmptyBlockGetter.INSTANCE, here.below(), Direction.UP)
                    && !floor.is(Blocks.CACTUS) && !floor.is(Blocks.MAGMA_BLOCK)
                    && !floor.is(Blocks.CAMPFIRE) && !floor.is(Blocks.SOUL_CAMPFIRE);
        }
    }
}
