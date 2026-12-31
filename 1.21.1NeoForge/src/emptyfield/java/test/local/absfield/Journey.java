package test.local.absfield;

import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.garden.SpringCrystalTray;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cod;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.function.BooleanSupplier;

/**
 * Isolated natural survival campaign using vanilla mining, drops and actual survival container
 * clicks.
 */
class Journey {
    static final Item PLANK = Items.CHERRY_PLANKS,
            STICK = Items.STICK,
            SHARD = Items.AMETHYST_SHARD;
    static final Item ROCK = Items.COBBLESTONE,
            PICK = Items.IRON_PICKAXE,
            BLOOM = item("fragrant_cherry_blossom");
    static final Item TRAY = item("spring_crystal_tray"), HOT = item("blossom_spring_stone");
    static final Item CORE = item("resonance_heart"), BLADE = item("meow_blade");
    static final BlockPos CAMP = new BlockPos(-348, 81, 1511);
    static final BlockPos POOL = new BlockPos(-326, 83, 1511);
    static final BlockPos GEM = new BlockPos(-338, 19, 1496);
    static final String part = System.getProperty("absmod.journey");
    final ServerPlayer p;
    final ServerLevel level;
    final SupplyGather hands;
    final Queue<BooleanSupplier> steps = new ArrayDeque<>();
    final long start;
    BlockPos table = CAMP.north(2), furnace = table.east();
    long now, until, wall;
    String shot;
    int index;

    static Item item(String name) {
        return BuiltInRegistries.ITEM
                .getOptional(ResourceLocation.parse("absmod:" + name))
                .orElseThrow();
    }

