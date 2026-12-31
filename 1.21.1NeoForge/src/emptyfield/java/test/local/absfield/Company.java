package test.local.absfield;

import static test.local.absfield.Journey.*;
import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.command.SoulCommands;
import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.SpectralBladeItem;
import com.abyssredemption.absmod.spirit.*;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Walk at normal speed and wait for the real daily reset on the first morning. */
final class Company {
    private final Journey j;
    private final ServerPlayer p;
    private static volatile Vec3 center;
    private static volatile Vec3 goal;
    private static boolean moving;
    private Vec3 origin;
    private UUID id;

    Company(Journey journey) {
        j = journey;
        p = journey.p;
    }

    static void control(Minecraft mc) {
        Vec3 target = goal;
        var q = mc.player;
        if (q == null) return;
        if (center != null) {
            var middle = center;
            double theta = Math.atan2(q.getZ() - middle.z, q.getX() - middle.x) + .47;
            target = middle.add(Math.cos(theta) * 3.16, 0, Math.sin(theta) * 3.16);
        }
        if (target != null) {
            q.setYRot((float) Math.toDegrees(Math.atan2(q.getX() - target.x, target.z - q.getZ())));
            q.setXRot(10);
            mc.options.keyUp.setDown(true);
            moving = true;
        } else if (moving) {
            mc.options.keyUp.setDown(false);
            moving = false;
        }
    }

