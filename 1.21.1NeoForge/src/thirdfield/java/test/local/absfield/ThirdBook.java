package test.local.absfield;

import static test.local.absfield.Journey.POOL;
import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.client.SupplyPlanScreen;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.SupplyPlanMenu;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Make a guide from the old world's cane, one natural leather drop and one of the coastal cod. */
final class ThirdBook {
    private static final BlockPos ROOT = new BlockPos(-210, 63, 1567);
    private static final BlockPos BANK = POOL.south().above();
    private static final List<BlockPos> PASTURES = List.of(new BlockPos(-219, 104, 1598),
            new BlockPos(-490, 64, 1555), new BlockPos(-363, 97, 1556));
    private static final Item PICK = Items.STONE_PICKAXE;
    private static final Item GUIDE = Journey.item("field_guide");
    private static final Item SHARD = Items.AMETHYST_SHARD;
    private static volatile Consumer<Minecraft> intent;
    private static volatile UUID target;
    private static volatile boolean cane;
    private final Journey j;
    private final ServerPlayer p;
    private final Company keeper;
    private final int fish, shards, kills, wear, affection;
    private final long revision;
    private long deadline;

    ThirdBook(Journey journey) {
        j = journey;
        p = j.p;
        keeper = new Company(j);
        fish = count(Items.COD);
        shards = count(SHARD);
        kills = cows();
        wear = damage();
        affection = keeper.bond();
        revision = keeper.soul().revision();
        check(j.level == p.server.overworld() && j.level.getDifficulty() == Difficulty.PEACEFUL
                && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && j.level.getSeed() == 18744L
                && j.level.getDayTime() == j.now, "Expected isolated campaign");
        check(p.getOffhandItem().isEmpty() && p.getInventory().items.stream().filter(s -> s.isEmpty()).count() >= 5
                && fish > 0 && shards >= 2 && count(PICK) == 1 && count(Journey.item("meow_blade_stage_2")) == 1
                && keeper.soul().form().equals("sword") && affection >= 10 && affection < 24,
                "Need a coastal cod, extra shards, stone pick, original sword, empty offhand and five free slots");
        for (var item : List.of(Items.SUGAR_CANE, Items.LEATHER, Items.BEEF, Items.PAPER, Items.BOOK, GUIDE))
            check(count(item) == 0, "Unexpected supply " + item);
        check(SupplyPlan.snapshot(p).status() == SupplyPlan.Status.NONE, "Unexpected existing plan");
    }

    static void control(Minecraft mc) {
        if (intent != null) {
            var next = intent;
            intent = null;
            next.accept(mc);
        }
        var id = target;
        if (id == null && !cane) return;
        var player = mc.player;
        check(player != null && mc.level != null && mc.screen == null, "Missing harvest client");
        Vec3 aim;
        if (cane) {
            if (!player.getMainHandItem().isEmpty() || !mc.level.getBlockState(ROOT.above()).is(Blocks.SUGAR_CANE)) return;
            aim = Vec3.atCenterOf(ROOT.above());
        } else {
            if (!player.getMainHandItem().is(PICK) || player.getAttackStrengthScale(.5F) < .999F) return;
            var herd = mc.level.getEntitiesOfClass(Cow.class, player.getBoundingBox().inflate(4),
                    c -> id.equals(c.getUUID()) && c.isAlive() && !c.isBaby());
            if (herd.isEmpty()) return;
            aim = herd.getFirst().getBoundingBox().getCenter();
        }
        var d = aim.subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
        if (cane) {
            if (!(mc.hitResult instanceof BlockHitResult ray) || ray.getType() != HitResult.Type.BLOCK
                    || !ray.getBlockPos().equals(ROOT.above())) return;
            cane = false;
        } else {
            if (!(mc.hitResult instanceof EntityHitResult ray) || !ray.getEntity().getUUID().equals(id)) return;
            target = null;
        }
        KeyMapping.click(mc.options.keyAttack.getKey());
        System.out.println("BOOK_KEY attack=" + (id == null ? "upper-cane" : id));
    }

    private int count(Item item) {
        return j.hands.count(item);
    }

    private int cows() {
        return p.getStats().getValue(Stats.ENTITY_KILLED.get(EntityType.COW));
    }

