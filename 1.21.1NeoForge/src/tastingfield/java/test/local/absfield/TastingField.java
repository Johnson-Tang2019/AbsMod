package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;
import com.abyssredemption.absmod.block.HangingCherriesBlock;
import com.abyssredemption.absmod.garden.OrchardSeason;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import java.nio.file.Files;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Automated survival client restricted to one newly prepared private field directory. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class TastingField {
    private static final BlockPos FLOOR = new BlockPos(8, 63, 8);
    private static final BlockPos SOURCE = FLOOR.above(2).north(2).west();
    private static final BlockPos TARGET = FLOOR.above(2).north(2).east();
    private static final String[] GOALS = {"gather", "pair", "pick", "cordial", "tart", "spring"};
    private static final String[] CASES = {"control", "tart", "cordial", "stepped_out", "interrupted", "longer", "replay"};
    private final String name = System.getProperty("absmod.orchardTaste", "");
    private String picture;
    private int calls;
    private boolean started, stopped;
    private int round, age;
    private boolean touched;

    public TastingField() {
        check(name.matches("absmod-tasting-[0-9]{13}"), "Unexpected world");
        NeoForge.EVENT_BUS.addListener(this::frame);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    private void start(Minecraft mc) throws Exception {
        var directory = mc.gameDirectory.toPath().toRealPath();
        check(directory.endsWith("build/season48/tasting-test/" + name.substring(name.length() - 13))
                && Files.notExists(directory.resolve("saves").resolve(name)), "Expected a new folder");
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_RANDOMTICKING).set(0, null);
        mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL, false,
                Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(7048, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void tick(ClientTickEvent.Post event) {
        if (stopped) return;
        var mc = Minecraft.getInstance();
        try {
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected hidden client");
            if (!started && mc.screen instanceof TitleScreen) start(mc);
            if (!started || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.getOverlay() != null || round == 0 && (mc.player.tickCount < 45 || mc.screen != null)) return;
            var server = mc.getSingleplayerServer();
            check(!server.isPublished() && server.getPlayerCount() == 1 && name.equals(server.getWorldData().getLevelName())
                    && mc.screen == null && mc.getLanguageManager().getSelected().equals("zh_cn"), "Unexpected session");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age < 260, "Timeout");
            play(mc);
        } catch (Throwable problem) {
            stopped = true;
            System.out.println("TASTE_FAIL round=" + round + " age=" + age + " " + problem);
            problem.printStackTrace();
            mc.stop();
        }
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        server.submit(() -> action.accept(server.getPlayerList().getPlayer(owner))).join();
    }

    static void aim(Minecraft mc, Vec3 point) {
        var delta = point.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
    }

    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    private void frame(RenderFrameEvent.Post event) {
        if (picture == null || stopped) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() == null && mc.player != null) {
            Screenshot.grab(mc.gameDirectory, picture + ".png", mc.getMainRenderTarget(), ignored -> {});
            System.out.println("TASTE_PHOTO " + picture);
            picture = null;
        }
    }

    private static Block block(String key) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("absmod", key));
    }

    private static ItemStack meal(boolean tart, int count) {
        String key = tart ? "cherry_tart" : "dew_cherry_cordial";
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("absmod", key)), count);
    }

    private static void spring(ServerPlayer player, boolean enabled) {
        var level = player.serverLevel();
        level.setBlockAndUpdate(FLOOR, (enabled ? block("blossom_spring_stone") : Blocks.CHERRY_PLANKS).defaultBlockState());
        level.setBlockAndUpdate(FLOOR.above(), Blocks.WATER.defaultBlockState());
    }

    /** A bounded display garden around the same two test plots, away from personal saves. */
    private static void garden(ServerPlayer player) {
        var level = player.serverLevel();
        var leaves = Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        level.setDayTime(2400);
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) {
            var p = FLOOR.offset(x, 0, z);
            level.setBlockAndUpdate(p, Blocks.CHERRY_PLANKS.defaultBlockState());
            int distance = Math.max(Math.abs(x), Math.abs(z));
            if (distance == 0) continue;
            var tile = distance == 1 ? Blocks.CALCITE : distance == 5 ? Blocks.GRASS_BLOCK : Blocks.CHERRY_PLANKS;
            level.setBlockAndUpdate(p.above(), tile.defaultBlockState());
            if (distance == 5) level.setBlockAndUpdate(p.above(2), Blocks.PINK_PETALS.defaultBlockState());
        }
        for (int side : new int[]{-1, 1}) {
            var trunk = FLOOR.offset(3 * side, 2, -3);
            for (int y = 0; y < 4; y++) level.setBlockAndUpdate(trunk.above(y), Blocks.CHERRY_LOG.defaultBlockState());
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
                int d = dx * dx + dz * dz;
                if (d <= 10) level.setBlockAndUpdate(trunk.offset(dx, 4, dz), leaves);
                if (d <= 5) level.setBlockAndUpdate(trunk.offset(dx, 5, dz), leaves);
                if (d < 7 && d > 1 && (dx + dz + side) % 3 == 0)
                    level.setBlockAndUpdate(trunk.offset(dx, 3, dz), leaves);
            }
            level.setBlockAndUpdate(trunk.offset(0, 0, 2), Blocks.STRIPPED_CHERRY_LOG.defaultBlockState());
            level.setBlockAndUpdate(trunk.offset(0, 1, 2), Blocks.LANTERN.defaultBlockState());
            var arm = trunk.offset(-side, 1, 1);
            level.setBlockAndUpdate(arm, leaves);
            level.setBlockAndUpdate(arm.above(), leaves);
        }
        for (int x = -3; x <= 3; x++) {
            level.setBlockAndUpdate(FLOOR.offset(x, 2, -4), Blocks.CHERRY_FENCE.defaultBlockState());
            level.setBlockAndUpdate(FLOOR.offset(x, 3, -4), leaves);
            level.setBlockAndUpdate(FLOOR.offset(x, 4, -2), leaves);
        }
        for (var pos : new BlockPos[]{SOURCE.above(), TARGET.above()}) level.setBlockAndUpdate(pos, leaves);
    }

    private static void setup(ServerPlayer player, int round) {
        var level = player.serverLevel();
        var inv = player.getInventory();
        if (round == 0) {
            garden(player);
            player.connection.teleport(8.5, 64, 8.5, -5, 7);
            check(inv.getItem(0).isEmpty() && inv.getItem(1).isEmpty(), "Reserved slots busy");
            inv.setItem(0, new ItemStack(Items.BRUSH));
        }
        player.removeAllEffects();
        player.getFoodData().setFoodLevel(round == 1 ? 10 : 20);
        spring(player, round != 1 && round != 2);
        check(OrchardSeason.secondsLeft(player) == 0, "A serving leaked across rounds");
        if (round > 0 && round < 6) {
            var branch = block("hanging_cherries").defaultBlockState();
            level.setBlockAndUpdate(SOURCE, branch);
            level.setBlockAndUpdate(TARGET, branch.setValue(HangingCherriesBlock.AGE, 2));
        }
        if (round == 5) {
            player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 900, 1));
            player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 3600, 0));
        }
        if (round == 6) {
            check(inv.getItem(2).is(meal(false, 1).getItem()) && inv.getItem(2).getCount() == 1,
                    "Expected second bottle from stack");
        } else {
            if (!inv.getItem(2).isEmpty()) {
                check(inv.getItem(2).is(Items.GLASS_BOTTLE) && inv.getItem(17 + round).isEmpty(), "Meal slot occupied");
                inv.setItem(17 + round, inv.removeItemNoUpdate(2));
            }
            inv.setItem(2, meal(round == 1, round == 5 ? 2 : 1));
        }
        // A physical harvest may auto-fill the empty hand. Keep every pickup in the saved inventory.
        if (!inv.getItem(1).isEmpty()) {
            var fruit = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("absmod", "dew_cherries"));
            check((inv.getItem(1).is(fruit) || inv.getItem(1).is(Items.GLASS_BOTTLE))
                    && inv.getItem(25 + round).isEmpty(), "Reserved picking hand occupied");
            inv.setItem(25 + round, inv.removeItemNoUpdate(1));
        }
        player.inventoryMenu.broadcastFullState();
        System.out.println("TASTE_BEGIN " + CASES[round] + " bottles=" + inv.countItem(Items.GLASS_BOTTLE)
                + " brush=" + inv.getItem(0).getDamageValue());
    }

    private static void slot(Minecraft mc, int slot) {
        KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
    }

    private static void interact(Minecraft mc, BlockPos pos) {
        check(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(pos), "Wrong pick " + mc.hitResult);
        KeyMapping.click(mc.options.keyUse.getKey());
    }

    private static void checkTime(ServerPlayer player, int minimum) {
        int left = OrchardSeason.secondsLeft(player);
        check(left >= minimum && left <= 300, "Wrong timer " + left);
    }

    private static void verifyGoal(ServerPlayer player, int index, boolean expected) {
        long task = 0x56D0715C110000D3L + index;
        var team = ServerQuestFile.INSTANCE.getTeamData(player).orElseThrow();
        boolean goal = OrchardSeason.completed(player, GOALS[index]);
        boolean quest = team.getCompletedTime(task).isPresent();
        check(expected == goal && goal == quest, "Wrong " + GOALS[index] + " personal=" + goal + " FTB=" + quest);
    }

    private static int duration(ServerPlayer player, Holder<MobEffect> effect) {
        var current = player.getEffect(effect);
        return current == null ? 0 : current.getDuration();
    }

    private static void result(ServerPlayer player, int round) {
        var inv = player.getInventory();
        int bottles = inv.countItem(Items.GLASS_BOTTLE);
        int speed = duration(player, MobEffects.MOVEMENT_SPEED);
        int haste = duration(player, MobEffects.DIG_SPEED);
        int night = duration(player, MobEffects.NIGHT_VISION);
        int amp = haste == 0 ? -1 : player.getEffect(MobEffects.DIG_SPEED).getAmplifier();
        int brush = inv.getItem(0).getDamageValue();
        int left = OrchardSeason.secondsLeft(player);
        System.out.println("TASTE_RESULT " + CASES[round] + " speed=" + speed + " haste=" + haste
                + " amp=" + amp + " night=" + night + " bottles=" + bottles + " brush=" + brush + " left=" + left);
        check(left == 0 && !player.isUsingItem() && bottles == (round == 0 ? 1 : round)
                && brush == Math.min(round, 5), "Wrong kitchen ledger");
        for (int i = 0; i < GOALS.length; i++)
            verifyGoal(player, i, round >= switch (i) { case 3 -> 2; case 5 -> 4; default -> 1; });
        switch (round) {
            case 1 -> check(speed > 1690 && haste == 0 && night == 0, "Tart choice");
            case 2, 3 -> check(speed == 0 && haste > 1690 && amp == 0 && night == 0, "Dry cordial");
            case 4 -> check(speed == 0 && haste > 1690 && amp == 0 && night > 1690, "Hot spring");
            case 5 -> check(speed == 0 && haste > 0 && haste < 900 && amp == 1 && night > 3300, "Prior effects");
            default -> check(speed == 0 && haste == 0 && night == 0, "Unpaired meal");
        }
    }

    private void play(Minecraft mc) {
        var player = mc.player;
        var use = mc.options.keyUse;
        boolean harvest = round > 0 && round < 6;
        int startedAt = round == 4 ? 78 : 53;
        if (age == 1) {
            touched = false;
            server(mc, p -> setup(p, round));
        }
        if (harvest) {
            if (age == 7) slot(mc, 0);
            if (age == 10) aim(mc, SOURCE.getCenter());
            if (age == 14) {
                check(player.getMainHandItem().is(Items.BRUSH), "Missing brush");
                interact(mc, SOURCE);
            }
            if (age == 19) aim(mc, TARGET.getCenter());
            if (age == 23) interact(mc, TARGET);
            if (round == 4 && age == 28) picture = "third-cherry";
            if (age == 29) slot(mc, 1);
            if (age == 34) {
                check(player.getMainHandItem().isEmpty(), "Expected an empty picking hand");
                var state = mc.level.getBlockState(TARGET);
                check(state.getValue(HangingCherriesBlock.POLLINATED) && state.getValue(HangingCherriesBlock.AGE) == 3,
                        "Branch not ready");
                interact(mc, TARGET);
            }
            if (age == 44) server(mc, p -> checkTime(p, 298));
        }
        if (age == 46) {
            slot(mc, 2);
            player.setYRot(180);
            player.setXRot(round % 2 == 0 ? -4 : 3);
        }
        if (age == 53 || round == 4 && age == startedAt) {
            check(player.getMainHandItem().is(meal(round == 1, 1).getItem()), "Meal was not selected");
            use.setDown(true);
            KeyMapping.click(use.getKey());
            calls++;
        }
        if (round == 4 && age == 63) {
            check(player.isUsingItem(), "Expected an interruptible drink");
            use.setDown(false);
        }
        if (round == 4 && age == 72) {
            check(!player.isUsingItem(), "Use did not stop");
            server(mc, p -> {
                checkTime(p, 292);
                verifyGoal(p, 5, false);
            });
        }
        if (round == 3 && age == 63) server(mc, p -> spring(p, false));
        if (round == 3 && age == 75) server(mc, p -> spring(p, true));
        if (age == startedAt + 15) {
            check(player.isUsingItem(), "Expected a real use animation");
            picture = CASES[round] + "-using";
        }
        if (age >= startedAt && player.isUsingItem()) touched = true;
        if (age >= startedAt + 29 && touched && !player.isUsingItem()) use.setDown(false);
        if (age == startedAt + 38) use.setDown(false);
        if (age == startedAt + 49) {
            check(touched && !player.isUsingItem() && picture == null, "Missing use cycle");
            server(mc, p -> result(p, round));
            picture = CASES[round] + "-result";
        }
        if (age == startedAt + 57) {
            check(picture == null, "Pending photo");
            if (++round < CASES.length) {
                age = 0;
                return;
            }
            check(calls == 8, "Unexpected use calls");
            server(mc, p -> p.server.saveEverything(true, true, true));
            System.out.println("TASTE_PASS rounds=" + round + " uses=" + calls);
            stopped = true;
            mc.stop();
        }
    }
}
