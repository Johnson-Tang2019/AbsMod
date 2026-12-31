package test.local.absfield;

import static test.local.absfield.Journey.POOL;
import static test.local.absfield.Journey.item;
import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.block.BlossomSpringBlock;
import com.abyssredemption.absmod.command.SoulCommands;
import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.SpectralBladeItem;
import com.abyssredemption.absmod.spirit.BladeAffection;
import com.abyssredemption.absmod.spirit.BladeGrowthStore;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** One closed checkpoint for a bath, daily visit or one earned point on the existing trail. */
final class ThirdCompany {
    private static final UUID ORIGINAL = UUID.fromString("5a3d361f-ec26-4c61-bc99-74fe3a622687");
    private static final BlockPos BANK = POOL.south().above();
    private static final BlockPos POST = POOL.east(2);
    private static final int DAY = 24000;
    private static final int POINT = 6000;
    private static volatile Vec3 circle;
    private static boolean walking;

    private final Journey j;
    private final Company companion;
    private final ServerPlayer p;
    private final Item blade = item("meow_blade_stage_2");
    private final ItemStack original;
    private final int initialBond;
    private final int initialFish;
    private final int initialXp;
    private final int initialWood;
    private final long initialRevision;
    private BladeGrowthStore.Day start;
    private int earned, paid, placed;
    private long summoned;
    private Vec3 trail;

    ThirdCompany(Journey journey) {
        j = journey;
        p = j.p;
        companion = new Company(j);
        check(j.level == p.server.overworld() && j.level.getDifficulty() == Difficulty.PEACEFUL
                && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && j.level.getDayTime() == j.now && j.level.getSeed() == 18744L, "Wrong campaign world");
        check(p.containerMenu == p.inventoryMenu && p.getOffhandItem().isEmpty()
                && p.getInventory().getFreeSlot() >= 0, "Leave the off hand and a main slot empty");
        check(j.hands.count(blade) == 1 && p.distanceToSqr(Vec3.atBottomCenterOf(BANK)) < 64,
                "Start near the original spring with the paid stage II blade");
        original = p.getInventory().items.stream().filter(s -> s.is(blade)).findFirst().orElseThrow().copy();
        initialBond = companion.bond();
        initialFish = j.hands.count(Items.COD);
        initialXp = p.totalExperience;
        initialWood = j.hands.count(Items.CHERRY_PLANKS);
        initialRevision = companion.soul().revision();
        check(initialBond >= 10 && initialBond < 25, "Not a stage III bond checkpoint");
        check(p.getInventory().items.stream().filter(s -> s.is(Items.COD))
                .allMatch(s -> s.getComponentsPatch().isEmpty()), "Use plain cod");
        checkpoint("source", false);
    }

    /** Run on the client after Company.control. Leave the approach and all inventory input alone. */
    static void control(Minecraft mc) {
        var center = circle;
        if (center != null) {
            var player = mc.player;
            check(player != null && mc.screen == null, "Lost the walking client");
            double angle = Math.atan2(player.getZ() - center.z, player.getX() - center.x) + .47;
            var point = center.add(3.16 * Math.cos(angle), 0, 3.16 * Math.sin(angle));
            player.setYRot((float) Math.toDegrees(Math.atan2(player.getX() - point.x, point.z - player.getZ())));
            player.setXRot(10);
            mc.options.keyUp.setDown(true);
            walking = true;
        } else if (walking) {
            mc.options.keyUp.setDown(false);
            walking = false;
        }
    }

    private BladeGrowthStore.Day day() {
        var d = BladeAffection.dailyStatus(p, companion.soul()).orElseThrow();
        check(d.day() == j.level.getDayTime() / DAY && j.level.getDayTime() == j.now
                && d.combat() == 0 && d.hits() == 0 && d.targets().isEmpty(), "Unexpected time or combat");
        return d;
    }