    private int damage() {
        return p.getInventory().items.stream().filter(s -> s.is(PICK)).findFirst().orElseThrow().getDamageValue();
    }

    private void log(String step) {
        check(keeper.soul().revision() == revision && keeper.bond() == affection && j.level.getDayTime() == j.now
                && SupplyPlan.snapshot(p).status() == SupplyPlan.Status.NONE, "Unexpected plan, blade or day change");
        System.out.println("THIRD_BOOK step=" + step + " tick=" + j.now + " xp=" + p.totalExperience
                + " cod=" + count(Items.COD) + " cane=" + count(Items.SUGAR_CANE) + " leather=" + count(Items.LEATHER)
                + " beef=" + count(Items.BEEF) + " paper=" + count(Items.PAPER) + " book=" + count(Items.BOOK)
                + " guide=" + count(GUIDE) + " shards=" + count(SHARD) + " off=" + p.getOffhandItem().getCount()
                + " cows=" + (cows() - kills) + " wear=" + (damage() - wear) + " bond=" + affection
                + " revision=" + revision + " plan=NONE");
    }

    private void send(Consumer<Minecraft> action) {
        j.action(() -> {
            check(intent == null, "Previous book input not yet delivered");
            intent = action;
            j.until = j.now + 9;
        });
    }

    private void waitFor(String label, int ticks, BooleanSupplier condition) {
        j.action(() -> deadline = j.now + ticks);
        j.steps.add(() -> {
            check(j.now < deadline, "Timeout " + label + " at " + p.position() + " " + p.getInventory().items);
            return condition.getAsBoolean();
        });
    }

    /** Stand on the real drop. Vanilla delay, collisions and inventory space decide pickup. */
    private boolean collect(Vec3 site, Item... accepted) {
        var drops = j.level.getEntitiesOfClass(ItemEntity.class, new AABB(site, site).inflate(5),
                e -> e.isAlive() && List.of(accepted).contains(e.getItem().getItem()));
        if (drops.isEmpty()) return true;
        var item = drops.getFirst();
        if (p.distanceToSqr(item) > .8 && !item.hasPickUpDelay() && (item.onGround() || item.isInWater())) {
            var feet = item.blockPosition();
            if (SupplySpot.dry(j.level, feet) || j.level.getBlockState(feet).is(Blocks.WATER)
                    && j.level.isEmptyBlock(feet.above())) {
                j.hands.travel(feet, site);
                j.until = j.now + 5;
            }
        }
        return false;
    }

    private void harvest() {
        j.action(() -> {
            for (int y = 0; y < 4; y++) check(j.level.getBlockState(ROOT.above(y)).is(Blocks.SUGAR_CANE),
                    "Missing old four-high coastal cane");
            check(SupplySpot.dry(j.level, ROOT.south()) && j.level.isEmptyBlock(ROOT.above(4)), "Changed cane bank");
            j.hands.select(Items.AIR);
            j.hands.travel(ROOT.south(), Vec3.atCenterOf(ROOT.above()));
            j.until = j.now + 18;
        });
        j.photo("book-cane");
        j.action(() -> cane = true);
        waitFor("break the second segment", 100,
                () -> !cane && j.level.isEmptyBlock(ROOT.above()) && j.level.isEmptyBlock(ROOT.above(3)));
        j.action(() -> {
            check(j.level.getBlockState(ROOT).is(Blocks.SUGAR_CANE), "Cane root lost");
            j.hands.travel(ROOT, Vec3.atCenterOf(ROOT.north()));
            j.until = j.now + 14;
        });
        waitFor("three cane drops", 120, () -> collect(Vec3.atCenterOf(ROOT), Items.SUGAR_CANE)
                && count(Items.SUGAR_CANE) == 3);
        j.action(() -> log("cane"));
    }

    private final class Leather implements BooleanSupplier {
        private int pasture, previous, attacks;
        private long issued, died;
        private Cow cow;
        private Vec3 drop;
        private float health;

