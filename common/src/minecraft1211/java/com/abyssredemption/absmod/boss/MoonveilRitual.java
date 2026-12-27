package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Summoning and distribution are shared by all nine guardians, outside the melee court. */
public final class MoonveilRitual {
    private static final ResourceLocation CRYSTAL = ResourceLocation.parse("absmod:cherry_crystal");

    private MoonveilRitual() {}

    public static boolean isCrystal(ItemStack stack) {
        return !stack.isEmpty() && CRYSTAL.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    static boolean survival(ServerPlayer player) {
        return player.isAlive() && !player.isRemoved() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.connection != null && player.connection.isAcceptingMessages();
    }

    static boolean hartNight(long dayTime) {
        long time = Math.floorMod(dayTime, 24000L);
        return time >= 13000 && time < 23000;
    }

    public static boolean isOffering(ItemStack stack) {
        for (var kind : GuardianKind.values()) if (stack.is(kind.offering())) return true;
        return false;
    }

    public static GuardianKind altar(BlockState block) {
        for (var kind : GuardianKind.values()) if (block.is(kind.altar())) return kind;
        return null;
    }

    static void tell(ServerPlayer player, GuardianKind kind, String key, Object... arguments) {
        if (player.connection == null) return;
        String prefix = kind.isHart() ? "moonveil.absmod." : "guardian.absmod.";
        player.displayClientMessage(Component.translatable(prefix + key, arguments), true);
    }

    public static void invoke(ServerPlayer player, BlockPos altar) {
        var level = player.serverLevel();
        var main = player.getMainHandItem();
        var off = player.getOffhandItem();
        if (!isCrystal(main) || !player.isShiftKeyDown() || !player.canInteractWithBlock(altar, 0)
                || !player.mayInteract(level, altar)) return;
        var kind = altar(level.getBlockState(altar));
        if (kind == null) return;
        var name = Component.translatable("entity.absmod." + kind.id());
        if (level.dimension() != kind.dimension() || !survival(player)) {
            tell(player, kind, "world", name);
            return;
        }
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            tell(player, kind, "difficulty");
            return;
        }
        if (kind.isHart() && !hartNight(level.getDayTime())) {
            tell(player, kind, "night");
            return;
        }
        if (!off.is(kind.offering())) {
            tell(player, kind, kind.isHart() ? "blossom" : "offering", kind.offering().getDescription());
            return;
        }
        var origin = Vec3.atBottomCenterOf(altar.above());
        // Search includes the full distance a previous guardian can travel from a nearby altar.
        if (!level.getEntitiesOfClass(GuardianEncounter.class, new AABB(altar).inflate(82),
                guardian -> guardian.conflicts(origin, player)).isEmpty()) {
            tell(player, kind, "busy");
            return;
        }
        if (!clear(level, altar)) {
            tell(player, kind, ritualSpace(altar).intersects(player.getBoundingBox()) ? "stand_outside" : "space");
            return;
        }
        GuardianEncounter guardian = kind.isHart() ? MoonveilHart.type().create(level)
                : BlossomGuardian.type(kind).create(level);
        if (guardian == null) return;
        guardian.prepare(origin, player);
        if (!level.noCollision(guardian) || !level.addFreshEntity(guardian) || guardian.isRemoved()) {
            tell(player, kind, "space");
            return;
        }
        boolean bottle = off.is(Items.DRAGON_BREATH);
        main.shrink(1);
        off.shrink(1);
        if (bottle) {
            var empty = new ItemStack(Items.GLASS_BOTTLE);
            if (off.isEmpty()) player.setItemInHand(InteractionHand.OFF_HAND, empty);
            else player.getInventory().placeItemBackInInventory(empty);
        }
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        guardian.start(player);
        if (kind.isHart()) BladeAdvancements.award(player, "moonveil_call");
        tell(player, kind, "summon", name);
    }

    private static AABB ritualSpace(BlockPos altar) {
        return AABB.encapsulatingFullBlocks(altar.offset(-1, 1, -1), altar.offset(1, 4, 1));
    }

    private static boolean clear(ServerLevel level, BlockPos altar) {
        var space = ritualSpace(altar);
        if (!level.isInWorldBounds(altar.above(4)) || !level.getWorldBorder().isWithinBounds(space)
                || !level.isPositionEntityTicking(altar)) return false;
        for (var floor : BlockPos.betweenClosed(altar.offset(-1, 0, -1), altar.offset(1, 0, 1))) {
            if (!level.isLoaded(floor) || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) return false;
            for (int i = 1; i <= 4; ++i) {
                var block = floor.above(i);
                if (!level.getFluidState(block).isEmpty() || !level.getBlockState(block).getCollisionShape(level, block).isEmpty())
                    return false;
            }
        }
        return level.getEntitiesOfClass(LivingEntity.class, space, e -> e.isAlive() && !e.isSpectator()).isEmpty();
    }

    static void reward(ServerPlayer player, GuardianKind kind) {
        GuardianRewards.award(player, kind);
    }
}