    Journey(ServerPlayer player, java.util.function.Consumer<Journey> schedule) {
        p = player;
        level = p.serverLevel();
        hands = new SupplyGather(p, true);
        now = start = level.getGameTime();
        wall = System.currentTimeMillis();
        check(
                p.gameMode.isSurvival()
                        && level.getSeed() == 18744
                        && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                        && level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)
                        && level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT),
                "Invalid game rules");
        System.out.println(
                "PATH_START phase="
                        + part
                        + " tick="
                        + start
                        + " wall="
                        + wall
                        + " day="
                        + level.getDayTime()
                        + " empty="
                        + p.getInventory().isEmpty()
                        + " xp="
                        + p.totalExperience
                        + " feet="
                        + p.blockPosition().toShortString()
                        + " player="
                        + p.getUUID()
                        + " difficulty="
                        + level.getDifficulty());
        if (!part.equals("gather")) {
            table = station(Blocks.CRAFTING_TABLE);
            furnace = station(Blocks.FURNACE);
            check(!p.getInventory().isEmpty(), "Empty preexisting inventory");
        }
        schedule.accept(this);
        action(
                () -> {
                    check(
                            p.isAlive()
                                    && p.gameMode.isSurvival()
                                    && p.containerMenu == p.inventoryMenu
                                    && p.inventoryMenu.getCarried().isEmpty(),
                            "Invalid final state");
                    System.out.println(
                            "PATH_END tick="
                                    + now
                                    + " wall="
                                    + System.currentTimeMillis()
                                    + " day="
                                    + level.getDayTime()
                                    + " hp="
                                    + p.getHealth()
                                    + " xp="
                                    + p.totalExperience
                                    + " bag="
                                    + p.getInventory().items);
                });
    }

    void friends() {
        check(
                hands.count(Items.COD) == 1
                        && hands.count(BLADE) == 1
                        && hands.count(SHARD) == 8
                        && hands.count(Items.COPPER_INGOT) == 8,
                "Unexpected provisions");
        steps.add(new CatchCod(2));
        visit(table);
        action(
                () -> {
                    check(hands.count(Items.COD) == 2, "Need two remaining cod");
                    hands.select(BLADE);
                    mark("packed");
                });
        photo("48-provisions");
    }

    void opening() {
        switch (part) {
            case "gather" -> gather();
            case "ore" -> ore();
            case "blossom" -> blossom();
            case "coast" -> coast();
            case "feather" -> feather();
            case "spring" -> spring();
            case "seed" -> seed(false);
            case "heart" -> produce();
            case "blade" -> seed(true);
            case "friends" -> friends();
            case "company", "dawn", "walk1", "walk2", "walk3" -> new Company(this).schedule(part);
            case "blocked", "upgrade", "reload" -> new JourneyWorkshop(this, part).schedule();
            default -> throw new IllegalArgumentException(part);
        }
    }

    void gather() {
        check(p.getInventory().isEmpty() && p.totalExperience == 0, "Starter supplies");
        check(SupplySpot.dry(level, CAMP), "Invalid campsite");
        photo("00-spawn");
        mine(Blocks.CHERRY_LOG, Items.CHERRY_LOG, 16, Items.AIR, 55, 200, 160, 3, "01-timber");
        mine(Blocks.PINK_PETALS, Items.PINK_PETALS, 2, Items.AIR, 55, 200, 40, 3, "02-petals");
        visit(table);
        action(
                () -> {
                    for (int i = 0; i < 13; ++i)
                        craft(PLANK, 4, Items.CHERRY_LOG, null, null, null);
                    craft(Items.CRAFTING_TABLE, 1, PLANK, PLANK, PLANK, PLANK);
                    for (int i = 0; i < 3; i++) craft(STICK, 4, PLANK, null, PLANK, null);
                    for (int i = 0; i < 2; i++)
                        craft(Items.PINK_DYE, 1, Items.PINK_PETALS, null, null, null);
                    table = placeStation(Items.CRAFTING_TABLE, table);
                });
        bench(() -> pick(Items.WOODEN_PICKAXE, PLANK));
        mine(Blocks.STONE, ROCK, 11, Items.WOODEN_PICKAXE, 30, 100, 256, 2, "03-stone");
        bench(
                () -> {
                    pick(Items.STONE_PICKAXE, ROCK);
                    craft(Items.FURNACE, 1, ROCK, ROCK, ROCK, ROCK, null, ROCK, ROCK, ROCK, ROCK);
                });
        visit(furnace);
        action(() -> furnace = placeStation(Items.FURNACE, furnace));
        mine(Blocks.IRON_ORE, Items.RAW_IRON, 6, Items.STONE_PICKAXE, -10, 180, 144, 4, "04-iron");
        smelt(Items.RAW_IRON, Items.IRON_INGOT, 6, "05-iron-smelt");
        bench(
                () -> {
                    pick(PICK, Items.IRON_INGOT);
                    var iron = Items.IRON_INGOT;
                    craft(Items.BUCKET, 1, iron, null, iron, null, iron, null, null, null, null);
                });
        action(
                () -> {
                    check(
                            level.getBlockState(GEM).is(Blocks.AMETHYST_CLUSTER)
                                    && level.getBlockState(GEM.below()).is(Blocks.BUDDING_AMETHYST),
                            "Natural cluster or parent not present");
                    try {
                        var chunk =
                                net.minecraft.world.level.chunk.storage.ChunkSerializer.write(
                                        level, level.getChunkAt(GEM));
                        net.minecraft.nbt.NbtIo.writeCompressed(
                                chunk, java.nio.file.Path.of("geode.nbt"));
                    } catch (java.io.IOException e) {
                        throw new IllegalStateException(e);
                    }
                    mark("geode-found");
                });
        mine(Blocks.AMETHYST_CLUSTER, SHARD, 4, PICK, -60, 50, 1, 1, "06-geode");
        action(
                () -> {
                    check(
                            level.getBlockState(GEM).isAir()
                                    && level.getBlockState(GEM.below()).is(Blocks.BUDDING_AMETHYST)
                                    && hands.count(SHARD) == 4,
                            "First four shards");
                    hands.select(SHARD);
                });
        photo("07-shards");
        visit(table);
        photo("08-return");
    }

    void ore() {
        check(
                hands.count(PICK) == 1 && hands.count(SHARD) == 4 && hands.count(Items.BUCKET) == 1,
                "Bad starting kit");
        check(
                hands.count(Items.COPPER_INGOT) == 0
                        && hands.count(Items.GOLD_INGOT) == 0
                        && hands.count(Items.DIAMOND) == 0,
                "Unexpected metals");
        mine(Blocks.CALCITE, Items.CALCITE, 5, PICK, -60, 50, 256, 3, "09-calcite");
        mine(Blocks.CHERRY_LOG, Items.CHERRY_LOG, 4, Items.AIR, 55, 200, 168, 3, "10-fuel");
        mine(Blocks.COPPER_ORE, Items.RAW_COPPER, 13, PICK, 2, 103, 1800, 4, "11-copper");
        mine(Blocks.DEEPSLATE_GOLD_ORE, Items.RAW_GOLD, 1, PICK, -60, 8, 460, 5, "12-gold");
        mine(Blocks.DEEPSLATE_DIAMOND_ORE, Items.DIAMOND, 2, PICK, -60, 0, 680, 6, "13-diamond");
        smelt(Items.CHERRY_LOG, Items.CHARCOAL, 1, "13-charcoal");
        smelt(Items.RAW_GOLD, Items.GOLD_INGOT, 1, "14-gold-ready");
        smelt(Items.RAW_COPPER, Items.COPPER_INGOT, 13, "15-copper-ready");
        action(
                () -> {
                    check(
                            hands.count(SHARD) == 4
                                    && hands.count(Items.COPPER_INGOT) == 13
                                    && hands.count(Items.GOLD_INGOT) == 1
                                    && hands.count(Items.DIAMOND) >= 2,
                            "Metals incomplete");
                    hands.select(Items.COPPER_INGOT);
                    mark("supplies");
                });
        photo("16-provisions");
    }

    void blossom() {
        check(
                hands.count(Items.BUCKET) == 1 && hands.count(Items.COPPER_INGOT) == 13,
                "Empty water source kit");
        action(() -> hands.select(Items.AIR));
        mine(Blocks.CHERRY_LEAVES, BLOOM, 1, Items.AIR, 62, 158, 1430, 4, "17-orchard");
        action(
                () -> {
                    hands.select(BLOOM);
                    mark("fragrant");
                });
        photo("18-blossom");
        bench(
                () -> {
                    craft(
                            Items.CAMPFIRE,
                            1,
                            null,
                            STICK,
                            null,
                            STICK,
                            Items.CHARCOAL,
                            STICK,
                            Items.CHERRY_LOG,
                            Items.CHERRY_LOG,
                            Items.CHERRY_LOG);
                    var ca = Items.CALCITE;
                    var cu = Items.COPPER_INGOT;
                    craft(HOT, 1, null, BLOOM, null, ca, Items.CAMPFIRE, ca, null, ca, null);
                    for (int i = 0; i < 2; i++)
                        craft(TRAY, 1, cu, ca, cu, PLANK, PLANK, PLANK, null, null, null);
                });
        action(
                () -> {
                    hands.select(TRAY);
                    check(
                            hands.count(TRAY) == 2
                                    && hands.count(HOT) == 1
                                    && hands.count(Items.COPPER_INGOT) == 9,
                            "Station stock");
                    mark("tray-ready");
                });
        photo("19-trays");
    }

    void coast() {
        check(
                hands.count(Items.COD) == 0 && hands.count(Items.BUCKET) == 1,
                "Old fishing supplies");
        steps.add(new CatchCod(1));
        steps.add(new CatchCod(2));
        action(
                () -> {
                    var site = new BlockPos(-396, 62, 1463);
                    var source = BlockPos.spiralAround(site, 28, Direction.EAST, Direction.SOUTH);
                    for (var cell : source) {
                        if (!level.getBlockState(cell).is(Blocks.WATER)
                                || !level.getFluidState(cell).isSource()
                                || !level.isEmptyBlock(cell.above())
                                || !level.isEmptyBlock(cell.above(2))) continue;
                        hands.select(Items.BUCKET);
                        hands.travel(cell.immutable(), Vec3.atCenterOf(cell));
                        until = now + 4;
                        return;
                    }
                    throw new IllegalStateException("No surface water");
                });
        action(
                () -> {
                    var aim =
                            p.getEyePosition()
                                    .add(p.getViewVector(1).scale(p.blockInteractionRange()));
                    var hit =
                            level.clip(
                                    new ClipContext(
                                            p.getEyePosition(),
                                            aim,
                                            ClipContext.Block.OUTLINE,
                                            ClipContext.Fluid.SOURCE_ONLY,
                                            p));
                    check(
                            hit.getType() == HitResult.Type.BLOCK
                                    && level.getBlockState(hit.getBlockPos()).is(Blocks.WATER)
                                    && level.getFluidState(hit.getBlockPos()).isSource(),
                            "Missed water");
                    var result =
                            p.gameMode.useItem(
                                    p,
                                    level,
                                    p.getMainHandItem(),
                                    net.minecraft.world.InteractionHand.MAIN_HAND);
                    check(
                            result.consumesAction()
                                    && hands.count(Items.WATER_BUCKET) == 1
                                    && hands.count(Items.BUCKET) == 0,
                            "Bucket fill");
                    mark("filled-ocean-" + hit.getBlockPos().toShortString());
                });
        photo("24-bucket");
        visit(table);
        action(() -> hands.select(Items.COD));
        photo("25-catch");
    }

    /** Find a naturally spawned cod. Only the player's travel is shortened. */
    private final class CatchCod implements BooleanSupplier {
        private BlockPos water;
        private Cod fish;
        private long killed;
        private Vec3 site;
        private long arrived;
        private final int desired;

        CatchCod(int desired) {
            this.desired = desired;
        }

        @Override
        public boolean getAsBoolean() {
            if (water == null) {
                var found =
                        level.findClosestBiome3d(
                                b ->
                                        b.is(Biomes.OCEAN)
                                                || b.is(Biomes.COLD_OCEAN)
                                                || b.is(Biomes.LUKEWARM_OCEAN)
                                                || b.is(Biomes.DEEP_OCEAN),
                                CAMP.atY(60),
                                6200,
                                16,
                                level.getHeight());
                check(found != null, "No cod habitat found");
                var sea =
                        found.getFirst()
                                .atY(level.getChunkSource().getGenerator().getSeaLevel() - 1);
                for (var candidate :
                        BlockPos.spiralAround(sea, 20, Direction.EAST, Direction.SOUTH)) {
                    if (level.getBlockState(candidate).is(Blocks.WATER)
                            && level.getBlockState(candidate.below(4)).is(Blocks.WATER)
                            && level.isEmptyBlock(candidate.above())) {
                        water = candidate.immutable();
                        break;
                    }
                }
                check(water != null, "No open sea in habitat");
                hands.select(PICK);
                surface();
                arrived = now;
                System.out.println("PATH_OCEAN site=" + water.toShortString() + " tick=" + now);
                return false;
            }
            if (killed > 0) {
                if (hands.count(Items.COD) >= desired) {
                    check(hands.count(Items.COD) == desired, "Unexpected cod quantity");
                    System.out.println(
                            "PATH_CATCH mob="
                                    + fish.getUUID()
                                    + " elapsed="
                                    + (now - killed)
                                    + " count="
                                    + hands.count(Items.COD));
                    return true;
                }
                check(now - killed <= 70, "No fish drop");
                for (var entity :
                        level.getEntitiesOfClass(
                                ItemEntity.class,
                                new AABB(site, site).inflate(5),
                                item -> item.isAlive() && item.getItem().is(Items.COD))) {
                    if (p.distanceToSqr(entity) > 2) swimTo(entity.position());
                    if (!entity.hasPickUpDelay() && p.distanceToSqr(entity) < 2)
                        entity.playerTouch(p);
                }
                return false;
            }
            check(now - arrived <= 1600, "No natural cod appeared");
            if (fish == null || !fish.isAlive() || !fish.isInWater()) {
                fish =
                        level
                                .getEntitiesOfClass(
                                        Cod.class,
                                        new AABB(water).inflate(74),
                                        c ->
                                                c.isAlive()
                                                        && c.isInWater()
                                                        && !c.isNoAi()
                                                        && c.getHealth() == c.getMaxHealth()
                                                        && c.getSpawnType() == MobSpawnType.NATURAL)
                                .stream()
                                .min(Comparator.comparingDouble(p::distanceToSqr))
                                .orElse(null);
                if (fish == null) {
                    surface();
                    return false;
                }
                System.out.println(
                        "PATH_FISH mob="
                                + fish.getUUID()
                                + " spawn="
                                + fish.getSpawnType()
                                + " ai="
                                + !fish.isNoAi()
                                + " hp="
                                + fish.getHealth()
                                + " max="
                                + fish.getMaxHealth());
                swimTo(fish.position());
                until = now + 8;
                return false;
            }
            if (p.getAirSupply() < 100) {
                fish = null;
                surface();
                return false;
            }
            p.lookAt(EntityAnchorArgument.Anchor.EYES, fish.getBoundingBox().getCenter());
            if (!p.hasLineOfSight(fish) || !p.canInteractWithEntity(fish, 0)) {
                swimTo(fish.position());
                until = now + 2;
                return false;
            }
            if (p.getAttackStrengthScale(.5F) < .999F) return false;
            check(
                    p.getMainHandItem().is(PICK)
                            && fish.getSpawnType() == MobSpawnType.NATURAL
                            && fish.getHealth() == fish.getMaxHealth()
                            && !fish.isNoAi(),
                    "Invalid fish");
            site = fish.position();
            double distance = p.distanceTo(fish);
            p.attack(fish);
            check(fish.isDeadOrDying(), "Missed real fish");
            killed = now;
            System.out.println(
                    "PATH_STRIKE mob="
                            + fish.getUUID()
                            + " tick="
                            + now
                            + " dist="
                            + distance
                            + " tool="
                            + p.getMainHandItem().getItem()
                            + " hp="
                            + fish.getHealth());
            shot = "23-ocean-" + desired;
            return false;
        }

        private void surface() {
            hands.travel(water, Vec3.atCenterOf(water.north(4)));
            until = now + 14;
        }

        private void swimTo(Vec3 target) {
            var at = BlockPos.containing(target);
            for (var neighbor : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 0, 1))) {
                if (!level.getBlockState(neighbor).is(Blocks.WATER)
                        || !level.getBlockState(neighbor.above()).is(Blocks.WATER)) continue;
                hands.travel(neighbor.immutable(), target);
                return;
            }
        }
    }

    void feather() {
        check(
                hands.count(Items.FEATHER) == 0 && hands.count(Items.COPPER_INGOT) == 9,
                "Unexpected brush supply");
        steps.add(new Feather());
        bench(
                () ->
                        craft(
                                Items.BRUSH,
                                1,
                                Items.FEATHER,
                                null,
                                null,
                                Items.COPPER_INGOT,
                                null,
                                null,
                                STICK,
                                null,
                                null));
        action(
                () -> {
                    hands.select(Items.BRUSH);
                    check(
                            hands.count(Items.BRUSH) == 1 && hands.count(Items.COPPER_INGOT) == 8,
                            "Brush payment");
                    mark("brush");
                });
        photo("27-brush");
    }

    private final class Feather implements BooleanSupplier {
        net.minecraft.world.entity.animal.Chicken bird;
        Vec3 at;
        int point, kills;
        long last;

        public boolean getAsBoolean() {
            if (hands.count(Items.FEATHER) > 0) return true;
            if (at != null) {
                for (var drop :
                        level.getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(4))) {
                    if (!drop.hasPickUpDelay()
                            && drop.isAlive()
                            && p.distanceToSqr(drop) < 16
                            && drop.getItem().is(Items.FEATHER)) drop.playerTouch(p);
                }
                if (hands.count(Items.FEATHER) > 0) return true;
                if (now - last < 24) return false;
                at = null;
            }
            check(point <= 35 && kills <= 10 && now - start < 4200, "No natural feather");
            if (bird == null || !bird.isAlive()) {
                hands.select(PICK);
                bird =
                        level
                                .getEntitiesOfClass(
                                        net.minecraft.world.entity.animal.Chicken.class,
                                        p.getBoundingBox().inflate(104),
                                        c ->
                                                c.isAlive()
                                                        && !c.isBaby()
                                                        && !c.isNoAi()
                                                        && c.getHealth() == c.getMaxHealth()
                                                        && (c.getSpawnType()
                                                                        == MobSpawnType
                                                                                .CHUNK_GENERATION
                                                                || c.getSpawnType()
                                                                        == MobSpawnType.NATURAL))
                                .stream()
                                .min(Comparator.comparingDouble(p::distanceToSqr))
                                .orElse(null);
                if (bird == null) {
                    BlockPos sample =
                            CAMP.offset(104 * ((point % 6) - 2), 0, 104 * (point / 6 - 2));
                    ++point;
                    for (var column :
                            BlockPos.spiralAround(sample, 18, Direction.EAST, Direction.SOUTH)) {
                        var pos =
                                level.getHeightmapPos(
                                        net.minecraft.world.level.levelgen.Heightmap.Types
                                                .MOTION_BLOCKING_NO_LEAVES,
                                        column);
                        if (!SupplySpot.dry(level, pos)
                                || !level.getBlockState(pos.below()).is(Blocks.GRASS_BLOCK))
                            continue;
                        hands.travel(pos.immutable(), Vec3.atCenterOf(pos.north(3)));
                        until = now + 42;
                        break;
                    }
                    return false;
                }
                System.out.println(
                        "PATH_BIRD id="
                                + bird.getUUID()
                                + " hp="
                                + bird.getHealth()
                                + " spawn="
                                + bird.getSpawnType());
            }
            var center = bird.getBoundingBox().getCenter();
            if (!p.hasLineOfSight(bird)
                    || !p.canInteractWithEntity(bird, 0)
                    || p.distanceToSqr(bird) > 5) {
                var origin = bird.blockPosition();
                for (var near :
                        BlockPos.betweenClosed(origin.offset(-2, -1, -2), origin.offset(2, 2, 2))) {
                    if (!SupplySpot.dry(level, near)
                            || near.distSqr(origin) > 4
                            || near.equals(origin)) continue;
                    var ray =
                            level.clip(
                                    new ClipContext(
                                            Vec3.atBottomCenterOf(near).add(0, 1.62, 0),
                                            center,
                                            ClipContext.Block.OUTLINE,
                                            ClipContext.Fluid.NONE,
                                            p));
                    if (ray.getType() != HitResult.Type.MISS) continue;
                    hands.travel(near.immutable(), center);
                    until = now + 8;
                    return false;
                }
                bird = null;
                return false;
            }
            p.lookAt(EntityAnchorArgument.Anchor.EYES, center);
            if (p.getAttackStrengthScale(.5F) < .999F) return false;
            check(p.getMainHandItem().is(PICK), "No pick for gathering");
            at = bird.position();
            p.attack(bird);
            check(bird.isDeadOrDying(), "No chicken drop");
            System.out.println(
                    "PATH_STRIKE bird="
                            + bird.getUUID()
                            + " tick="
                            + now
                            + " hp="
                            + bird.getHealth());
            bird = null;
            last = now;
            shot = "26-feather-" + (++kills);
            until = now + 14;
            return false;
        }
    }

    BlockPos lowTray = POOL.north().above(), highTray = POOL.west().above();

    void spring() {
        check(
                hands.count(Items.WATER_BUCKET) == 1
                        && hands.count(TRAY) == 2
                        && hands.count(HOT) == 1
                        && hands.count(Items.COPPER_INGOT) == 8
                        && hands.count(Items.BRUSH) == 1,
                "Spring supplies");
        action(
                () -> {
                    hands.travel(POOL.south(), Vec3.atBottomCenterOf(POOL));
                    check(
                            level.getBlockState(POOL.below()).is(Blocks.GRASS_BLOCK),
                            "No grass " + level.getBlockState(POOL.below()));
                    until = now + 18;
                });
        photo("28-site");
        int dirt = hands.count(Items.DIRT);
        steps.add(
                () ->
                        hands.harvest(
                                List.of(POOL.below()),
                                Blocks.GRASS_BLOCK,
                                Items.DIRT,
                                dirt + 1,
                                Items.AIR));
        action(
                () -> {
                    hands.travel(POOL.south(), Vec3.atBottomCenterOf(POOL));
                    until = now + 12;
                });
        place(HOT, POOL.below());
        for (var d : List.of(Direction.NORTH, Direction.EAST, Direction.WEST))
            place(PLANK, POOL.relative(d));
        action(
                () -> {
                    hands.travel(POOL.south(2), Vec3.atBottomCenterOf(POOL.south()));
                    until = now + 8;
                });
        place(PLANK, POOL.south());
        action(
                () -> {
                    hands.travel(POOL.south().above(), Vec3.atBottomCenterOf(POOL));
                    hands.select(Items.WATER_BUCKET);
                    until = now + 10;
                });
        action(
                () -> {
                    var result =
                            p.gameMode.useItem(
                                    p, level, p.getMainHandItem(), InteractionHand.MAIN_HAND);
                    check(
                            result.consumesAction()
                                    && hands.count(Items.BUCKET) == 1
                                    && level.getBlockState(POOL).is(Blocks.WATER)
                                    && level.getFluidState(POOL).isSource(),
                            "Fill warm pool");
                    mark("warm");
                    until = now + 12;
                });
        place(TRAY, lowTray);
        place(TRAY, highTray);
        action(
                () -> {
                    check(
                            hands.count(TRAY) == 0
                                    && hands.count(HOT) == 0
                                    && level.getBlockState(POOL.below()).is(Block.byItem(HOT)),
                            "Tray or heater placement");
                    hands.select(SHARD);
                });
        photo("29-two-trays");
    }

    void place(Item block, BlockPos pos) {
        action(
                () -> {
                    check(
                            level.isEmptyBlock(pos),
                            "Occupied " + pos + " by " + level.getBlockState(pos));
                    var target = Vec3.atBottomCenterOf(pos);
                    p.lookAt(EntityAnchorArgument.Anchor.EYES, target);
                    var hit =
                            level.clip(
                                    new ClipContext(
                                            p.getEyePosition(),
                                            target.add(0, -.01, 0),
                                            ClipContext.Block.OUTLINE,
                                            ClipContext.Fluid.NONE,
                                            p));
                    check(
                            hit.getType() == HitResult.Type.BLOCK
                                    && hit.getDirection() == Direction.UP
                                    && hit.getBlockPos().equals(pos.below())
                                    && p.canInteractWithBlock(pos.below(), 0),
                            "Obstructed "
                                    + pos
                                    + " from "
                                    + p.position()
                                    + " by "
                                    + hit.getBlockPos());
                    int before = hands.count(block);
                    hands.interact(pos.below(), block, Direction.UP);
                    check(
                            level.getBlockState(pos).is(Block.byItem(block))
                                    && before == hands.count(block) + 1,
                            "Cannot place " + block + " at " + pos);
                    mark("placed-" + block + "-" + pos.toShortString());
                    until = now + 10;
                });
    }

    int age(BlockPos pos) {
        var state = level.getBlockState(pos);
        check(state.is(Block.byItem(TRAY)), "Tray lost " + pos);
        return state.getValue(SpringCrystalTray.AGE);
    }

    void clickTray(BlockPos pos, Item hand, boolean tuned) {
        action(
                () -> {
                    hands.select(hand);
                    var target = Vec3.atBottomCenterOf(pos).add(0, .3125, 0);
                    if (tuned)
                        target =
                                target.relative(
                                        level.getBlockState(pos).getValue(SpringCrystalTray.FACING),
                                        .3);
                    p.lookAt(EntityAnchorArgument.Anchor.EYES, target);
                    until = now + 8;
                });
        action(
                () -> {
                    var hit = p.pick(p.blockInteractionRange(), 1, false);
                    check(
                            hit instanceof net.minecraft.world.phys.BlockHitResult r
                                    && hit.getType() == HitResult.Type.BLOCK
                                    && r.getBlockPos().equals(pos)
                                    && r.getDirection() == Direction.UP
                                    && p.canInteractWithBlock(pos, 0),
                            "Missed tray " + pos + " at " + hit);
                    int gems = hands.count(SHARD);
                    var before = level.getBlockState(pos);
                    check(!p.isShiftKeyDown(), "Stale sneak input");
                    var result =
                            p.gameMode.useItemOn(
                                    p,
                                    level,
                                    p.getMainHandItem(),
                                    InteractionHand.MAIN_HAND,
                                    (net.minecraft.world.phys.BlockHitResult) hit);
                    check(result.consumesAction(), "Tray refused " + hand);
                    var state = level.getBlockState(pos);
                    if (hand == SHARD)
                        check(age(pos) == 1 && gems == hands.count(SHARD) + 1, "Seed");
                    else if (hand == Items.AIR)
                        check(
                                age(pos) == 0
                                        && gems + SpringCrystalTray.yieldCount(before)
                                                == hands.count(SHARD),
                                "Harvest");
                    else
                        check(
                                state.getValue(SpringCrystalTray.NOTES)
                                                == before.getValue(SpringCrystalTray.NOTES) + 1
                                        && hands.count(SHARD) == gems,
                                "Chime");
                    mark(
                            "tray-"
                                    + pos.toShortString()
                                    + "-"
                                    + hand
                                    + "-"
                                    + age(pos)
                                    + "-"
                                    + state.getValue(SpringCrystalTray.NOTES));
                    until = now + 11;
                });
    }

    void seed(boolean again) {
        String prefix = again ? "second" : "first";
        action(
                () -> {
                    check(hands.count(SHARD) == (again ? 2 : 4), "Unexpected seed balance");
                    hands.travel(POOL.south().above(), Vec3.atCenterOf(lowTray));
                    until = now + 14;
                });
        if (!again) {
            clickTray(lowTray, SHARD, false);
            clickTray(highTray, SHARD, false);
        }
        photo(prefix + "-seed");
        for (int next = 2; next <= 3; next++) {
            int target = next;
            steps.add(
                    () -> {
                        check(now - start < 2400, "No crop");
                        return age(lowTray) >= target && age(highTray) >= target;
                    });
            action(() -> mark("both-" + target));
            photo(prefix + "-age-" + next);
        }
        if (!again)
            for (int n = 1; n <= 3; n++) {
                clickTray(lowTray, Items.BRUSH, true);
                photo(prefix + "-note-" + n);
            }
        clickTray(lowTray, Items.AIR, false);
        clickTray(highTray, Items.AIR, false);
        photo(prefix + "-harvest");
        clickTray(lowTray, SHARD, false);
        clickTray(highTray, SHARD, false);
        action(
                () -> {
                    check(
                            hands.count(SHARD) == (again ? 8 : 10)
                                    && hands.count(Items.COPPER_INGOT) == 8,
                            "Tray balance");
                    hands.select(Items.BRUSH);
                    check(p.getMainHandItem().getDamageValue() == 3, "Brush durability");
                    mark(prefix + "-balance");
                });
        photo(prefix + "-balance");
    }

    void produce() {
        check(
                hands.count(SHARD) == 10
                        && hands.count(Items.COD) == 2
                        && hands.count(Items.GOLD_INGOT) == 1
                        && hands.count(Items.PINK_DYE) == 2
                        && hands.count(Items.DIAMOND) == 2,
                "Crafting balance");
        bench(
                () -> {
                    craft(
                            CORE,
                            1,
                            SHARD,
                            SHARD,
                            SHARD,
                            SHARD,
                            Items.GOLD_INGOT,
                            Items.PINK_DYE,
                            null,
                            null,
                            null);
                    craft(
                            Items.DIAMOND_SWORD,
                            1,
                            null,
                            Items.DIAMOND,
                            null,
                            null,
                            Items.DIAMOND,
                            null,
                            null,
                            STICK,
                            null);
                    craft(
                            BLADE,
                            1,
                            Items.COD,
                            SHARD,
                            null,
                            SHARD,
                            Items.DIAMOND_SWORD,
                            SHARD,
                            null,
                            SHARD,
                            Items.PINK_DYE);
                });
        action(
                () -> {
                    hands.select(CORE);
                    check(
                            hands.count(SHARD) == 2
                                    && hands.count(BLADE) == 1
                                    && hands.count(CORE) == 1
                                    && hands.count(Items.COD) == 1
                                    && hands.count(Items.COPPER_INGOT) == 8,
                            "First craft balance");
                    mark("blade-heart");
                });
        photo("30-heart");
        action(() -> hands.select(BLADE));
        photo("31-blade");
    }

    void action(Runnable work) {
        steps.add(
                () -> {
                    work.run();
                    return true;
                });
    }

    void photo(String title) {
        action(() -> until = now + 13);
        action(
                () -> {
                    shot = title;
                    until = now + 5;
                });
    }

    void mark(String label) {
        System.out.println(
                "PATH_MARK "
                        + label
                        + " tick="
                        + now
                        + " day="
                        + level.getDayTime()
                        + " wall="
                        + System.currentTimeMillis()
                        + " step="
                        + index
                        + " shards="
                        + hands.count(SHARD)
                        + " copper="
                        + hands.count(Items.COPPER_INGOT));
    }

    void visit(BlockPos at) {
        action(
                () -> {
                    hands.travel(CAMP, Vec3.atCenterOf(at));
                    until = now + 12;
                });
    }

    BlockPos station(Block block) {
        for (var pos : BlockPos.betweenClosed(CAMP.offset(-2, 0, -2), CAMP.offset(2, 0, 2)))
            if (level.getBlockState(pos).is(block)) return pos.immutable();
        throw new IllegalStateException("Missing " + block);
    }

    BlockPos placeStation(Item item, BlockPos target) {
        var positions = new ArrayList<BlockPos>();
        positions.add(target);
        for (var pos : BlockPos.betweenClosed(CAMP.offset(-2, 0, -2), CAMP.offset(2, 0, 2)))
            positions.add(pos.immutable());
        for (var plan : positions) {
            if (plan.equals(CAMP)
                    || !level.isEmptyBlock(plan)
                    || !level.getEntities(null, new AABB(plan)).isEmpty()
                    || !p.canInteractWithBlock(plan.below(), 0)
                    || !level.getBlockState(plan.below())
                            .isFaceSturdy(level, plan.below(), Direction.UP)) continue;
            var ray =
                    level.clip(
                            new ClipContext(
                                    p.getEyePosition(),
                                    Vec3.atBottomCenterOf(plan).add(0, -.01, 0),
                                    ClipContext.Block.OUTLINE,
                                    ClipContext.Fluid.NONE,
                                    p));
            if (ray.getType() != HitResult.Type.BLOCK
                    || !ray.getBlockPos().equals(plan.below())
                    || ray.getDirection() != Direction.UP) continue;
            int count = hands.count(item);
            hands.interact(plan.below(), item, Direction.UP);
            check(
                    level.getBlockState(plan).getBlock().asItem() == item
                            && hands.count(item) == count - 1,
                    "Station placement");
            mark("placed-" + item + "-" + plan.toShortString());
            return plan;
        }
        throw new IllegalStateException("No clear workstation site");
    }

    void mine(
            Block block,
            Item output,
            int target,
            Item tool,
            int low,
            int high,
            int count,
            int radius,
            String label) {
        steps.add(
                new BooleanSupplier() {
                    List<BlockPos> sites;
                    boolean seen, shown;

                    public boolean getAsBoolean() {
                        if (sites == null) {
                            sites =
                                    block == Blocks.STONE
                                            ? SupplySpot.stone(level, CAMP)
                                            : block == Blocks.AMETHYST_CLUSTER
                                                    ? List.of(GEM)
                                                    : SupplySurvey.find(
                                                            level, CAMP, block, low, high, count,
                                                            radius);
                            mark("start-" + label);
                        }
                        if (seen && !shown) {
                            shot = label;
                            shown = true;
                            return false;
                        }
                        boolean done = hands.harvest(sites, block, output, target, tool);
                        if (!seen && hands.aiming() == block) {
                            seen = true;
                            until = now + 16;
                        }
                        if (done) mark("done-" + label);
                        return done;
                    }
                });
    }

    void bench(Runnable work) {
        visit(table);
        action(
                () -> {
                    hands.interact(table, Items.AIR, Direction.SOUTH);
                    check(p.containerMenu instanceof CraftingMenu, "Table unavailable");
                    until = now + 8;
                });
        action(work);
        action(p::closeContainer);
    }

    void craft(Item item, int amount, Item... grid) {
        SupplyCraft.craft(p, item, amount, grid);
        System.out.println(
                "PATH_CRAFT tick="
                        + now
                        + " item="
                        + item
                        + " count="
                        + amount
                        + " total="
                        + hands.count(item));
    }

    void pick(Item tool, Item ore) {
        craft(tool, 1, ore, ore, ore, null, STICK, null, null, STICK, null);
    }

    void smelt(Item ore, Item result, int amount, String label) {
        visit(furnace);
        action(
                () -> {
                    hands.interact(furnace, Items.AIR, Direction.SOUTH);
                    check(p.containerMenu instanceof AbstractFurnaceMenu, "Furnace unavailable");
                    SupplyCraft.deposit(p, ore, amount, 0);
                    SupplyCraft.deposit(p, PLANK, (amount * 2 + 2) / 3, 1);
                    mark("start-" + label);
                });
        steps.add(
                () ->
                        p.containerMenu instanceof AbstractFurnaceMenu menu
                                && menu.getSlot(2).getItem().getCount() == amount);
        photo(label);
        action(
                () -> {
                    SupplyCraft.take(p, 2, result, amount);
                    p.closeContainer();
                    mark("done-" + label);
                });
    }

    String tick() {
        if (level.getGameTime() <= now) return null;
        now = level.getGameTime();
        check(
                p.isAlive() && p.gameMode.isSurvival() && now - start < 56000,
                "Journey failed at step " + index);
        if (now < until) return null;
        if (steps.isEmpty()) return "end";
        shot = null;
        if (steps.element().getAsBoolean()) {
            steps.remove();
            index++;
        }
        return shot;
    }
}