        private void approach() {
            var focus = cow.getBoundingBox().getCenter();
            var base = cow.blockPosition();
            for (var near : BlockPos.betweenClosed(base.offset(-2, -1, -2), base.offset(2, 1, 2))) {
                var feet = Vec3.atBottomCenterOf(near);
                double distance = feet.distanceToSqr(cow.position());
                if (distance < .8 || distance > 4 || !SupplySpot.dry(j.level, near)) continue;
                var ray = j.level.clip(new ClipContext(feet.add(0, 1.62, 0), focus, ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE, p));
                if (ray.getType() != HitResult.Type.MISS) continue;
                j.hands.travel(near.immutable(), focus);
                j.until = j.now + 3;
                return;
            }
        }

        @Override public boolean getAsBoolean() {
            if (drop != null) {
                check(j.now - died < 150, "Missing natural leather or beef pickup");
                if (j.now - died < 20 || !collect(drop, Items.LEATHER, Items.BEEF)) return false;
                harvested++;
                check(count(Items.BEEF) > previous && cows() == kills + harvested, "No recorded cow drop");
                System.out.println("BOOK_DROP id=" + cow.getUUID() + " tick=" + j.now + " kills=" + harvested
                        + " hits=" + attacks + " leather=" + count(Items.LEATHER) + " beef=" + count(Items.BEEF));
                drop = null;
                cow = null;
                return count(Items.LEATHER) > 0;
            }
            if (cow == null) {
                check(harvested < 8, "No leather after eight natural cows");
                cow = j.level.getEntitiesOfClass(Cow.class, p.getBoundingBox().inflate(55), c -> c.isAlive()
                        && !c.isNoAi() && !c.isBaby() && c.getHealth() == 10 && c.getMaxHealth() == 10
                        && (c.getSpawnType() == MobSpawnType.CHUNK_GENERATION || c.getSpawnType() == MobSpawnType.NATURAL))
                        .stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
                if (cow == null) {
                    check(pasture < PASTURES.size(), "No loaded natural cattle");
                    var stop = PASTURES.get(pasture++);
                    check(SupplySpot.dry(j.level, stop), "Blocked pasture");
                    j.hands.travel(stop, Vec3.atCenterOf(stop.north(3)));
                    j.until = j.now + 38;
                    return false;
                }
                System.out.println("BOOK_COW id=" + cow.getUUID() + " tick=" + j.now
                        + " hp=" + cow.getHealth() + " spawn=" + cow.getSpawnType());
                health = cow.getHealth();
                previous = count(Items.BEEF);
                attacks = 0;
                issued = 0;
            }
            if (cow.getHealth() < health) {
                target = null;
                attacks++;
                check(cow.getHealth() == Math.max(0F, health - 3F), "Unexpected damage to natural cow");
                System.out.println("BOOK_HIT id=" + cow.getUUID() + " tick=" + j.now + " hp=" + cow.getHealth()
                        + " index=" + attacks + " wear=" + (damage() - wear));
                health = cow.getHealth();
                if (cow.isDeadOrDying()) {
                    drop = cow.position();
                    died = j.now;
                    return false;
                }
            }
            check(cow.isAlive() && p.getMainHandItem().is(PICK), "Lost natural cow or pick");
            if (j.now - issued < 8 || p.getAttackStrengthScale(.5F) < .999F) return false;
            boolean missed = issued != 0 && target != null;
            target = null;
            if (!p.hasLineOfSight(cow) || !p.canInteractWithEntity(cow, 0) || p.distanceToSqr(cow) > 5
                    || missed) {
                approach();
                issued = 0;
                return false;
            }
            issued = j.now;
            target = cow.getUUID();
            return false;
        }
    }

    private int harvested;