    BlockPos meadow() {
        for (int r : new int[] {5, 4}) {
            for (var c : BlockPos.spiralAround(CAMP, 86, Direction.SOUTH, Direction.WEST)) {
                var feet = j.level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c);
                boolean valid = true;
                for (var test :
                        BlockPos.betweenClosed(feet.offset(-r, 0, -r), feet.offset(r, 0, r))) {
                    if (!SupplySpot.dry(j.level, test)
                            || !j.level.getBlockState(test).getFluidState().isEmpty()
                            || j.level
                                    .getBlockState(test)
                                    .is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)
                            || j.level
                                    .getBlockState(test)
                                    .is(net.minecraft.world.level.block.Blocks.POWDER_SNOW)) {
                        valid = false;
                        break;
                    }
                }
                if (valid) {
                    System.out.println(
                            "PATH_MEADOW center="
                                    + feet.toShortString()
                                    + " radius="
                                    + r
                                    + " tick="
                                    + j.now);
                    return feet.immutable();
                }
            }
        }
        throw new IllegalStateException("No safe flat trail");
    }

    BladeSoulRecord soul() {
        var list = BladeSoulStore.find(p.server).orElseThrow().records();
        check(list.size() == 1, "Unexpected souls " + list);
        var r = list.getFirst();
        if (id == null) id = r.soulId();
        check(
                r.soulId().equals(id) && r.ownerId().orElseThrow().equals(p.getUUID()) && r.valid(),
                "Owner or soul changed " + r);
        return r;
    }

    BladeSpiritEntity spirit() {
        var entity = j.level.getEntity(soul().carrier().orElseThrow().entityId());
        check(
                entity instanceof BladeSpiritEntity a
                        && a.active()
                        && a.isAlive()
                        && a.soulId().equals(id),
                "Not the active original");
        return (BladeSpiritEntity) entity;
    }

    int bond() {
        double b = soul().affection().orElse(0D);
        check(b == (int) b, "Fractional bond " + b);
        return (int) b;
    }

    void identity(boolean active, int level, int expected) {
        var r = soul();
        int blades = 0, links = 0, entities = 0;
        for (var stack : p.getInventory().items) {
            if (stack.getItem() instanceof MeowBladeItem) blades++;
            else if (stack.getItem() instanceof SpectralBladeItem) links++;
            else continue;
            check(
                    stack.getCount() == 1
                            && stack.get(BladeSoulComponents.REFERENCE).soulId().equals(id),
                    "Invalid stack");
        }
        for (var entity : j.level.getAllEntities())
            if (entity instanceof BladeSpiritEntity a
                    && a.active()
                    && a.isAlive()
                    && a.soulId().equals(id)) entities++;
        check(
                blades == (active ? 0 : 1)
                        && SoulCommands.findLoadedCopies(p.server, id).size() == blades
                        && links == entities
                        && links == (active ? 1 : 0)
                        && r.form().equals(active ? "spirit" : "sword")
                        && r.stage() == level
                        && bond() == expected,
                "Unexpected soul " + r + " inventory=" + p.getInventory().items);
        var d = BladeAffection.dailyStatus(p, r).orElseThrow();
        check(d.combat() == 0 && !d.bathed() && d.targets().isEmpty(), "Unexpected daily credits");
        System.out.println(
                "PATH_SOUL soul="
                        + id
                        + " form="
                        + r.form()
                        + " stage="
                        + level
                        + " bond="
                        + expected
                        + " day="
                        + d.day()
                        + " chat="
                        + d.talked()
                        + " gift="
                        + d.gifted()
                        + " walking="
                        + d.walking()
                        + " awards="
                        + d.follow()
                        + " xp="
                        + p.totalExperience
                        + " tick="
                        + j.now
                        + " cod="
                        + j.hands.count(Items.COD)
                        + " revision="
                        + r.revision());
    }

    void target() {
        j.steps.add(
                () -> {
                    var a = spirit();
                    if (p.distanceTo(a) > 2.25) {
                        goal = a.position();
                        return false;
                    }
                    goal = null;
                    j.until = j.now + 9;
                    return true;
                });
        j.action(
                () -> {
                    var a = spirit();
                    p.lookAt(EntityAnchorArgument.Anchor.EYES, a.getBoundingBox().getCenter());
                    check(
                            p.canInteractWithEntity(a, 0d) && p.hasLineOfSight(a),
                            "Cannot reach spirit " + p.distanceTo(a));
                    j.until = j.now + 6;
                });
    }

    void interact(Item hand, boolean sneak, int after, String shot) {
        j.action(() -> j.hands.select(hand));
        target();
        j.action(
                () -> {
                    var a = spirit();
                    check(p.canInteractWithEntity(a, 0d) && p.hasLineOfSight(a), "Out of range");
                    p.setShiftKeyDown(sneak);
                    try {
                        check(
                                p.interactOn(a, InteractionHand.MAIN_HAND).consumesAction(),
                                "Failed spirit interaction");
                    } finally {
                        p.setShiftKeyDown(false);
                    }
                    j.until = j.now + 6;
                });
        j.action(() -> identity(!sneak, 1, after));
        j.photo(shot);
    }

    void walk(int target) {
        j.action(() -> center = origin);
        j.steps.add(
                new java.util.function.BooleanSupplier() {
                    long report, started, sample;
                    Vec3 previous;
                    double length;

                    public boolean getAsBoolean() {
                        if (started == 0) started = j.now;
                        check(j.now - started < 7200, "Movement timed out " + target);
                        if (j.now - sample < 10) return false;
                        var a = spirit();
                        check(
                                p.distanceTo(a) < 16
                                        && Math.abs(p.getY() - origin.y) < .05
                                        && !p.isSprinting()
                                        && p.position().distanceTo(origin) < 4.40,
                                "Lost trail " + p.position() + " spirit=" + a.position());
                        if (previous != null) {
                            double step = previous.distanceTo(p.position());
                            check(
                                    step < (j.now - sample) * .34 + .65,
                                    "Walk skipped " + step + " in " + (j.now - sample));
                            length += step;
                        }
                        previous = p.position();
                        sample = j.now;
                        var d = BladeAffection.dailyStatus(p, soul()).orElseThrow();
                        if (j.now - report >= 600 || bond() >= target) {
                            report = j.now;
                            System.out.println(
                                    "PATH_WALK tick="
                                            + j.now
                                            + " wall="
                                            + System.currentTimeMillis()
                                            + " total="
                                            + length
                                            + " bond="
                                            + bond()
                                            + " day="
                                            + d.day()
                                            + " walking="
                                            + d.walking()
                                            + " credits="
                                            + d.follow()
                                            + " range="
                                            + p.distanceTo(a)
                                            + " pos="
                                            + p.position());
                        }
                        if (bond() < target) return false;
                        center = null;
                        identity(true, 1, target);
                        j.until = j.now + 12;
                        return true;
                    }
                });
        target();
        j.photo("walk-bond-" + target);
    }

    void manifest(int bond) {
        j.action(
                () -> {
                    var m = meadow();
                    origin = Vec3.atBottomCenterOf(m);
                    j.hands.select(BLADE);
                    j.hands.travel(m, origin.add(0, 1, 2));
                    j.until = j.now + 18;
                });
        j.action(
                () -> {
                    p.setShiftKeyDown(true);
                    try {
                        check(
                                p.gameMode
                                        .useItem(
                                                p,
                                                j.level,
                                                p.getMainHandItem(),
                                                InteractionHand.MAIN_HAND)
                                        .consumesAction(),
                                "Summon failed");
                    } finally {
                        p.setShiftKeyDown(false);
                    }
                    j.until = j.now + 15;
                });
        j.action(() -> identity(true, 1, bond));
        target();
        j.photo("manifest-" + bond);
    }

    void schedule(String part) {
        check(
                j.hands.count(SHARD) == 8
                        && j.hands.count(Items.COPPER_INGOT) == 8
                        && j.hands.count(BLADE) == 1,
                "Incorrect blade kit");
        if (part.equals("company")) {
            manifest(0);
            interact(Items.AIR, false, 1, "talk-first");
            interact(Items.COD, false, 3, "gift-first");
            interact(Items.COD, false, 3, "gift-limit");
            j.action(() -> check(j.hands.count(Items.COD) == 1, "Charged twice"));
            walk(4);
            interact(Items.AIR, true, 4, "recall-first");
        } else if (part.equals("dawn")) {
            j.action(() -> identity(false, 1, 4));
            j.steps.add(
                    () -> {
                        if (j.now % 600 == 0) j.mark("waiting-for-dawn");
                        return j.level.getDayTime() >= 24000;
                    });
            manifest(4);
            interact(Items.AIR, false, 5, "talk-second");
            interact(Items.COD, false, 7, "gift-second");
            j.action(() -> check(j.hands.count(Items.COD) == 0, "Unpaid cod"));
            interact(Items.AIR, true, 7, "recall-second");
        } else {
            int from = 7 + Integer.parseInt(part.substring(4)) - 1;
            j.action(() -> identity(false, 1, from));
            manifest(from);
            walk(from + 1);
            interact(Items.AIR, true, from + 1, "recall-" + (from + 1));
        }
    }
}
