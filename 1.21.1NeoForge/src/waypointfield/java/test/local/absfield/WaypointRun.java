package test.local.absfield;

import static test.local.absfield.WaypointField.check;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityTeleportEvent;

/** An assisted obstacle course. Only the disposable landing pads and inventory are staged. */
final class WaypointRun {
    private static final BlockPos HOME = new BlockPos(1000, 80, 1000);
    private static final BlockPos NEAR = HOME.east(16), LIMIT = HOME.east(80), FAR = LIMIT.east();
    private static final BlockPos NETHER = new BlockPos(504, 80, 504);
    private static final Item NEEDLE = item("rose_wayfinder"), SHUTTLE = item("star_tide_shuttle");
    private static final int FUEL = 2, UNIQUE = 3;
    private final ServerPlayer player;
    private final ServerLevel ground;
    private final boolean reopen;
    private int stage, index, gates;
    private long next, holdSince, loadDeadline, vetoAt;
    private boolean viewed, swapped, otherAccepted;
    private boolean altered;
    boolean held;

    private enum Trial { RELEASE, MOVE, COST, HURT, VETO, REDIRECT, RECHECK, SUCCESS }
    private Trial trial;

    WaypointRun(ServerPlayer player, boolean reopen) {
        this.player = player;
        ground = player.server.overworld();
        this.reopen = reopen;
        check(player.serverLevel() == ground && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL,
                "Wrong initial dimension or game mode");
        if (reopen) {
            // The client slider stops at five chunks. Limit only this disposable integrated server.
            player.server.getPlayerList().setSimulationDistance(2);
            loadDeadline = now() + 600;
        }
        NeoForge.EVENT_BUS.addListener(this::gate);
        System.out.println("WAYPOINT_OWNER " + player.getUUID());
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("absmod", name);
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow();
    }

    private boolean done(String key) {
        var goal = player.server.getAdvancements().get(id("progression/survey/" + key));
        check(goal != null, "Missing advancement " + key);
        return player.getAdvancements().getOrStartProgress(goal).isDone();
    }

    private net.minecraft.nbt.CompoundTag ledger() {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("absmod:waypoints");
    }

    private void marks(BlockPos overworld, BlockPos nether) {
        var stops = ledger().getCompound("stops");
        int expected = (overworld == null ? 0 : 1) + (nether == null ? 0 : 1);
        check(stops.size() == expected && done("mark") == (overworld != null), "Mark count or goal " + stops);
        if (overworld != null) check(stops.getLong("minecraft:overworld") == overworld.asLong(), "Wrong Overworld mark");
        if (nether != null) check(stops.getLong("minecraft:the_nether") == nether.asLong(), "Wrong Nether mark");
    }

    private void receipt(String key, int fuel, int intercepted, boolean returned) {
        var special = player.getInventory().getItem(UNIQUE);
        check(special.is(Items.ENDER_PEARL) && special.has(DataComponents.CUSTOM_NAME)
                && special.getCount() == 1 && player.getInventory().getItem(FUEL).getCount() == fuel,
                "Unexpected pearl payment for " + key);
        check(done("return") == returned && (ledger().getLong("shuttle_ready") > now()) == returned,
                "Wrong return goal or server cooldown for " + key);
        check(gates == intercepted && !player.isUsingItem(), "Gate count or held state for " + key);
        System.out.println("WAYPOINT_CASE " + key + " pearls=" + fuel + " event=" + gates + " returned=" + returned);
    }

