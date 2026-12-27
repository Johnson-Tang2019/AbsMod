package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.network.BladeOrigin;
import com.abyssredemption.absmod.network.PracticeSessionPayload;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Per-player drills. Only the normal server cadence can submit a cut. No target entity is created. */
public final class BladePractice {
    private static final Map<ServerPlayer, BladePractice> ACTIVE = new WeakHashMap<>();
    private static final DustParticleOptions PINK = new DustParticleOptions(new Vector3f(1, .67F, .83F), .70F);
    private static final DustParticleOptions MINT = new DustParticleOptions(new Vector3f(.45F, 1, .83F), 1.1F);
    private final UUID session = UUID.randomUUID();
    private final BlockPos anchor;
    private final ItemStack sword;
    private final BladeOrigin origin;
    private final Vec3 target;
    private final Vec3 approach;
    private final Vec3 right;
    private final PracticeCourse course;
    private long nextHint;

    /** Server-thread snapshot for a personal view, without exposing a mutable stack or session key. */
    public record Snapshot(String lesson, int cuts, boolean settling, BlockPos anchor) {}

    public static Snapshot snapshot(ServerPlayer player) {
        var drill = current(player);
        return drill == null ? null : new Snapshot(drill.course.lesson(), drill.course.cuts(),
                drill.course.settling(), drill.anchor);
    }

    static BladePractice current(ServerPlayer player) { return ACTIVE.get(player); }
    static void forget(ServerPlayer player) { ACTIVE.remove(player); }
    static void clear() { ACTIVE.clear(); }

    public static boolean normalSword(ItemStack stack) {
        return stack.getCount() == 1 && stack.getItem() instanceof MeowBladeItem blade
                && blade.stage().route() == BladeRoute.NORMAL;
    }

    public static boolean station(Level level, BlockPos pos) {
        return level.dimension() == Level.OVERWORLD
                && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null
                && level.getBlockState(pos).is(Blocks.TARGET)
                && level.getBlockState(pos.below()).is(Blocks.CHERRY_PLANKS);
    }

    private static boolean participant(ServerPlayer player) {
        return Expedition.eligible(player) && player.server.getPlayerList().getPlayer(player.getUUID()) == player
                && !player.isChangingDimension() && !player.isSleeping() && !player.isPassenger()
                && !player.isSwimming() && !player.isFallFlying() && !player.isUsingItem()
                && player.containerMenu == player.inventoryMenu;
    }

    private static boolean owned(ServerPlayer player, ItemStack sword) {
        if (!sword.has(BladeSoulComponents.REFERENCE)) return true;
        try {
            var store = BladeSoulStore.find(player.server);
            return store.isPresent() && BladeSoulService.requireRecord(store.get(), sword)
                    .ownerId().filter(player.getUUID()::equals).isPresent();
        } catch (IllegalStateException invalidSoul) {
            return false;
        }
    }

    private static boolean clear(ServerPlayer player, BlockPos pos) {
        var level = player.serverLevel();
        return station(level, pos) && level.getWorldBorder().isWithinBounds(pos)
                && level.mayInteract(player, pos) && level.isEmptyBlock(pos.above());
    }