    private void swapShard(boolean borrow) {
        send(mc -> {
            check(mc.screen == null && mc.player.getMainHandItem().is(GUIDE), "Handbook not selected");
            KeyMapping.click(mc.options.keyInventory.getKey());
        });
        send(mc -> {
            check(mc.screen instanceof InventoryScreen, "Inventory did not open");
            var menu = mc.player.inventoryMenu;
            int source = menu.slots.stream().filter(s -> s.index >= 9 && s.index < 45 && s.getItem().is(SHARD))
                    .findFirst().orElseThrow().index;
            check(menu.getCarried().isEmpty() && menu.getSlot(source).getItem().getCount() == shards - (borrow ? 0 : 1)
                    && menu.getSlot(45).getItem().getCount() == (borrow ? 0 : 1), "Unexpected shard stacks");
            int[] order = borrow ? new int[] {source, 45, source} : new int[] {45, source};
            for (int slot : order) mc.gameMode.handleInventoryMouseClick(menu.containerId, slot,
                    borrow && slot == 45 ? 1 : 0, ClickType.PICKUP, mc.player);
            check(menu.getCarried().isEmpty(), "Shard left on the cursor");
        });
        j.action(() -> {
            check(p.getMainHandItem().is(GUIDE) && p.inventoryMenu.getCarried().isEmpty() && count(SHARD) == shards
                    && (borrow ? p.getOffhandItem().is(SHARD) && p.getOffhandItem().getCount() == 1 : p.getOffhandItem().isEmpty()),
                    "Wrong shard split or return");
            log(borrow ? "borrow" : "return");
        });
        if (borrow) j.photo("book-shard");
        send(mc -> mc.screen.onClose());
    }

    void schedule() {
        j.action(() -> log("source"));
        harvest();
        j.action(() -> {
            j.hands.select(PICK);
            j.until = j.now + 20;
        });
        waitFor("natural leather", 2800, new Leather());
        j.action(() -> {
            j.hands.select(Items.LEATHER);
            log("leather");
        });
        j.photo("book-leather");
        j.bench(() -> {
            j.craft(Items.PAPER, 3, Items.SUGAR_CANE, Items.SUGAR_CANE, Items.SUGAR_CANE, null, null, null, null, null, null);
            log("paper");
            j.craft(Items.BOOK, 1, Items.PAPER, Items.PAPER, Items.PAPER, Items.LEATHER, null, null, null, null, null);
            log("book");
            j.craft(GUIDE, 1, Items.BOOK, Items.COD, null, null, null, null, null, null, null);
            log("guide");
        });
        j.action(() -> {
            check(count(GUIDE) == 1 && count(Items.COD) == fish - 1 && count(SHARD) == shards, "Wrong guide cost");
            j.hands.select(GUIDE);
            j.until = j.now + 10;
        });
        j.photo("book-guide");
        swapShard(true);
        send(mc -> mc.player.setXRot(-50));
        send(mc -> {
            check(mc.screen == null && mc.hitResult.getType() == HitResult.Type.MISS
                    && mc.player.getMainHandItem().is(GUIDE) && mc.player.getOffhandItem().is(SHARD)
                    && !mc.player.isShiftKeyDown(), "Aim at open sky with the guide and shard");
            KeyMapping.click(mc.options.keyUse.getKey());
            System.out.println("BOOK_KEY use=guide shard=1 hit=MISS");
        });
        waitFor("supply plan", 140, () -> p.containerMenu instanceof SupplyPlanMenu);
        j.action(() -> {
            var menu = (SupplyPlanMenu) p.containerMenu;
            check(!menu.hasSupplyPlan() && menu.snapshot().status() == SupplyPlan.Status.NONE
                    && menu.stillValid(p) && menu.getCarried().isEmpty(), "Unexpected saved plan");
            log("empty");
        });
        send(mc -> check(mc.screen instanceof SupplyPlanScreen screen
                && screen.getMenu().snapshot().status() == SupplyPlan.Status.NONE
                && !screen.getMenu().hasSupplyPlan(), "Missing empty plan screen"));
        j.photo("book-plan-empty");
        send(mc -> mc.screen.onClose());
        waitFor("plan close", 100, () -> p.containerMenu == p.inventoryMenu);
        swapShard(false);
        j.action(() -> {
            check(SupplySpot.dry(j.level, BANK), "South bank lost");
            j.hands.travel(BANK, Vec3.atCenterOf(POOL));
            j.until = j.now + 15;
        });
        j.photo("book-return");
        j.action(() -> {
            check(p.blockPosition().equals(BANK) && p.getOffhandItem().isEmpty() && p.getMainHandItem().is(GUIDE)
                    && count(SHARD) == shards && j.age(j.lowTray) > 0 && j.age(j.highTray) > 0, "Bad guide handoff");
            log("complete");
        });
    }
}