    private void gate(EntityTeleportEvent event) {
        if (event.getEntity() != player || trial == null || event.getClass() != EntityTeleportEvent.class) return;
        check(event.getTargetX() == HOME.getX() + .5 && event.getTargetY() == HOME.getY()
                && event.getTargetZ() == HOME.getZ() + .5, "Unexpected trip");
        gates++;
        switch (trial) {
            case VETO -> {
                // The simulated region protection rejects exactly one request. A retry would go through.
                if (gates == 1) {
                    vetoAt = now();
                    event.setCanceled(true);
                }
            }
            case REDIRECT -> event.setTargetX(event.getTargetX() + 1);
            case RECHECK -> ground.setBlockAndUpdate(HOME.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
            case SUCCESS -> { }
            default -> throw new AssertionError("Interrupted trip reached a teleport event " + trial);
        }
    }

    private void equip(Item item) {
        check(player.getInventory().selected == 0 && !player.isUsingItem(), "Unexpected hand");
        player.getInventory().setItem(0, item.getDefaultInstance());
        player.inventoryMenu.broadcastChanges();
    }

    private void use(boolean sneak) {
        var item = player.getMainHandItem();
        check(!player.getCooldowns().isOnCooldown(item.getItem()) && !player.isUsingItem(),
                "Blocked by client-facing cooldown for " + item);
        player.setShiftKeyDown(sneak);
        player.gameMode.useItem(player, player.level(), item, InteractionHand.MAIN_HAND);
        player.setShiftKeyDown(false);
    }

    private long now() { return ground.getGameTime(); }

    private void waitFor(int ticks) {
        next = now() + ticks;
    }

    private void pad(ServerLevel level, BlockPos center) {
        level.getChunkAt(center);
        int extent = level.dimension() == Level.NETHER ? 6 : 3;
        for (var p : BlockPos.betweenClosed(center.offset(-extent, -1, -extent), center.offset(extent, 4, extent))) {
            var block = p.getY() < center.getY() ? p.equals(center.below()) ? Blocks.SEA_LANTERN : Blocks.CHERRY_PLANKS
                    : level.dimension() == Level.NETHER && (p.getY() == center.getY() + 4
                    || Math.abs(p.getX() - center.getX()) == extent || Math.abs(p.getZ() - center.getZ()) == extent)
                    ? Blocks.STONE : Blocks.AIR;
            level.setBlockAndUpdate(p.immutable(), block.defaultBlockState());
        }
    }

    private void station(ServerLevel level, BlockPos center) {
        level.getChunkAt(center);
        // Settle by gravity so a stationary client transmits the real landing to its integrated server.
        player.teleportTo(level, center.getX() + .5, center.getY() + .125, center.getZ() + .5, 90, -8);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    private void at(BlockPos expected) {
        check(player.position().distanceToSqr(Vec3.atBottomCenterOf(expected)) < 1.0E-6,
                "Expected " + expected + ", at " + player.position());
    }

    private boolean homeLoaded() {
        return ground.getChunkSource().getChunkNow(HOME.getX() >> 4, HOME.getZ() >> 4) != null;
    }

    String tick() {
        if (now() < next) return null;
        return reopen ? testReturn() : mark();
    }

    private String mark() {
        waitFor(18);
        switch (stage++) {
            case 0 -> {
                marks(null, null);
                var named = Items.ENDER_PEARL.getDefaultInstance();
                named.set(DataComponents.CUSTOM_NAME, Component.literal("Keep"));
                player.getInventory().setItem(FUEL, new ItemStack(Items.ENDER_PEARL, 3));
                player.getInventory().setItem(UNIQUE, named);
                equip(SHUTTLE);
                for (var p : new BlockPos[]{HOME, NEAR, LIMIT}) pad(ground, p);
                station(ground, NEAR);
                waitFor(55);
            }
            case 1 -> {
                at(NEAR);
                use(false);
                marks(null, null);
                receipt("NO_MARK", 3, 0, false);
                equip(NEEDLE);
            }
            case 2 -> {
                player.setGameMode(GameType.CREATIVE);
                use(true);
                marks(null, null);
                receipt("CREATIVE", 3, 0, false);
                player.setGameMode(GameType.SURVIVAL);
            }
            case 3 -> {
                player.setRemainingFireTicks(80);
                use(true);
                player.clearFire();
                marks(null, null);
                receipt("BURNING", 3, 0, false);
            }
            case 4 -> {
                use(true);
                marks(NEAR, null);
                receipt("FIRST", 3, 0, false);
            }
            case 5 -> {
                station(ground, HOME);
                player.setGameMode(GameType.ADVENTURE);
                waitFor(30);
            }
            case 6 -> {
                at(HOME);
                use(true);
                marks(HOME, null);
                receipt("REPLACE", 3, 0, false);
                player.setGameMode(GameType.SURVIVAL);
                waitFor(9);
            }
            case 7 -> { return "marked"; }
            case 8 -> {
                ServerLevel nether = player.server.getLevel(Level.NETHER);
                pad(nether, NETHER);
                station(nether, NETHER);
                waitFor(70);
            }
            case 9 -> {
                check(player.level().dimension() == Level.NETHER, "Not in Nether");
                at(NETHER);
                equip(SHUTTLE);
                use(false);
                receipt("NO_CROSSING", 3, 0, false);
                equip(NEEDLE);
            }
            case 10 -> {
                use(true);
                marks(HOME, NETHER);
                receipt("TWO_MARKS", 3, 0, false);
            }
            case 11 -> {
                station(ground, FAR);
                equip(SHUTTLE);
                waitFor(70);
            }
            case 12 -> {
                at(FAR);
                use(false);
                receipt("TOO_FAR", 3, 0, false);
                station(ground, LIMIT);
            }
            case 13 -> {
                at(LIMIT);
                marks(HOME, NETHER);
                System.out.println("WAYPOINT_PASS mark");
                return "end";
            }
            default -> throw new AssertionError("Unknown marking step");
        }
        return null;
    }

    private String testReturn() {
        waitFor(18);
        switch (stage) {
            case 0 -> {
                at(LIMIT);
                marks(HOME, NETHER);
                if (homeLoaded() && now() < loadDeadline) return null;
                check(!homeLoaded(), "Expected an unloaded marker five chunks away");
                check(player.getMainHandItem().is(SHUTTLE), "Lost shuttle");
                use(false);
                receipt("UNLOADED", 3, 0, false);
                check(!homeLoaded(), "Shuttle loaded its own destination");
                equip(NEEDLE);
            }
            case 1 -> {
                use(false);
                receipt("GUIDE", 3, 0, false);
                check(!homeLoaded(), "Guide loaded the destination");
                waitFor(5);
            }
            case 2 -> {
                check(!homeLoaded(), "Late load from guidance");
                stage++;
                return "guide";
            }
            case 3 -> {
                station(ground, NEAR);
                equip(SHUTTLE);
                waitFor(65);
            }
            case 4 -> {
                at(NEAR);
                check(homeLoaded(), "Approach did not load marker");
                player.getInventory().setItem(FUEL, ItemStack.EMPTY);
                use(false);
                receipt("NAMED", 0, 0, false);
                player.getInventory().setItem(FUEL, new ItemStack(Items.ENDER_PEARL, 3));
            }
            case 5 -> {
                ground.setBlockAndUpdate(HOME.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
                use(false);
                receipt("HOT", 3, 0, false);
                ground.setBlockAndUpdate(HOME.below(), Blocks.SEA_LANTERN.defaultBlockState());
            }
            case 6 -> {
                ground.setBlockAndUpdate(HOME.above(), Blocks.GLASS.defaultBlockState());
                use(false);
                receipt("HEAD", 3, 0, false);
                ground.setBlockAndUpdate(HOME.above(), Blocks.AIR.defaultBlockState());
            }
            case 7 -> {
                var border = ground.getWorldBorder();
                double x = border.getCenterX(), z = border.getCenterZ(), size = border.getSize();
                try {
                    border.setCenter(player.getX(), player.getZ());
                    border.setSize(24);
                    use(false);
                    receipt("BORDER", 3, 0, false);
                } finally {
                    border.setSize(size);
                    border.setCenter(x, z);
                }
            }
            case 8 -> {
                at(NEAR);
                trial = Trial.values()[index++];
                gates = 0;
                holdSince = now();
                altered = false;
                held = true;
                waitFor(1);
            }
            case 9 -> {
                check(now() - holdSince < 70, "Use input timed out for " + trial);
                waitFor(1);
                if (!player.isUsingItem()) return null;
                check(player.getUseItem().is(SHUTTLE), "Wrong active item");
                holdSince = now();
            }
            case 10 -> {
                long elapsed = now() - holdSince;
                check(elapsed < (trial == Trial.VETO ? 210 : 90), "Stuck channel " + trial);
                waitFor(1);
                if (!altered && elapsed >= 15) {
                    check(player.isUsingItem(), "Early cancellation " + trial);
                    altered = true;
                    switch (trial) {
                        case RELEASE -> held = false;
                        case MOVE -> player.connection.teleport(player.getX() + .125, player.getY(), player.getZ(), 90, -8);
                        case COST -> player.getInventory().setItem(FUEL, ItemStack.EMPTY);
                        case HURT -> check(player.hurt(player.damageSources().generic(), 2f), "No test damage");
                        case SUCCESS -> { return "holding"; }
                        default -> { }
                    }
                }
                if (trial == Trial.VETO && gates > 0) {
                    long since = now() - vetoAt;
                    check(held && gates == 1 && !done("return"), "Unexpected retry after denial");
                    at(NEAR);
                    if (!viewed && since >= 8) {
                        viewed = true;
                        return "veto";
                    }
                    // Stay held beyond a complete second warmup. Then switch away and back without releasing.
                    if (since < 76) return null;
                    check(!player.isUsingItem(), "Second shuttle channel while still held");
                    if (!swapped) {
                        equip(NEEDLE);
                        swapped = true;
                        return null;
                    }
                    if (!otherAccepted) {
                        if (!player.getCooldowns().isOnCooldown(NEEDLE)) return null;
                        equip(SHUTTLE);
                        otherAccepted = true;
                        return null;
                    }
                    if (since < 104) return null;
                    System.out.println("WAYPOINT_HELD ticks=" + since + " requests=" + gates + " other=true");
                }
                if (player.isUsingItem()) return null;
                check(altered, "Lost use before the staged interruption for " + trial);
                held = false;
                boolean full = trial.ordinal() >= Trial.VETO.ordinal();
                boolean returned = trial == Trial.SUCCESS;
                check(full ? elapsed >= 55 : elapsed < 50, "Unexpected duration " + trial + " " + elapsed);
                if (trial == Trial.MOVE) {
                    check(player.distanceToSqr(Vec3.atBottomCenterOf(NEAR)) < 1, "Left after movement");
                    station(ground, NEAR);
                } else at(returned ? HOME : NEAR);
                receipt(trial.name(), returned ? 2 : trial == Trial.COST ? 0 : 3, full ? 1 : 0, returned);
                marks(HOME, NETHER);
                if (trial == Trial.COST) player.getInventory().setItem(FUEL, new ItemStack(Items.ENDER_PEARL, 3));
                if (trial == Trial.RECHECK) ground.setBlockAndUpdate(HOME.below(), Blocks.SEA_LANTERN.defaultBlockState());
                waitFor(9);
            }
            case 11 -> {
                var completed = trial;
                trial = null;
                if (completed == Trial.HURT) {
                    use(false);
                    receipt("COMBAT", 3, 0, false);
                    waitFor(305);
                }
                if (completed == Trial.SUCCESS) {
                    check(player.getCooldowns().isOnCooldown(SHUTTLE), "Missing client cooldown");
                    stage++;
                    return "returned";
                }
                stage = 8;
                return null;
            }
            case 12 -> {
                // Simulate the item cooldown being lost on reconnect. The player's saved timer must remain authoritative.
                gates = 0;
                player.getCooldowns().removeCooldown(SHUTTLE);
                equip(SHUTTLE);
                station(ground, NEAR);
                waitFor(25);
            }
            case 13 -> {
                use(false);
                at(NEAR);
                receipt("SAVED_LOCK", 2, 0, true);
                long remaining = ledger().getLong("shuttle_ready") - now();
                check(remaining > 1050 && remaining < 1200, "Unexpected cooldown " + remaining);
            }
            case 14 -> {
                marks(HOME, NETHER);
                at(NEAR);
                System.out.println("WAYPOINT_PASS return");
                return "end";
            }
            default -> throw new AssertionError("Unknown return step");
        }
        stage++;
        return null;
    }
}
