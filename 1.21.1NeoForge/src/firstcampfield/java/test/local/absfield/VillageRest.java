package test.local.absfield;

import static test.local.absfield.SupplyGather.check;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.HitResult;

/** Use an actual generated bed to pass the night. No clock, mob, time-rate or spawn-rule changes. */
final class VillageRest implements BooleanSupplier {
    private final ServerPlayer player;
    private final ServerLevel level;
    private final SupplyGather hands;
    private final BlockPos camp;
    private final Queue<BlockPos> beds = new ArrayDeque<>();
    private SupplySpot spot;
    private long next, since;
    private int attempts;
    private boolean entered;

    VillageRest(ServerPlayer player, SupplyGather hands, BlockPos camp) {
        this.player = player;
        this.level = player.serverLevel();
        this.hands = hands;
        this.camp = camp;
    }

    @Override
    public boolean getAsBoolean() {
        long tick = level.getGameTime();
        if (tick < next) return false;
        if (since > 0) {
            check(tick - since <= 180, "Sleep timed out");
            if (player.isSleeping()) return false;
            check(level.isDay() && tick - since >= 99, "Sleep interrupted");
            System.out.println("CAMP_WAKE tick=" + tick + " time=" + level.getDayTime()
                    + " duration=" + (tick - since) + " hp=" + player.getHealth());
            return true;
        }
        if (!entered) {
            check(level.isNight(), "Expected the same night as the hunt");
            var village = level.findNearestMapStructure(StructureTags.VILLAGE, camp, 96, false);
            check(village != null, "No nearby village");
            // The POI index can lag chunk creation. Check the generated head blocks themselves.
            for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
                var chunk = level.getChunkAt(village.offset(x * 16, 0, z * 16));
                for (var pos : chunk.getBlockEntitiesPos()) {
                    var state = chunk.getBlockState(pos);
                    if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD)
                        beds.add(pos.immutable());
                }
            }
            System.out.println("CAMP_VILLAGE center=" + village + " beds=" + beds.size() + " day=" + level.getDayTime());
            entered = true;
            hands.select(Items.AIR);
        }
        if (spot == null) {
            while (spot == null && !beds.isEmpty()) {
                var goal = beds.remove();
                var block = level.getBlockState(goal).getBlock();
                if (block instanceof BedBlock) spot = SupplySpot.choose(player, block, List.of(goal), false);
            }
            check(spot != null, "No reachable village bed");
            hands.travel(spot.feet(), spot.hit().getLocation());
            next = tick + 6;
            attempts = 0;
            return false;
        }
        var hit = level.clip(new ClipContext(player.getEyePosition(), SupplySpot.focus(spot.goal(),
                level.getBlockState(spot.goal()).getBlock()), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(spot.goal())
                || !player.canInteractWithBlock(spot.goal(), 0) || ++attempts > 2) {
            spot = null;
            return false;
        }
        check(player.getMainHandItem().isEmpty(), "Need empty hand");
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        if (player.isSleeping()) {
            since = tick;
            System.out.println("CAMP_SLEEP tick=" + tick + " time=" + level.getDayTime() + " bed=" + spot.goal()
                    + " hp=" + player.getHealth());
        }
        next = tick + 6;
        return false;
    }
}