    private void checkpoint(String label, boolean active) {
        var record = companion.soul();
        var d = day();
        int real = 0, links = 0, loaded = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            var stack = p.getInventory().getItem(i);
            if (stack.getItem() instanceof MeowBladeItem) {
                check(ItemStack.matches(stack, original), "Original blade changed");
                real++;
            } else if (stack.getItem() instanceof SpectralBladeItem) {
                check(SpectralBladeItem.represents(stack, ORIGINAL) && stack.getCount() == 1, "Wrong spirit link");
                links++;
            }
        }
        for (var entity : j.level.getAllEntities()) {
            if (entity instanceof BladeSpiritEntity s && s.isAlive() && ORIGINAL.equals(s.soulId())) loaded++;
        }
        check(ORIGINAL.equals(record.soulId()) && ORIGINAL.equals(original.get(BladeSoulComponents.REFERENCE).soulId())
                && record.route() == BladeRoute.NORMAL && record.stage() == 2
                && record.form().equals(active ? "spirit" : "sword")
                && real == (active ? 0 : 1) && links == loaded && links == (active ? 1 : 0)
                && SoulCommands.findLoadedCopies(p.server, ORIGINAL).size() == real,
                "Missing or duplicated original " + record);
        if (active) {
            check(ItemStack.matches(record.carrier().orElseThrow().sword(), original)
                    && !companion.spirit().isNoAi(), "Changed retained weapon or inactive companion");
        }
        check(companion.bond() == initialBond + earned && j.hands.count(Items.COD) == initialFish - paid
                && j.hands.count(Items.CHERRY_PLANKS) == initialWood - placed && p.totalExperience == initialXp,
                "Unexpected cost or credit at " + label);
        if (start != null) check(d.day() == start.day(), "Unexpected rollover during " + label);
        System.out.println("THIRD_COMPANY event=" + label + " tick=" + j.now + " day=" + d.day()
                + " soul=" + record.soulId() + " form=" + record.form() + " stage=2 revision=" + record.revision()
                + " bond=" + companion.bond() + " chat=" + d.talked() + " gift=" + d.gifted()
                + " bath=" + d.bathed() + " walking=" + d.walking() + " credits=" + d.follow()
                + " cod=" + j.hands.count(Items.COD) + " wood=" + j.hands.count(Items.CHERRY_PLANKS)
                + " placed=" + placed + " spent=" + paid + " gained=" + earned
                + " real=" + real + " links=" + links + " live=" + loaded + " xp=" + p.totalExperience);
    }

    void schedule(String part) {
        boolean visit = part.equals("bondDay");
        boolean walk = part.equals("bondWalk");
        check(visit || walk || part.equals("bondBath"), "Unknown companionship checkpoint");
        check(!visit || initialFish > 0, "Need one cod per daily visit");
        // Read the live day after loading. Mining and fishing may already have crossed midnight.
        j.steps.add(() -> {
            var today = day();
            boolean used = walk ? today.follow() >= BladeAffection.DAILY_FOLLOW_LIMIT
                    : visit ? today.talked() || today.gifted() : today.bathed();
            long left = DAY - j.now % DAY;
            int reserve = walk ? POINT - today.walking() + 850 : 1050;
            if (used || left < reserve) {
                if (j.now % 600 == 0) j.mark("next-eligible-dawn");
                check(j.now - j.start <= DAY, "No new daily allowance");
                return false;
            }
            start = today;
            int gain = visit ? (today.bathed() ? 3 : 4) : 1;
            check(initialBond + gain <= 25, "Use one-point steps near the threshold");
            checkpoint("ready", false);
            return true;
        });
        if (walk) {
            j.action(() -> {
                var where = companion.meadow();
                trail = Vec3.atBottomCenterOf(where);
                travel(where, trail.add(0, 1, 2));
            });
            manifest();
            walkPoint();
            companion.target();
            j.photo("bond-walk-" + initialBond);
        } else {
            preparePool();
            manifest();
            bathe();
            if (visit) {
                interact(Items.AIR, false, 1, "talk");
                interact(Items.AIR, false, 0, "talk-limit");
                interact(Items.COD, false, 2, "gift");
                if (initialFish > 1) interact(Items.COD, false, 0, "gift-limit");
            }
        }
        interact(Items.AIR, true, 0, "recall");
        j.action(() -> {
            j.hands.select(blade);
            travel(BANK, Vec3.atCenterOf(POOL));
        });
        j.action(() -> {
            var d = day();
            check(p.blockPosition().equals(BANK) && companion.soul().revision() > initialRevision
                    && d.talked() == (visit || start.talked()) && d.gifted() == (visit || start.gifted())
                    && d.bathed() == (!walk || start.bathed()) && d.follow() == start.follow() + (walk ? 1 : 0)
                    && paid == (visit ? 1 : 0) && earned == (visit ? start.bathed() ? 3 : 4 : 1),
                    "Unexpected end of " + part + " " + d);
            checkpoint("bank", false);
        });
        j.photo("bond-bank-" + part + "-" + initialBond);
    }

    private void travel(BlockPos feet, Vec3 focus) {
        check(companion.soul().form().equals("sword") && circle == null, "No travel during companionship");
        j.hands.travel(feet, focus);
        j.until = j.now + 15;
    }

    private void preparePool() {
        j.action(() -> {
            check(POOL.equals(BlossomSpringBlock.springFor(j.level, POOL, POOL.east()))
                    && j.level.getBlockState(POOL.east()).is(Blocks.WATER)
                    && j.level.getFluidState(POOL.east()).isSource()
                    && SupplySpot.dry(j.level, BANK) && j.level.isEmptyBlock(POOL.above())
                    && j.level.isEmptyBlock(POOL.east().above()), "Expected the original two-seat spring");
            travel(BANK, Vec3.atCenterOf(POST));
        });
        // A short east-side awning lets the companion float without leaving the heated block.
        // Build it with the actual carried planks just once, keeping both trays accessible.
        shelter(POST, Direction.UP);
        shelter(POST.above(), Direction.UP);
        shelter(POST.above(2), Direction.WEST);
        j.action(() -> travel(POOL, Vec3.atCenterOf(POOL.east())));
        j.action(() -> check(POOL.equals(BlossomSpringBlock.waterAt(p)), "Missed the center of the spring"));
    }

    private void shelter(BlockPos support, Direction face) {
        j.action(() -> {
            BlockPos site = support.relative(face);
            if (j.level.getBlockState(site).is(Blocks.CHERRY_PLANKS)) return;
            check(j.level.isEmptyBlock(site) && j.level.getBlockState(support).isFaceSturdy(j.level, support, face),
                    "Missing bank or occupied awning site " + site);
            Vec3 point = Vec3.atCenterOf(support).relative(face, .49);
            p.lookAt(EntityAnchorArgument.Anchor.EYES, point);
            var hit = j.level.clip(new ClipContext(p.getEyePosition(), point, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, p));
            check(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(support)
                    && hit.getDirection() == face, "Obstructed awning at " + support + " by " + hit.getBlockPos());
            j.hands.interact(support, Items.CHERRY_PLANKS, face);
            placed++;
            check(j.level.getBlockState(site).is(Blocks.CHERRY_PLANKS)
                    && j.hands.count(Items.CHERRY_PLANKS) == initialWood - placed, "Unpaid awning " + site);
            System.out.println("THIRD_PLANK tick=" + j.now + " x=" + site.getX()
                    + " y=" + site.getY() + " z=" + site.getZ() + " used=" + placed);
            j.until = j.now + 8;
        });
    }

    private void manifest() {
        j.action(() -> {
            j.hands.select(blade);
            p.setShiftKeyDown(true);
            try {
                check(p.gameMode.useItem(p, j.level, p.getMainHandItem(), InteractionHand.MAIN_HAND)
                        .consumesAction(), "Cannot manifest");
            } finally {
                p.setShiftKeyDown(false);
            }
            summoned = j.now;
            j.until = j.now + 12;
        });
        j.action(() -> {
            checkpoint("manifest", true);
            faceSpirit();
        });
    }

    private void faceSpirit() {
        var spirit = companion.spirit();
        check(p.canInteractWithEntity(spirit, 0d) && p.hasLineOfSight(spirit), "Cannot reach companion");
        p.lookAt(EntityAnchorArgument.Anchor.EYES, spirit.getBoundingBox().getCenter());
    }

    private void bathe() {
        j.steps.add(() -> {
            var spirit = companion.spirit();
            check(POOL.equals(BlossomSpringBlock.waterAt(p))
                    && POOL.east().equals(BlossomSpringBlock.waterAt(spirit)),
                    "Left the two heated seats " + p.position() + " / " + spirit.position());
            long elapsed = j.now - summoned;
            check(elapsed <= 320, "No bath record after " + elapsed + " ticks");
            if (elapsed < 100) {
                check(start.bathed() == day().bathed() && companion.bond() == initialBond, "Early bath award");
                return false;
            }
            if (!day().bathed()) return false;
            if (!start.bathed()) earned++;
            checkpoint(start.bathed() ? "bath-limit" : "bath", true);
            return true;
        });
        j.photo("bond-bath-" + initialBond);
        j.action(() -> j.until = j.now + 105);
        j.action(() -> {
            check(day().bathed() && POOL.equals(BlossomSpringBlock.waterAt(p))
                    && POOL.east().equals(BlossomSpringBlock.waterAt(companion.spirit())), "Interrupted second soak");
            checkpoint("soak-limit", true);
        });
    }

    private void interact(Item hand, boolean recall, int gain, String label) {
        j.action(() -> {
            j.hands.select(hand);
            faceSpirit();
            j.until = j.now + 6;
        });
        j.action(() -> {
            faceSpirit();
            p.setShiftKeyDown(recall);
            try {
                check(p.interactOn(companion.spirit(), InteractionHand.MAIN_HAND).consumesAction(),
                        "Interaction rejected " + label);
            } finally {
                p.setShiftKeyDown(false);
            }
            earned += gain;
            if (gain == 2) paid++;
            j.until = j.now + 6;
        });
        j.action(() -> {
            checkpoint(label, !recall);
            if (!recall) check(day().talked() && day().gifted() == (hand == Items.COD), "Daily ledger " + label);
        });
        if (gain > 0) j.photo("bond-" + label + "-" + initialBond);
    }

    private int centimeters() {
        return p.getStats().getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM));
    }

    private void walkPoint() {
        j.steps.add(new java.util.function.BooleanSupplier() {
            long began, wall, sample, report;
            int distanceBefore;
            Vec3 last;
            double length;

            @Override public boolean getAsBoolean() {
                if (last == null) {
                    checkpoint("walk-start", true);
                    began = report = sample = j.now;
                    wall = System.currentTimeMillis();
                    distanceBefore = centimeters();
                    last = p.position();
                    circle = trail;
                    return false;
                }
                check(j.now - began < POINT + 700, "Walking timeout");
                if (j.now - sample < 10) return false;
                var d = day();
                var spirit = companion.spirit();
                double step = last.distanceTo(p.position());
                check(step <= (j.now - sample) * .34 + .65 && Math.abs(p.getY() - trail.y) < .05
                        && !p.isSprinting() && p.position().distanceTo(trail) < 4.40 && p.distanceTo(spirit) < 16
                        && d.day() == start.day(), "Left the walking circuit " + p.position() + " / " + spirit.position());
                length += step;
                last = p.position();
                sample = j.now;
                int gained = d.follow() - start.follow();
                int credited = gained * POINT + d.walking() - start.walking();
                long elapsed = j.now - began;
                long millis = System.currentTimeMillis() - wall;
                int walked = centimeters() - distanceBefore;
                check((gained == 0 || gained == 1) && companion.bond() == initialBond + gained
                        && credited >= 0 && credited <= elapsed + 20, "Unexpected movement award");
                if (j.now - report >= 600 || gained == 1) {
                    report = j.now;
                    System.out.println("THIRD_WALK tick=" + j.now + " day=" + d.day() + " elapsed=" + elapsed
                            + " millis=" + millis + " blocks=" + length + " cm=" + walked
                            + " credited=" + credited + " walking=" + d.walking() + " credits=" + d.follow()
                            + " bond=" + companion.bond() + " range=" + p.distanceTo(spirit));
                }
                if (gained == 0) return false;
                circle = null;
                int required = POINT - start.walking();
                check(credited >= required && millis >= required * 44L
                        && length + 5 >= required * .14 && walked + 500 >= required * 14, "Movement evidence too short");
                earned++;
                checkpoint("walk-done", true);
                j.until = j.now + 12;
                return true;
            }
        });
    }
}
