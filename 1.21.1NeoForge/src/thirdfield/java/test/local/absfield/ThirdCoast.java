package test.local.absfield;

import static test.local.absfield.Journey.CAMP;
import static test.local.absfield.Journey.PICK;
import static test.local.absfield.Journey.item;
import static test.local.absfield.SupplyGather.check;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cod;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/** Follow the original coast. Only naturally swimming cod in the preceding save are eligible. */
final class ThirdCoast {
    private static final BlockPos SEA = new BlockPos(-396, 62, 1463);
    private final Journey j;
    private final ServerPlayer p;
    private final Company owner;
    private final int desired = Integer.getInteger("absmod.thirdCod", 4);
    private final Set<UUID> school =
            Arrays.stream(System.getProperty("absmod.thirdSchool", "").split(","))
                    .map(UUID::fromString)
                    .collect(Collectors.toUnmodifiableSet());
    private final Set<UUID> taken = new HashSet<>();
    private int originalWear;
    private final int lapis;
    private final int initialXp;

    ThirdCoast(Journey journey) {
        j = journey;
        p = j.p;
        owner = new Company(j);
        lapis = count(Items.LAPIS_LAZULI);
        initialXp = p.totalExperience;
    }

    private int count(Item item) {
        return j.hands.count(item);
    }

    private int free() {
        return (int) p.getInventory().items.stream().filter(s -> s.isEmpty()).count();
    }

    private int wear() {
        var pick = p.getMainHandItem();
        check(
                pick.is(PICK) && !pick.isEnchanted() && pick.getMaxDamage() == 250,
                "Use the original iron pickaxe");
        return pick.getDamageValue();
    }

    private void stock(String event) {
        int n = taken.size();
        owner.identity(false, 2, 10);
        check(
                owner.soul().revision() == 399
                        && p.blockPosition().equals(CAMP)
                        && j.level.getDifficulty() == Difficulty.PEACEFUL
                        && count(Items.COD) == n
                        && count(Items.COOKED_COD) == 0
                        && count(Items.BUCKET) == 1
                        && count(Items.WATER_BUCKET) == 0
                        && count(Items.DIAMOND) == 2
                        && count(Items.LAPIS_LAZULI) == lapis
                        && count(PICK) == 1
                        && wear() == originalWear + 2 * n
                        && count(Items.BONE_MEAL) <= n
                        && p.getFoodData().getFoodLevel() >= 18
                        && free() >= 4
                        && p.getHealth() > 0
                        && p.totalExperience >= initialXp
                        && p.totalExperience <= initialXp + 3 * n,
                "Missing food capacity, tools, bucket or cave materials");
        System.out.println(
                "COAST_STOCK event="
                        + event
                        + " tick="
                        + j.now
                        + " food="
                        + p.getFoodData().getFoodLevel()
                        + " free="
                        + free()
                        + " cod="
                        + count(Items.COD)
                        + " meal="
                        + count(Items.BONE_MEAL)
                        + " goal="
                        + desired
                        + " school="
                        + school.size()
                        + " wear="
                        + wear()
                        + " xp="
                        + p.totalExperience
                        + " diamonds="
                        + count(Items.DIAMOND)
                        + " lapis="
                        + lapis);
    }

    void schedule() {
        check(
                desired >= 3
                        && desired <= 5
                        && school.size() >= desired
                        && school.size() <= 200
                        && lapis >= 16
                        && lapis <= 24
                        && free() >= 6,
                "Use the original school and allow room for a food reserve");
        j.action(
                () -> {
                    j.hands.select(PICK);
                    originalWear = wear();
                    check(originalWear >= 28 && originalWear <= 30, "Complete the cave first");
                    stock("before");
                });
        var client = new JourneyWorkshop(j, "coast");
        client.send(mc -> mc.options.gamma().set(1.0));
        for (int i = 1; i <= desired; i++) j.steps.add(new Pursuit(i));
        j.visit(j.table);
        j.action(
                () -> {
                    check(taken.size() == desired, "Insufficient fish");
                    stock("after");
                    j.hands.select(item("meow_blade_stage_2"));
                    j.mark("coast-ready");
                });
        client.send(mc -> KeyMapping.click(mc.options.keyInventory.getKey()));
        client.send(mc -> check(mc.screen instanceof InventoryScreen, "Missing stock screen"));
        j.photo("coast-bag");
        client.send(mc -> mc.screen.onClose());
    }

    private boolean eligible(Cod fish) {
        return school.contains(fish.getUUID())
                && !taken.contains(fish.getUUID())
                && fish.isAlive()
                && fish.isInWater()
                && !fish.isOnFire()
                && !fish.isNoAi()
                && !fish.fromBucket()
                && fish.getSpawnType() == MobSpawnType.NATURAL
                && fish.getHealth() == 3
                && fish.getMaxHealth() == 3;
    }

