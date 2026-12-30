package test.local.absfield;

import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.Homecoming;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cod;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Start Homecoming with the original staff, and use the original camp for a second profession. */
final class ForageRoute {
    private static final Item PICK = Items.IRON_PICKAXE;
    private static final Item STAFF = item("blossom_staff"), BLADE = item("meow_blade"), OPAL = item("dawn_opal");
    private final ServerPlayer player;
    private final ServerLevel level;
    private final SupplyGather hands;
    private final BlockPos camp, bench;
    private final ItemStack staff;
    private final UUID weapon;
    private final long start;
    private final Queue<BooleanSupplier> actions = new ArrayDeque<>();
    private long now, waitUntil;
    private String photo;

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", id)).orElseThrow();
    }

    ForageRoute(ServerPlayer player, BlockPos camp) {
        this.player = player;
        level = player.serverLevel();
        hands = new SupplyGather(player);
        this.camp = camp;
        bench = new BlockPos(Integer.getInteger("absmod.firstCamp.tx"), Integer.getInteger("absmod.firstCamp.ty"),
                Integer.getInteger("absmod.firstCamp.tz"));
        start = level.getGameTime();
        check(level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING)
                && level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT)
                && level.getBlockState(bench).is(Blocks.CRAFTING_TABLE) && hands.count(STAFF) == 1
                && player.getOffhandItem().isEmpty() && Homecoming.snapshot(player).stage() == 0,
                "Unexpected original camp or character");
        for (var item : List.of(BLADE, OPAL, Items.DIAMOND, Items.DIAMOND_SWORD, Items.REDSTONE,
                Items.COD, Items.PINK_DYE, Items.PINK_PETALS))
            check(hands.count(item) == 0, "Unexpected prior supply " + item);
        hands.select(STAFF);
        staff = player.getMainHandItem();
        var mark = staff.get(WeaponMastery.COMPONENT);
        check(mark != null && Homecoming.ready(player, staff) && mark.progress().rank() == 3
                && mark.progress().points() == 33 && mark.progress().kills() == 33, "Not the earned weapon");
        weapon = mark.id();
        System.out.println("CAMP_START id=" + weapon + " staffWear=" + staff.getDamageValue()
                + " tick=" + start + " hp=" + player.getHealth() + " seed=" + level.getSeed());
        var rest = new VillageRest(player, hands, camp);
        actions.add(() -> {
            boolean awake = rest.getAsBoolean();
            if (player.isSleeping() && player.getSleepTimer() == 30) photo = "15-village";
            return awake;
        });
        action(() -> {
            hands.select(STAFF);
            hands.travel(camp, Vec3.atCenterOf(bench));
            check(player.inventoryMenu == player.containerMenu && player.getMainHandItem() == staff, "Unexpected screen");
            swapOffhand();
            check(player.getOffhandItem() == staff, "Missing original in offhand");
            waitUntil = now + 16;
        });
        gather("opal", local("dawn_opal_ore"), local("deepslate_dawn_opal_ore"), OPAL, 1, -42, 56, 96, 6);
        action(() -> {
            var trip = Homecoming.snapshot(player);
            check(trip.stage() == 1 && trip.role() == Role.STAFF && trip.completions() == 0
                    && weapon.equals(trip.weapon()) && Homecoming.slot(player) == 40, "No genuine homecoming sample");
            System.out.println("CAMP_SAMPLE id=" + weapon + " role=" + trip.role() + " ticks=" + trip.elapsedTicks()
                    + " opal=" + hands.count(OPAL) + " slot=" + Homecoming.slot(player));
            waitUntil = now + 10;
        });
        screenshot("16-staff-sample");
        action(() -> {
            hands.select(Items.AIR);
            swapOffhand();
            check(player.getMainHandItem() == staff && player.getOffhandItem().isEmpty(), "Unexpected return swap");
        });
        gather("dust", Blocks.DEEPSLATE_REDSTONE_ORE, null, Items.REDSTONE, 1, -60, 0, 96, 4);
        gather("diamond", Blocks.DEEPSLATE_DIAMOND_ORE, null, Items.DIAMOND, 2, -60, 0, 160, 7);
        gather("shard", Blocks.AMETHYST_CLUSTER, null, Items.AMETHYST_SHARD, 4, -61, 50, 15, 12);
        gather("petals", Blocks.PINK_PETALS, null, Items.PINK_PETALS, 1, 55, 210, 24, 2);
        actions.add(new Fishing());
        action(() -> {
            hands.travel(camp, Vec3.atCenterOf(bench));
            waitUntil = now + 15;
        });
        action(() -> {
            hands.interact(bench, Items.AIR, Direction.SOUTH);
            check(player.containerMenu instanceof CraftingMenu, "Original crafting table unavailable");
            waitUntil = now + 9;
        });
        action(this::craftBlade);
        screenshot("18-made-blade");
        action(() -> {
            player.closeContainer();
            hands.select(BLADE);
            waitUntil = now + 26;
        });
        screenshot("19-two-weapons");
        action(this::finish);
    }

    private void swapOffhand() {
        player.inventoryMenu.clicked(45, player.getInventory().selected, ClickType.SWAP, player);
        player.inventoryMenu.broadcastChanges();
    }

    private static Block local(String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", id)).orElseThrow();
    }

    String tick() {
        if (level.getGameTime() <= now) return null;
        now = level.getGameTime();
        check(player.isAlive() && player.gameMode.isSurvival() && now - start < 6000, "Foraging failed");
        if (now < waitUntil) return null;
        if (actions.isEmpty()) return "end";
        photo = null;
        if (actions.element().getAsBoolean()) actions.remove();
        return photo;
    }

    private void action(Runnable work) { actions.add(() -> { work.run(); return true; }); }
    private void screenshot(String name) { action(() -> { photo = name; waitUntil = now + 6; }); }

    private void gather(String key, Block first, Block second, Item output, int total,
                        int low, int high, int count, int radius) {
        actions.add(new BooleanSupplier() {
            private Block goal = first;
            private List<BlockPos> sites;
            private boolean warned;

            @Override
            public boolean getAsBoolean() {
                if (sites == null) {
                    sites = SupplySurvey.find(level, camp, goal, low, high, count, radius);
                    if (second != null && SupplySpot.choose(player, goal, sites, true) == null) {
                        goal = second;
                        sites = SupplySurvey.find(level, camp, goal, low, high, count, radius);
                    }
                    System.out.println("CAMP_GATHER key=" + key + " block=" + goal + " before=" + hands.count(output));
                }
                boolean done = hands.harvest(sites, goal, output, total, goal == Blocks.PINK_PETALS ? Items.AIR : PICK);
                if (!warned && hands.aiming() == goal) {
                    warned = true;
                    waitUntil = now + 8;
                }
                return done;
            }
        });
    }

    /** Find a naturally spawned cod. Only the player's travel is shortened. */
    private final class Fishing implements BooleanSupplier {
        private BlockPos water;
        private Cod fish;
        private long killed;
        private Vec3 site;
        private long arrived;

        @Override
        public boolean getAsBoolean() {
            if (water == null) {
                var found = level.findClosestBiome3d(b -> b.is(Biomes.OCEAN) || b.is(Biomes.COLD_OCEAN)
                        || b.is(Biomes.LUKEWARM_OCEAN) || b.is(Biomes.DEEP_OCEAN), camp.atY(60), 6200, 16, level.getHeight());
                check(found != null, "No cod habitat found");
                var sea = found.getFirst().atY(level.getChunkSource().getGenerator().getSeaLevel() - 1);
                for (var candidate : BlockPos.spiralAround(sea, 20, Direction.EAST, Direction.SOUTH)) {
                    if (level.getBlockState(candidate).is(Blocks.WATER) && level.getBlockState(candidate.below(4)).is(Blocks.WATER)
                            && level.isEmptyBlock(candidate.above())) {
                        water = candidate.immutable();
                        break;
                    }
                }
                check(water != null, "No open sea in habitat");
                hands.select(PICK);
                surface();
                arrived = now;
                System.out.println("CAMP_OCEAN site=" + water.toShortString() + " tick=" + now);
                return false;
            }
            if (killed > 0) {
                if (hands.count(Items.COD) > 0) {
                    check(hands.count(Items.COD) == 1, "Unexpected cod quantity");
                    System.out.println("CAMP_CATCH mob=" + fish.getUUID() + " elapsed=" + (now - killed)
                            + " count=" + hands.count(Items.COD));
                    return true;
                }
                check(now - killed <= 70, "No fish drop");
                for (var entity : level.getEntitiesOfClass(ItemEntity.class, new AABB(site, site).inflate(5),
                        item -> item.isAlive() && item.getItem().is(Items.COD))) {
                    if (player.distanceToSqr(entity) > 2) swimTo(entity.position());
                    if (!entity.hasPickUpDelay() && player.distanceToSqr(entity) < 2) entity.playerTouch(player);
                }
                return false;
            }
            check(now - arrived <= 800, "No natural cod appeared");
            if (fish == null || !fish.isAlive() || !fish.isInWater()) {
                fish = level.getEntitiesOfClass(Cod.class, new AABB(water).inflate(74), c ->
                        c.isAlive() && c.isInWater() && !c.isNoAi() && c.getHealth() == c.getMaxHealth()
                                && c.getSpawnType() == MobSpawnType.NATURAL).stream()
                        .min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
                if (fish == null) {
                    surface();
                    return false;
                }
                System.out.println("CAMP_FISH mob=" + fish.getUUID() + " spawn=" + fish.getSpawnType()
                        + " ai=" + !fish.isNoAi() + " hp=" + fish.getHealth() + " max=" + fish.getMaxHealth());
                swimTo(fish.position());
                waitUntil = now + 8;
                return false;
            }
            if (player.getAirSupply() < 100) {
                fish = null;
                surface();
                return false;
            }
            player.lookAt(EntityAnchorArgument.Anchor.EYES, fish.getBoundingBox().getCenter());
            if (!player.hasLineOfSight(fish) || !player.canInteractWithEntity(fish, 0)) {
                swimTo(fish.position());
                waitUntil = now + 2;
                return false;
            }
            if (player.getAttackStrengthScale(.5F) < .999F) return false;
            check(player.getMainHandItem().is(PICK) && fish.getSpawnType() == MobSpawnType.NATURAL
                    && fish.getHealth() == fish.getMaxHealth() && !fish.isNoAi(), "Invalid fish");
            site = fish.position();
            double distance = player.distanceTo(fish);
            player.attack(fish);
            check(fish.isDeadOrDying(), "Missed real fish");
            killed = now;
            System.out.println("CAMP_STRIKE mob=" + fish.getUUID() + " tick=" + now + " dist=" + distance
                    + " tool=" + player.getMainHandItem().getItem() + " hp=" + fish.getHealth());
            photo = "17-ocean";
            return false;
        }

        private void surface() {
            hands.travel(water, Vec3.atCenterOf(water.north(4)));
            waitUntil = now + 14;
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

    private void craftBlade() {
        var gem = Items.AMETHYST_SHARD;
        SupplyCraft.craft(player, Items.PINK_DYE, 1, Items.PINK_PETALS, null, null, null, null, null, null, null, null);
        check(hands.count(Items.STICK) > 0, "Missing original stick");
        SupplyCraft.craft(player, Items.DIAMOND_SWORD, 1, null, Items.DIAMOND, null, null, Items.DIAMOND, null,
                null, Items.STICK, null);
        SupplyCraft.craft(player, BLADE, 1, Items.COD, gem, null, gem, Items.DIAMOND_SWORD, gem, null, gem, Items.PINK_DYE);
        check(hands.count(BLADE) == 1 && hands.count(Items.DIAMOND_SWORD) == 0
                && hands.count(Items.COD) == 0 && hands.count(Items.PINK_DYE) == 0, "Recipe payments");
        System.out.println("CAMP_CRAFT bench=" + bench.toShortString() + " heart=" + hands.count(item("resonance_heart"))
                + " shards=" + hands.count(gem) + " staff=" + hands.count(STAFF) + " blade=" + hands.count(BLADE));
        waitUntil = now + 12;
    }

    private void finish() {
        var trip = Homecoming.snapshot(player);
        check(trip.stage() == 1 && trip.role() == Role.STAFF && trip.completions() == 0
                && weapon.equals(trip.weapon()) && Homecoming.ready(player, staff) && Homecoming.slot(player) >= 0
                && player.getMainHandItem().is(BLADE) && !player.getMainHandItem().has(WeaponMastery.COMPONENT)
                && hands.count(OPAL) > 0 && hands.count(Items.REDSTONE) > 0 && hands.count(STAFF) == 1,
                "The two professions did not survive the trip");
        System.out.println("CAMP_END id=" + weapon + " stage=" + trip.stage() + " role=" + trip.role()
                + " elapsed=" + (now - start) + " hp=" + player.getHealth() + " level=" + player.experienceLevel
                + " dust=" + hands.count(Items.REDSTONE) + " opal=" + hands.count(OPAL));
    }
}
