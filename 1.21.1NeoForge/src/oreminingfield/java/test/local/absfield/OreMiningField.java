package test.local.absfield;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** An unpublished singleplayer copy of a completed survey. Provide tools and four placement controls. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class OreMiningField {
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final List<Material> TYPES = List.of(
            new Material("dawn_opal_ore", "dawn_opal", Level.OVERWORLD, "opal", Items.IRON_PICKAXE, Items.STONE_PICKAXE),
            new Material("deepslate_dawn_opal_ore", "dawn_opal", Level.OVERWORLD, "opal", Items.IRON_PICKAXE, Items.STONE_PICKAXE),
            new Material("ember_silver_ore", "raw_ember_silver", Level.NETHER, "silver", Items.IRON_PICKAXE, Items.STONE_PICKAXE),
            new Material("star_tide_ore", "star_tide_crystal", Level.END, "tide", Items.DIAMOND_PICKAXE, Items.IRON_PICKAXE),
            new Material("cherry_ore", "cherry_crystal", Level.OVERWORLD, "", Items.STONE_PICKAXE, Items.WOODEN_PICKAXE),
            new Material("rose_gold_ore", "raw_rose_gold", Level.OVERWORLD, "", Items.IRON_PICKAXE, Items.STONE_PICKAXE));
    private record Material(String ore, String drop, ResourceKey<Level> dimension, String goal, Item tool, Item weak) {}
    private enum Step {
        WRONG, PLACED_SILK, PLACED_PLAIN, SILK, PLACED_FORTUNE, PLAIN, FORTUNE;

        boolean placed() { return name().startsWith("PLACED_"); }
        boolean silk() { return this == SILK || this == PLACED_SILK; }
        boolean fortune() { return this == FORTUNE || this == PLACED_FORTUNE; }
    }
    private record Job(Material material, Step step) {}
    record Spot(ServerLevel level, BlockPos at, Direction side) {}
    private final OreLanternProbe lantern = Boolean.getBoolean("absmod.oreLantern") ? new OreLanternProbe() : null;
    private final ArrayDeque<Job> jobs = new ArrayDeque<>();
    private final StringBuilder ledger = new StringBuilder(
            "ore\tstep\tdimension\tx\ty\tz\tplayer\ttool\tnatural\tgoal_before\tgoal_after\titem\tgained\tticks\n");
    private final List<String[]> samples = new ArrayList<>();
    private ServerPlayer active;
    private final String world = System.getProperty("absmod.oreMining", "");
    private boolean opened, backup, done;
    private int settle;
    private Job job;
    private Spot spot;
    private int stage, next, duration, beforeOre, beforeDrop, stanceDeadline;
    private Vec3 expectedFeet;
    private int recenterAt, recenters;
    private boolean priorGoal;
    private String photo;
    private Direction hit;

    public OreMiningField() {
        check(world.matches("absmod-ores-[0-9]{13}"), "Not an ore survey");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean ok, String cause) {
        if (!ok) throw new AssertionError(cause);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("absmod", name);
    }

    private static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow();
    }

    private static boolean goal(ServerPlayer player, String name) {
        if (name.isEmpty()) return false;
        var goal = player.server.getAdvancements().get(id("progression/survey/" + name));
        check(goal != null, "Missing goal " + name);
        return player.getAdvancements().getOrStartProgress(goal).isDone();
    }

    private static boolean rock(BlockState state) {
        return state.isAir() || state.is(BlockTags.STONE_ORE_REPLACEABLES)
                || state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES) || state.is(Blocks.NETHERRACK) || state.is(Blocks.END_STONE);
    }

    private static boolean safe(ServerLevel level, BlockPos pos) {
        for (var side : Direction.values()) {
            var state = level.getBlockState(pos.relative(side));
            if (!state.getFluidState().isEmpty() || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.FIRE)
                    || side == Direction.UP && state.getBlock() instanceof FallingBlock) return false;
        }
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    private static boolean corridor(ServerLevel level, BlockPos target, Direction side) {
        if (!safe(level, target)) return false;
        for (int n = 1; n <= 4; n++) {
            var p = target.relative(side, n);
            if (!safe(level, p) || !rock(level.getBlockState(p)) || !rock(level.getBlockState(p.above()))
                    || level.getBlockState(p.above(2)).getBlock() instanceof FallingBlock
                    || !level.getFluidState(p.above(2)).isEmpty()) return false;
            for (var offset : Direction.Plane.HORIZONTAL) {
                if (!level.getFluidState(p.above().relative(offset)).isEmpty()) return false;
            }
        }
        return rock(level.getBlockState(target.relative(side, 3).above(2)));
    }

    private Spot choose(MinecraftServer server, Material m) {
        var level = server.getLevel(m.dimension());
        var block = BuiltInRegistries.BLOCK.getOptional(id(m.ore())).orElseThrow();
        for (var row : samples) {
            if (!row[4].equals(m.ore()) || !row[0].equals(m.dimension().location().getPath())) continue;
            var target = new BlockPos(Integer.parseInt(row[1]), Integer.parseInt(row[2]), Integer.parseInt(row[3]));
            level.getChunkAt(target);
            var state = level.getBlockState(target);
            if (!state.is(block)) continue;
            for (var side : Direction.Plane.HORIZONTAL) {
                if (!corridor(level, target, side)) continue;
                if (lantern != null && !OreLanternProbe.dark(level, target, side)) continue;
                // Clear ordinary host rock only on this copy. Leave the ore, supporting floor and all other ore intact.
                for (int n = 1; n <= 4; n++) {
                    var pos = target.relative(side, n);
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                    level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
                }
                if (lantern == null) {
                    level.setBlockAndUpdate(target.relative(side, 3).above(2), Blocks.SEA_LANTERN.defaultBlockState());
                }
                check(level.getBlockState(target).equals(state), "Target changed during access preparation");
                return new Spot(level, target, side);
            }
        }
        throw new AssertionError("No safe remaining sample " + m.ore());
    }

    static void stand(ServerPlayer player, Spot spot, int distance) {
        var feet = Vec3.atBottomCenterOf(spot.at().relative(spot.side(), distance));
        var look = Vec3.atCenterOf(spot.at()).subtract(feet.add(0, 1.62, 0));
        var yaw = (float)Math.toDegrees(Math.atan2(-look.x, look.z));
        var pitch = (float)Math.toDegrees(Math.atan2(-look.y, look.horizontalDistance()));
        // An exact floor teleport can leave the server's on-ground bit false for a stationary player.
        // Let the actual client settle under gravity and acknowledge its grounded position.
        player.teleportTo(spot.level(), feet.x, feet.y + .125, feet.z, Set.of(), yaw, pitch);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
    }

    private void place(ServerPlayer source, Material m) {
        check(spot.level().getBlockState(spot.at()).isAir(), "Unexpected placement site");
        var inv = source.getInventory();
        var stack = inv.items.stream().filter(s -> s.is(item(m.ore()))).findFirst().orElseThrow();
        int count = inv.countItem(item(m.ore()));
        source.setItemInHand(MAIN, stack.split(1));
        source.inventoryMenu.broadcastFullState();
        var floor = spot.at().below();
        var use = new BlockHitResult(Vec3.atBottomCenterOf(spot.at()), Direction.UP, floor, false);
        check(source.canInteractWithBlock(floor, 0) && source.gameMode.useItemOn(
                source, spot.level(), source.getMainHandItem(), MAIN, use).consumesAction()
                && inv.countItem(item(m.ore())) == count - 1, "Place mined stack");
    }

    private void setup(MinecraftServer server) {
        job = jobs.removeFirst();
        var m = job.material();
        var step = job.step();
        if (step.placed()) {
            // One specimen per new variant before a successful natural harvest, then only actual silk drops.
            if (step == Step.PLACED_SILK) {
                check(active.getInventory().add(new ItemStack(item(m.ore()))), "Control stack");
            }
            place(active, m);
        } else spot = choose(server, m);
        expectedFeet = Vec3.atBottomCenterOf(spot.at().relative(spot.side(), 2));
        stand(active, spot, 2);
        var tool = new ItemStack(step == Step.WRONG ? m.weak() : m.tool());
        var enchantments = server.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        if (step.silk()) tool.enchant(enchantments.getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        if (step.fortune()) tool.enchant(enchantments.getHolderOrThrow(Enchantments.FORTUNE), 3);
        active.setItemInHand(MAIN, tool);
        active.inventoryMenu.broadcastFullState();
        beforeOre = active.getInventory().countItem(item(m.ore()));
        beforeDrop = active.getInventory().countItem(item(m.drop()));
        priorGoal = goal(active, m.goal());
        photo = switch (step) {
            case SILK -> "natural-" + m.ore();
            case PLACED_PLAIN -> "placed-" + m.ore();
            default -> null;
        };
    }

    private void start(int tick) {
        var m = job.material();
        var step = job.step();
        var level = spot.level();
        var pos = spot.at();
        var state = level.getBlockState(pos);
        var property = state.getBlock().getStateDefinition().getProperty("natural");
        check(state.getBlock().asItem() == item(m.ore()), "Wrong block " + state);
        check(m.goal().isEmpty() ? property == null : property != null
                && Boolean.valueOf(!step.placed()).equals(state.getValues().get(property)), "Marker " + state);
        var ray = level.clip(new ClipContext(active.getEyePosition(), Vec3.atCenterOf(pos), ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, active));
        check(ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(pos)
                && active.canInteractWithBlock(pos, 0), "Face not reachable " + pos);
        check(active.hasCorrectToolForDrops(state, level, pos) == (step != Step.WRONG), "Harvest tier " + job);
        check(level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).isEmpty(), "Old drops");
        float speed = state.getDestroyProgress(active, level, pos);
        check(speed > 0 && Float.isFinite(speed) && active.onGround(),
                "Invalid mining speed=" + speed + " onGround=" + active.onGround() + " target=" + state);
        duration = Math.max(1, (int)Math.ceil(1.0 / speed));
        hit = ray.getDirection();
        active.gameMode.handleBlockBreakAction(pos, Action.START_DESTROY_BLOCK, hit, level.getMaxBuildHeight(), 0);
        next = tick + duration;
    }

    private void end() {
        var level = spot.level();
        var pos = spot.at();
        if (!level.getBlockState(pos).isAir()) {
            active.gameMode.handleBlockBreakAction(pos, Action.STOP_DESTROY_BLOCK, hit, level.getMaxBuildHeight(), 0);
        }
        check(level.getBlockState(pos).isAir(), "Break rejected " + job);
        check(active.getMainHandItem().getDamageValue() == 1, "Unexpected tool wear");
    }

    private void collect() {
        var m = job.material();
        var step = job.step();
        var level = spot.level();
        var pos = spot.at();
        var expected = item(step.silk() ? m.ore() : m.drop());
        for (var drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2))) {
            check(drop.getItem().is(expected) && active.distanceToSqr(drop) < 16 && !drop.hasPickUpDelay(), "Unexpected drop");
            drop.playerTouch(active);
        }
        check(level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2)).isEmpty(), "Loose items");
        int ore = active.getInventory().countItem(item(m.ore())) - beforeOre;
        int raw = active.getInventory().countItem(item(m.drop())) - beforeDrop;
        check(ore == (step.silk() ? 1 : 0), "Silk drop " + ore);
        if (step.fortune()) check(raw >= 1 && raw <= 4, "Fortune drop " + raw);
        else check(raw == (step.silk() || step == Step.WRONG ? 0 : 1), "Drop " + raw);
        boolean after = goal(active, m.goal());
        check(after == (priorGoal || !m.goal().isEmpty() && !step.placed() && step != Step.WRONG), "Mining goal");
        if (step == Step.PLACED_PLAIN || step == Step.PLACED_SILK || step == Step.WRONG)
            check(!after, "Premature natural goal");
        String item = raw + ore == 0 ? "-" : BuiltInRegistries.ITEM.getKey(expected).toString();
        ledger.append(m.ore()).append('\t').append(step).append('\t').append(level.dimension().location().getPath())
                .append('\t').append(pos.getX()).append('\t').append(pos.getY()).append('\t').append(pos.getZ())
                .append('\t').append(active.getScoreboardName()).append('\t')
                .append(BuiltInRegistries.ITEM.getKey(active.getMainHandItem().getItem())).append('\t')
                .append(m.goal().isEmpty() ? "-" : Boolean.toString(!step.placed())).append('\t')
                .append(priorGoal).append('\t').append(after).append('\t').append(item)
                .append('\t').append(ore + raw).append('\t').append(duration).append('\n');
        System.out.println("MINING_BREAK " + m.ore() + " " + step + " drop=" + item + " count=" + (ore + raw)
                + " progress=" + priorGoal + "->" + after);
    }

    private String progress(MinecraftServer server) throws Exception {
        int tick = server.getTickCount();
        if (tick < next) return null;
        if (stage > 0) check(active.isAlive() && active.gameMode.isSurvival()
                && server.getPlayerList().getPlayer(active.getUUID()) == active, "Survival session lost");
        switch (stage) {
            case 0 -> {
                active = server.getPlayerList().getPlayers().getFirst();
                var lines = Files.readAllLines(Path.of("samples.tsv"));
                for (String line : lines.subList(1, lines.size())) samples.add(line.split("\t"));
                check(active.getInventory().isEmpty() && active.gameMode.isSurvival(), "Player must be new");
                // Both opal variants share a personal goal. Finish every negative control before any positive test.
                for (var m : TYPES) {
                    check(!goal(active, m.goal()), "Pre-existing ore progress");
                    jobs.add(new Job(m, Step.WRONG));
                    if (!m.goal().isEmpty()) {
                        jobs.add(new Job(m, Step.PLACED_SILK));
                        jobs.add(new Job(m, Step.PLACED_PLAIN));
                    }
                }
                for (var m : TYPES) {
                    if (m.goal().isEmpty()) {
                        jobs.add(new Job(m, Step.PLAIN));
                    } else {
                        for (var step : List.of(Step.SILK, Step.PLACED_FORTUNE, Step.PLAIN, Step.FORTUNE))
                            jobs.add(new Job(m, step));
                    }
                }
                System.out.println("MINING_READY cases=" + jobs.size() + " seed=" + server.overworld().getSeed());
                stage++;
            }
            case 1 -> {
                setup(server);
                stanceDeadline = tick + 180;
                recenterAt = tick + 40;
                recenters = 0;
                next = tick + (photo == null ? 15 : 40);
                stage++;
            }
            case 2 -> {
                if (active.level() != spot.level() || !active.onGround() || active.distanceToSqr(expectedFeet) > 1.0E-5) {
                    check(tick < stanceDeadline, "No acknowledged landing at " + expectedFeet
                            + " observed=" + active.position() + " onGround=" + active.onGround()
                            + " dimension=" + active.level().dimension().location() + " target=" + spot.at());
                    // A fresh passage can arrive on the client after the teleport. Re-aim only after
                    // a short sideways displacement on solid ground, never relax the final feet check.
                    if (active.level() == spot.level() && active.onGround() && tick >= recenterAt
                            && recenters < 2 && active.distanceToSqr(expectedFeet) < 1.0
                            && Math.abs(active.getY() - expectedFeet.y) < .001) {
                        var foot = BlockPos.containing(expectedFeet);
                        check(spot.level().isEmptyBlock(foot) && spot.level().isEmptyBlock(foot.above()),
                                "Obstructed survey camera at " + foot);
                        System.out.println("MINING_RECENTER from=" + active.position() + " to=" + expectedFeet);
                        stand(active, spot, 2);
                        recenterAt = tick + 40;
                        recenters++;
                        next = tick + 15;
                    } else {
                        next = tick + 1;
                    }
                    return null;
                }
                if (photo != null) {
                    String key = photo;
                    photo = null;
                    next = tick + 5;
                    return key;
                }
                start(tick);
                stage++;
            }
            case 3 -> {
                end();
                next = tick + 16;
                stage++;
            }
            case 4 -> {
                collect();
                if (jobs.isEmpty()) {
                    Files.writeString(Path.of("mining.tsv"), ledger);
                    System.out.println("MINING_PASS players=1 naturalGoals=3 preHarvestGoals=0");
                    stage++;
                    return "end";
                }
                stage = 1;
            }
        }
        return null;
    }

    private void capture(Minecraft mc, String key) {
        check(mc.hitResult instanceof BlockHitResult focus && focus.getBlockPos().equals(spot.at()),
                "Unexpected camera " + mc.hitResult + " wanted " + spot.at());
        var state = mc.level.getBlockState(spot.at());
        check(state.getBlock().asItem() == item(job.material().ore()), "Client ore mismatch " + state);
        var property = state.getBlock().getStateDefinition().getProperty("natural");
        check(property != null && Boolean.valueOf(!job.step().placed()).equals(state.getValues().get(property)),
                "Unexpected client marker " + state);
        Screenshot.grab(mc.gameDirectory, key + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("MINING_VIEW " + key + " " + state);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toAbsolutePath().normalize();
            var copy = folder.resolve("saves").resolve(world);
            if (!opened && mc.screen instanceof TitleScreen) {
                boolean renderer = !System.getProperty("absfield.pack", "none").equals("none");
                String root = renderer ? "forge18/ore-lantern" : "season20/mining";
                check((!renderer || lantern != null) && folder.toRealPath().equals(folder)
                        && folder.getFileName().toString().matches("[0-9]{13}") && folder.getParent().endsWith(root)
                        && Files.isRegularFile(folder.resolve("origin.json")) && Files.isRegularFile(folder.resolve("samples.tsv"))
                        && copy.toRealPath().equals(copy), "Only an isolated survey copy is allowed");
                opened = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.getWindow().setWindowed(1320, 816);
                mc.createWorldOpenFlows().openWorld(world, () -> { throw new IllegalStateException("Cannot open copy"); });
                return;
            }
            if (opened && !backup && mc.screen instanceof BackupConfirmScreen dialog) {
                String label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                var button = dialog.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> label.equals(b.getMessage().getString())).findFirst().orElseThrow();
                backup = true;
                button.onPress();
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 50) return;
            check(!game.isPublished() && game.getPlayerCount() == 1
                    && game.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(copy), "Singleplayer only");
            if (mc.screen != null) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            if (settle > 0) {
                if (--settle == 0) {
                    done = true;
                    System.out.println("MINING_CLOSED");
                    mc.stop();
                }
                return;
            }
            if (lantern != null && lantern.active()) {
                lantern.tick(mc, game, active, name -> capture(mc, name));
                return;
            }
            String key = game.submit(() -> {
                try {
                    return progress(game);
                } catch (Exception error) {
                    throw new IllegalStateException(error);
                }
            }).join();
            if ("end".equals(key)) {
                if (lantern != null) lantern.finish();
                settle = 40;
            } else if (key != null) {
                if (lantern == null) capture(mc, key);
                else lantern.begin(key, spot);
            }
        } catch (Throwable ex) {
            done = true;
            System.out.println("MINING_FAIL stage=" + stage + " job=" + job + " " + ex);
            ex.printStackTrace();
            mc.stop();
        }
    }
}