    private void surface() {
        check(
                j.level.getBlockState(SEA).is(Blocks.WATER)
                        && j.level.getFluidState(SEA).isSource()
                        && j.level.getBlockState(SEA.below(4)).is(Blocks.WATER)
                        && j.level.isEmptyBlock(SEA.above()),
                "Original shore changed");
        j.hands.travel(SEA, Vec3.atCenterOf(SEA.north(4)));
        j.until = j.now + 15;
    }

    private boolean approach(Vec3 target) {
        var cell = BlockPos.containing(target);
        for (var feet : BlockPos.betweenClosed(cell.offset(-1, -1, -1), cell.offset(1, 0, 1))) {
            if (!j.level.getBlockState(feet).is(Blocks.WATER)
                    || !j.level.getBlockState(feet.above()).is(Blocks.WATER)) continue;
            j.hands.travel(feet.immutable(), target);
            j.until = j.now + 6;
            return true;
        }
        return false;
    }

    private final class Pursuit implements BooleanSupplier {
        private final int number;
        private long entered, tracked, struck;
        private Vec3 start, site;
        private Cod fish;
        private boolean assisted;

        Pursuit(int number) {
            this.number = number;
        }

        @Override
        public boolean getAsBoolean() {
            if (entered == 0) {
                check(
                        count(Items.COD) == number - 1
                                && p.getFoodData().getFoodLevel() >= 18
                                && free() >= 4,
                        "Insufficient space or food");
                entered = j.now;
                surface();
                return false;
            }
            if (struck != 0) return collect();
            check(j.now - entered < 1600, "No remaining eligible saved fish");
            if (p.getAirSupply() < 120) {
                fish = null;
                surface();
                return false;
            }
            if (fish == null || !eligible(fish) || j.now - tracked > 100) {
                fish =
                        j
                                .level
                                .getEntitiesOfClass(
                                        Cod.class,
                                        new AABB(SEA).inflate(74),
                                        ThirdCoast.this::eligible)
                                .stream()
                                .min(Comparator.comparingDouble(p::distanceToSqr))
                                .orElse(null);
                if (fish == null) {
                    surface();
                    return false;
                }
                tracked = j.now;
                start = fish.position();
                if (!approach(start)) fish = null;
                return false;
            }
            if (!p.canInteractWithEntity(fish, 0) || !p.hasLineOfSight(fish) || !p.isInWater()) {
                if (!approach(fish.position())) fish = null;
                return false;
            }
            p.lookAt(EntityAnchorArgument.Anchor.EYES, fish.getBoundingBox().getCenter());
            double movement = fish.position().distanceTo(start);
            if (j.now - tracked < 10 || movement < .05 || p.getAttackStrengthScale(.5F) < .999F)
                return false;
            int damage = wear();
            double distance = p.distanceTo(fish);
            check(
                    eligible(fish) && damage == originalWear + 2 * (number - 1),
                    "Unexpected target or tool");
            site = fish.position();
            System.out.println(
                    "COAST_SWIM mob="
                            + fish.getUUID()
                            + " tick="
                            + j.now
                            + " since="
                            + tracked
                            + " spawn="
                            + fish.getSpawnType()
                            + " hp="
                            + fish.getHealth()
                            + " ai="
                            + !fish.isNoAi()
                            + " bucket="
                            + fish.fromBucket()
                            + " move="
                            + movement
                            + " dist="
                            + distance
                            + " air="
                            + p.getAirSupply()
                            + " wear="
                            + damage
                            + " strength="
                            + p.getAttackStrengthScale(.5F));
            p.attack(fish);
            check(
                    fish.isDeadOrDying() && wear() == damage + 2 && taken.add(fish.getUUID()),
                    "Failed ordinary strike");
            struck = j.now;
            j.shot = "coast-swim-" + number;
            return false;
        }

        private boolean collect() {
            check(
                    j.now - struck < 100 && p.getAirSupply() > 50,
                    "Missing original cod drop or low air");
            if (count(Items.COD) == number) {
                System.out.println(
                        "COAST_TAKE mob="
                                + fish.getUUID()
                                + " tick="
                                + j.now
                                + " total="
                                + number
                                + " assisted="
                                + assisted
                                + " wear="
                                + wear()
                                + " food="
                                + p.getFoodData().getFoodLevel());
                j.until = j.now + 25;
                return true;
            }
            check(count(Items.COD) == number - 1, "Unexpected cod stack");
            for (var drop :
                    j.level.getEntitiesOfClass(
                            ItemEntity.class,
                            new AABB(site, site).inflate(5),
                            i -> i.isAlive() && i.getItem().is(Items.COD))) {
                if (p.distanceToSqr(drop) > 2) {
                    approach(drop.position());
                    return false;
                }
                if (!drop.hasPickUpDelay() && drop.getItem().getCount() == 1) {
                    drop.playerTouch(p);
                    assisted = count(Items.COD) == number;
                    return false;
                }
            }
            return false;
        }
    }
}
