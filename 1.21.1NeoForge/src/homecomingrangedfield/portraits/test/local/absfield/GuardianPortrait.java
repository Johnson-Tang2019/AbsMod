package test.local.absfield;

import static test.local.absfield.PicnicField.check;
import static test.local.absfield.PicnicField.server;
import static test.local.absfield.PortraitCourt.ALTAR;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import java.util.List;
import java.util.Set;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Present a real guardian in its opening idle pose, then leave the encounter without attacking. */
final class GuardianPortrait {
    private static final Vec3 CENTER = Vec3.atBottomCenterOf(ALTAR.above());
    private static final Vec3 CAST = CENTER.add(Vec3.directionFromRotation(0, 100).scale(2.9));
    private static final Vec3 VIEW = Vec3.directionFromRotation(0, 76);
    private static final AABB AREA = new AABB(ALTAR).inflate(8);
    private static final List<Lens> SHOTS = List.of(
            new Lens(GuardianKind.BELL_HARE, 3.50, .79),
            new Lens(GuardianKind.DEW_CRANE, 5.85, 1.30),
            new Lens(GuardianKind.SPRING_FOX, 5.05, 1.08),
            new Lens(GuardianKind.MOONVEIL_HART, 8.35, 1.78));
    private record Lens(GuardianKind kind, double distance, double height) {
        Vec3 eyeBase() { return CENTER.add(VIEW.scale(distance)); }
        Vec3 target() { return CENTER.add(0, height, 0); }
    }

    private final PicnicField run;
    private int subject;

    GuardianPortrait(PicnicField run) { this.run = run; }

    void schedule() {
        run.act("prepare lens", 4, mc -> {
            mc.options.fov().set(36);
            mc.options.particles().set(ParticleStatus.MINIMAL);
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.gamma().set(1.0);
            mc.options.hideGui = true;
        });
        run.step("build photo set", 44, p -> {
            check(p.level() == p.server.overworld() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                    "Expected a fresh survival world");
            new PortraitCourt(p.serverLevel()).build();
            move(p, CAST);
        });
        for (var shot : SHOTS) portrait(shot);
        run.step("no combat rewards", 10, p -> {
            for (var shot : SHOTS)
                check(GuardianReviews.snapshot(p, shot.kind()).wins() == 0, "Unexpected victory");
        });
    }

    private static void move(ServerPlayer player, Vec3 feet) {
        player.teleportTo(player.serverLevel(), feet.x, feet.y, feet.z, Set.of(), -104, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    private static void gaze(Minecraft mc, Vec3 target) {
        var d = target.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    private void portrait(Lens shot) {
        var kind = shot.kind();
        String key = "guardian-" + kind.id().replace('_', '-');
        run.step("altar " + kind.id(), 42, p -> {
            var level = p.serverLevel();
            check(level.getEntitiesOfClass(GuardianEncounter.class, AREA).isEmpty(), "Occupied altar");
            level.setDayTime(kind.isHart() ? 13400 : 5700);
            level.setBlockAndUpdate(ALTAR, kind.altar().defaultBlockState());
            move(p, CAST);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM.getOptional(
                    ResourceLocation.fromNamespaceAndPath("absmod", "cherry_crystal")).orElseThrow()));
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(kind.offering()));
            p.inventoryMenu.broadcastFullState();
        });
        run.act("sneak at altar", 7, mc -> mc.options.keyShift.setDown(true));
        run.act("look down", 4, mc -> gaze(mc, CENTER.add(0, -.01, 0)));
        run.until("ritual target", mc -> mc.player.isShiftKeyDown() && mc.player.onGround()
                && mc.hitResult instanceof BlockHitResult hit && hit.getDirection() == Direction.UP
                && hit.getBlockPos().equals(ALTAR));
        run.act("offer", 0, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.act("release", 0, PicnicField::release);
        run.until("summon " + kind.id(), mc -> server(mc, p -> {
            var list = p.serverLevel().getEntitiesOfClass(GuardianEncounter.class, AREA);
            if (list.isEmpty()) return false;
            var entity = list.getFirst();
            check(list.size() == 1 && entity.kind() == kind && entity.getHealth() == kind.health()
                    && !entity.isNoAi() && !entity.awakened() && p.getMainHandItem().isEmpty()
                    && p.getOffhandItem().isEmpty(), "Wrong ritual result");
            subject = entity.getId();
            System.out.println("PORTRAIT_CAST " + kind.id() + " id=" + entity.getUUID() + " hp=" + entity.getHealth()
                    + " time=" + p.serverLevel().getDayTime() + " radius=" + shot.distance() + " height=" + shot.height());
            move(p, shot.eyeBase());
            return true;
        }));
        run.until("compose", mc -> {
            if (mc.player.position().distanceToSqr(shot.eyeBase()) > .01 || !mc.player.onGround()) return false;
            gaze(mc, shot.target());
            if (!(mc.level.getEntity(subject) instanceof GuardianEncounter actor)) return false;
            check(mc.options.hideGui && actor.kind() == kind && actor.stance() == Stance.IDLE
                    && actor.warnings().isEmpty(), "Missed opening pose " + kind);
            return actor.tickCount >= 10;
        });
        run.photo(key);
        run.step("leave without attacking", 5, p -> {
            var actor = p.serverLevel().getEntity(subject);
            check(actor instanceof GuardianEncounter boss && boss.isAlive() && !boss.isNoAi()
                    && boss.getHealth() == kind.health() && !boss.awakened(), "Unexpected attack");
            move(p, Vec3.atBottomCenterOf(PortraitCourt.EXIT.above()));
        });
        run.until("arena empty", mc -> server(mc, p -> p.serverLevel().getEntity(subject) == null));
    }
}