    static BladePractice begin(ServerPlayer player, BlockPos pos, long tick) {
        var sword = player.getMainHandItem();
        if (!participant(player) || !normalSword(sword) || player.isShiftKeyDown()
                || !player.canInteractWithBlock(pos, 0) || !owned(player, sword)) {
            message(player, "sword");
            return null;
        }
        if (!clear(player, pos)) {
            message(player, "space");
            return null;
        }
        var click = player.level().clip(new ClipContext(player.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (click.getType() != HitResult.Type.BLOCK || !click.getBlockPos().equals(pos)) {
            message(player, "blocked");
            return null;
        }
        var offset = player.position().subtract(Vec3.atBottomCenterOf(pos)).multiply(1, 0, 1);
        if (offset.lengthSqr() < 1) {
            message(player, "distance");
            return null;
        }
        var drill = new BladePractice(player, pos, offset.normalize(), tick);
        ACTIVE.put(player, drill);
        drill.hint(player, tick);
        return drill;
    }

    private BladePractice(ServerPlayer player, BlockPos pos, Vec3 approach, long tick) {
        anchor = pos.immutable();
        target = Vec3.atBottomCenterOf(pos).add(0, 1.60, 0);
        this.approach = approach;
        right = new Vec3(approach.z, 0, -approach.x);
        sword = player.getMainHandItem();
        origin = BladeOrigin.capture(player);
        course = new PracticeCourse(tick, lesson -> {
            var mark = player.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(
                    "absmod", "progression/practice/" + lesson));
            return mark != null && player.getAdvancements().getOrStartProgress(mark).isDone();
        });
    }

    PracticeSessionPayload mode(boolean open) {
        return new PracticeSessionPayload(session, anchor, origin.slot(), open);
    }

    boolean matches(UUID token) { return session.equals(token); }

    boolean press(long tick) { return course.press(tick); }
    boolean wantsCut() { return course.wantsCut(); }

    void release(ServerPlayer player, long tick, boolean interrupted) {
        feedback(player, tick, course.release(tick, interrupted));
    }

    private void feedback(ServerPlayer player, long tick, PracticeCourse.Change change) {
        if (change == PracticeCourse.Change.PROMPT) hint(player, tick);
        if (change == PracticeCourse.Change.RETRY) explain(player, tick, "retry");
    }

    /** A failure consumes this press. The next attempt needs a new input epoch. */
    private void retry(ServerPlayer player, long tick, String reason) {
        course.retry(tick);
        explain(player, tick, reason);
    }

    private void explain(ServerPlayer player, long tick, String reason) {
        message(player, reason);
        nextHint = tick + 30;
    }

    private String stanceError(ServerPlayer player) {
        Vec3 offset = player.position().subtract(Vec3.atBottomCenterOf(anchor));
        double along = offset.dot(approach);
        // A stationary player can reconnect on a solid floor before the first grounded movement packet.
        boolean grounded = player.onGround() || Math.abs(player.getDeltaMovement().y) < .001
                && player.level().getBlockCollisions(player, player.getBoundingBox().move(0, -.01, 0)).iterator().hasNext();
        return course.stanceError(grounded, offset.y, along, offset.dot(right), offset.horizontalDistanceSqr());
    }

    /** Called before granting an action. A person or a block on the aim ray must never become a victim. */
    boolean aimed(ServerPlayer player, HitResult hit, long tick) {
        if (hit.getType() != HitResult.Type.MISS) {
            retry(player, tick, "blocked");
            return false;
        }
        String error = stanceError(player);
        if (error != null) {
            retry(player, tick, error);
            return false;
        }
        Vec3 delta = target.subtract(player.getEyePosition());
        double forward = delta.dot(player.getViewVector(1));
        if (!PracticeCourse.inSight(delta.lengthSqr(), forward, player.entityInteractionRange())) {
            retry(player, tick, "aim");
            return false;
        }
        return true;
    }

    void cut(ServerPlayer player, long tick) {
        course.cut(tick);
        hint(player, tick);
    }

    /** Returns a close reason. All timing uses server ticks, including recovery. */
    String update(ServerPlayer player, long tick, boolean active) {
        if (!participant(player) || sword != player.getMainHandItem() || !origin.matches(player, true)
                || !owned(player, sword) || !clear(player, anchor) || player.distanceToSqr(target) > 36)
            return "leave";
        var change = course.advance(tick, active, lesson -> BladeAdvancements.award(player, "practice/" + lesson));
        if (change == PracticeCourse.Change.COMPLETE) return "complete";
        if (change == PracticeCourse.Change.TIMEOUT) return "timeout";
        feedback(player, tick, change);
        if (tick >= nextHint) hint(player, tick);
        if (tick % 5 == 0) {
            var level = player.serverLevel();
            // Leave the crosshair and the slash path clear. A pair of opposing lights frames the aim point.
            double phase = tick % 80 * Math.PI / 40;
            Vec3 rim = right.scale(.27 * Math.cos(phase)).add(0, .23 * Math.sin(phase), 0);
            Vec3 first = target.add(rim);
            Vec3 second = target.subtract(rim);
            level.sendParticles(player, PINK, false, first.x, first.y, first.z, 1, .008, .008, .008, 0);
            level.sendParticles(player, PINK, false, second.x, second.y, second.z, 1, .008, .008, .008, 0);
            if (tick % 20 == 0) {
                level.sendParticles(player, ParticleTypes.END_ROD, false, first.x, first.y, first.z, 1, 0, 0, 0, 0);
            }
            Vec3 foot = Vec3.atBottomCenterOf(anchor).add(approach.scale(2)).add(right.scale(course.side()));
            level.sendParticles(player, MINT, false, foot.x, foot.y + .10, foot.z, 4, .19, .03, .19, 0);
        }
        return null;
    }

    private void hint(ServerPlayer player, long tick) {
        nextHint = tick + 35;
        String prompt = course.prompt();
        if ("chain".equals(prompt)) message(player, prompt, course.cuts());
        else message(player, prompt);
    }

    static void message(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("practice.absmod." + key, args), true);
    }
}
