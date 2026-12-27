package test.local.absfield;

import static test.local.absfield.GeodeChecks.*;

import com.abyssredemption.absmod.arena.CherryArena;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;

/** Real geode activations with controlled failed applications in an isolated integrated server. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class GeodeField {
    private static final String PREFIX = "survey.absmod.geode.";
    private final String world = System.getProperty("absmod.geodeField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.geodeReopen");
    private final List<Component> received = new ArrayList<>();
    private final List<String> earned = new ArrayList<>();
    private boolean launched, done;
    private long lock;
    private int age, step;
    private enum Probe { NONE, DENY_FIRST, DENY_SECOND, SWAP, REENTER }
    private Probe probe = Probe.NONE;
    private ItemStack displaced;

    public GeodeField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-geode-[0-9]+"), "invalid world");
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::tick);
        bus.addListener(this::intercept);
        bus.addListener((ClientChatReceivedEvent.System event) -> {
            if (event.getMessage().getContents() instanceof TranslatableContents t && t.getKey().startsWith(PREFIX))
                received.add(event.getMessage());
        });
        bus.addListener((AdvancementEvent.AdvancementEarnEvent event) -> {
            var id = event.getAdvancement().id();
            if (!(event.getEntity() instanceof ServerPlayer) || !id.getNamespace().equals("absmod")) return;
            for (var name : MILESTONES) if (id.getPath().equals("progression/survey/" + name)) {
                earned.add(name);
                System.out.println("GEODE_EARN " + name);
            }
        });
    }

    private void intercept(MobEffectEvent.Applicable event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || probe == Probe.NONE) return;
        var effect = event.getEffectInstance();
        if (effect.getDuration() != 3600 || event.getEffectSource() != player) return;
        boolean first = probe == Probe.DENY_FIRST || probe == Probe.REENTER;
        if (!effect.is(first ? MobEffects.NIGHT_VISION : MobEffects.DIG_SPEED)) return;
        var mode = probe;
        probe = Probe.NONE;
        if (!first) check(player.hasEffect(MobEffects.NIGHT_VISION), "second effect did not follow first");
        switch (mode) {
            case DENY_FIRST, DENY_SECOND -> event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            case SWAP -> {
                displaced = player.getOffhandItem();
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.GOLD_INGOT, 4));
            }
            case REENTER -> control(player);
            default -> throw new AssertionError(mode);
        }
        System.out.println("GEODE_PROBE " + mode);
    }

    private void open(Minecraft mc) {
        check(Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)) == reopen, "unexpected save");
        check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.testLocale")), "locale");
        launched = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(1280, 768);
        if (reopen) {
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("save missing"); });
            return;
        }
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(2012L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static boolean server(Minecraft mc, Predicate<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return server.submit(() -> action.test(server.getPlayerList().getPlayer(id))).join();
    }

    private static void run(Minecraft mc, Consumer<ServerPlayer> action) {
        server(mc, p -> { action.accept(p); return true; });
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done) return;
        try {
            if (!launched && mc.screen instanceof TitleScreen) open(mc);
            if (reopen && launched && mc.screen instanceof BackupConfirmScreen warning
                    && warning.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))) {
                for (var child : List.copyOf(warning.children()))
                    if (child instanceof Button button && button.getMessage().getString()
                            .equals(Component.translatable("selectWorld.backupJoinSkipButton").getString())) {
                        button.onPress();
                        return;
                    }
            }
            if (!launched || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.screen != null || mc.getOverlay() != null || mc.player.tickCount < 40) return;
            var server = mc.getSingleplayerServer();
            check(!server.isPublished() && server.getPlayerCount() == 1
                    && world.equals(server.getWorldData().getLevelName()), "wrong test world");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age < 1500, "timeout");
            if (age % 12 == 0 && (reopen ? resumed(mc) : initial(mc))) step++;
        } catch (Throwable error) {
            done = true;
            System.out.println("FIELD_FAIL geode step=" + step + " age=" + age + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    private void expect(Minecraft mc, String name, String key, String... nested) {
        check(received.size() == 1, "expected one response for " + name + ", got " + received);
        var message = received.removeFirst();
        var translated = (TranslatableContents)message.getContents();
        check(translated.getKey().equals(PREFIX + key), "unexpected " + name + ": " + translated);
        for (int i = 0; i < nested.length; ++i) {
            var value = translated.getArgs()[i];
            check(value instanceof Component c && c.getContents() instanceof TranslatableContents t
                    && t.getKey().equals(PREFIX + nested[i]), "wrong response detail " + name + "/" + i);
        }
        check(!message.getString().contains(".absmod."), "missing translation " + message);
        System.out.println("GEODE_MESSAGE " + name + " key=" + key + " text=" + message.getString());
        Screenshot.grab(mc.gameDirectory, "geode-" + name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static boolean click(Minecraft mc, boolean sneaking) {
        if (mc.player.isShiftKeyDown() != sneaking || !server(mc, p -> p.isShiftKeyDown() == sneaking)) return false;
        check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "use declined");
        return true;
    }

    private void failure(ServerPlayer player, Probe mode) {
        probe = mode;
        control(player);
        check(probe == Probe.NONE, "callback did not run");
        if (mode == Probe.SWAP) {
            check(displaced.getCount() == 3 && player.getOffhandItem().is(Items.GOLD_INGOT)
                    && player.getOffhandItem().getCount() == 4, "unrelated material charged");
            player.setItemInHand(InteractionHand.OFF_HAND, displaced);
        }
        absent(player);
        verify(player, mode.name(), 0, 0);
    }

    private boolean initial(Minecraft mc) throws Exception {
        switch (step) {
            case 0 -> run(mc, GeodeChecks::setup);
            case 1 -> { return click(mc, false); }
            case 2 -> {
                expect(mc, "empty", "status", "no", "no", "no", "ready");
                run(mc, p -> {
                    swap(p, 1);
                    check(!p.getOffhandItem().use(p.level(), p, InteractionHand.OFF_HAND)
                            .getResult().consumesAction(), "offhand geode");
                    swap(p, 1);
                    verify(p, "offhand", 0, 0);
                    swap(p, 4);
                    control(p);
                    swap(p, 4);
                    verify(p, "empty", 0, 0);
                });
            }
            case 3 -> {
                expect(mc, "empty-hand", "fuel");
                run(mc, p -> {
                    p.setGameMode(GameType.CREATIVE);
                    control(p);
                    p.setGameMode(GameType.SURVIVAL);
                    verify(p, "creative", 0, 0);
                    absent(p);
                });
            }
            case 4 -> {
                expect(mc, "creative", "mode");
                run(mc, p -> {
                    var block = HOME.south(2).above();
                    p.serverLevel().setBlockAndUpdate(block, Blocks.SMOOTH_QUARTZ.defaultBlockState());
                    control(p);
                    p.serverLevel().setBlockAndUpdate(block, Blocks.AIR.defaultBlockState());
                    verify(p, "block", 0, 0);
                });
            }
            case 5 -> {
                expect(mc, "block", "air");
                run(mc, p -> {
                    var prior = new MobEffectInstance(MobEffects.DIG_SPEED, 640, 2);
                    check(p.addEffect(prior), "stronger-effect control");
                    control(p);
                    check(!p.hasEffect(MobEffects.NIGHT_VISION) && p.getEffect(MobEffects.DIG_SPEED) == prior
                            && prior.getAmplifier() == 2 && prior.getDuration() == 640, "original effect replaced");
                    verify(p, "stronger", 0, 0);
                    p.removeEffect(MobEffects.DIG_SPEED);
                });
            }
            case 6 -> {
                expect(mc, "stronger", "active");
                run(mc, p -> failure(p, Probe.DENY_FIRST));
            }
            case 7 -> {
                expect(mc, "denied-first", "cancelled");
                run(mc, p -> failure(p, Probe.DENY_SECOND));
            }
            case 8 -> {
                expect(mc, "denied-second", "cancelled");
                run(mc, p -> failure(p, Probe.SWAP));
            }
            case 9 -> {
                expect(mc, "swap", "cancelled");
                run(mc, p -> probe = Probe.REENTER);
                mc.options.keyShift.setDown(true);
            }
            case 10 -> { return click(mc, true); }
            case 11 -> {
                expect(mc, "dawn", "success", "dawn");
                run(mc, p -> {
                    check(probe == Probe.NONE, "missing reentry");
                    applied(p, MobEffects.NIGHT_VISION, MobEffects.DIG_SPEED);
                    verify(p, "dawn", 1, 1);
                    lock = deadline(p);
                    swap(p, 2);
                });
                mc.player.getInventory().selected = 1;
            }
            case 12 -> { return click(mc, true); }
            case 13 -> {
                expect(mc, "cooldown", "wait");
                run(mc, p -> {
                    check(p.getInventory().selected == 1 && deadline(p) == lock && !p.hasEffect(MobEffects.FIRE_RESISTANCE)
                            && !p.hasEffect(MobEffects.WATER_BREATHING), "spare geode bypassed cooldown");
                    verify(p, "cooldown", 1, 1);
                });
                mc.options.keyShift.setDown(false);
            }
            case 14 -> { return click(mc, false); }
            case 15 -> {
                expect(mc, "waiting", "status", "yes", "no", "no", "wait");
                check(server(mc, p -> earned.equals(List.of("dawn")) && !ready(p)), "initial award or deadline");
                Files.writeString(mc.gameDirectory.toPath().resolve("geode-ready.txt"), Long.toString(lock));
            }
            case 16 -> pass(mc);
        }
        return true;
    }

    private boolean resumed(Minecraft mc) throws Exception {
        switch (step) {
            case 0 -> {
                lock = Long.parseLong(Files.readString(mc.gameDirectory.toPath().resolve("geode-ready.txt")));
                run(mc, p -> {
                    check(deadline(p) == lock && p.hasEffect(MobEffects.NIGHT_VISION)
                            && p.hasEffect(MobEffects.DIG_SPEED), "restart lost deadline or effects");
                    verify(p, "reload", 1, 1);
                });
            }
            case 1 -> { return server(mc, GeodeChecks::ready) && click(mc, false); }
            case 2 -> {
                expect(mc, "reloaded", "status", "yes", "no", "no", "ready");
                run(mc, p -> {
                    swap(p, 2);
                    int before = p.getEffect(MobEffects.NIGHT_VISION).getDuration();
                    control(p);
                    check(p.getEffect(MobEffects.NIGHT_VISION).getDuration() == before && deadline(p) == lock,
                            "duplicate payment or renewal");
                    swap(p, 2);
                    verify(p, "duplicate", 1, 1);
                });
            }
            case 3 -> {
                expect(mc, "duplicate", "active");
                run(mc, GeodeChecks::arena);
            }
            case 4 -> {
                if (mc.level.dimension() != CherryArena.DIMENSION) return false;
                run(mc, p -> {
                    control(p);
                    verify(p, "arena", 1, 1);
                });
            }
            case 5 -> {
                expect(mc, "arena", "arena");
                run(mc, GeodeChecks::home);
            }
            case 6 -> {
                if (mc.level.dimension() != Level.OVERWORLD) return false;
                run(mc, p -> p.setGameMode(GameType.ADVENTURE));
                mc.options.keyShift.setDown(true);
            }
            case 7 -> { return click(mc, true); }
            case 8 -> {
                expect(mc, "ember", "success", "ember");
                run(mc, p -> {
                    check(p.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "not in adventure");
                    applied(p, MobEffects.FIRE_RESISTANCE, MobEffects.WATER_BREATHING);
                    verify(p, "ember", 3, 2);
                    swap(p, 3);
                    p.setGameMode(GameType.SURVIVAL);
                });
            }
            case 9 -> { return server(mc, GeodeChecks::ready) && click(mc, true); }
            case 10 -> {
                expect(mc, "star", "success", "star");
                run(mc, p -> {
                    applied(p, MobEffects.SLOW_FALLING, MobEffects.JUMP);
                    verify(p, "star", 15, 3);
                });
                mc.options.keyShift.setDown(false);
            }
            case 11 -> { return click(mc, false); }
            case 12 -> {
                expect(mc, "all", "status", "yes", "yes", "yes", "wait");
                run(mc, p -> {
                    swap(p, 2);
                    check(p.removeEffect(MobEffects.NIGHT_VISION) && p.removeEffect(MobEffects.DIG_SPEED),
                            "test effect clearing");
                });
                mc.options.keyShift.setDown(true);
            }
            case 13 -> { return server(mc, GeodeChecks::ready) && click(mc, true); }
            case 14 -> {
                expect(mc, "repeat", "success", "dawn");
                run(mc, p -> {
                    applied(p, MobEffects.NIGHT_VISION, MobEffects.DIG_SPEED);
                    verify(p, "repeat", 15, 4);
                    check(earned.equals(List.of("ember", "star", "aurora")), "repeated or missing award " + earned);
                });
                mc.options.keyShift.setDown(false);
            }
            case 15 -> pass(mc);
        }
        return true;
    }

    private void pass(Minecraft mc) {
        done = true;
        System.out.println("FIELD_PASS geode=" + (reopen ? "reopen" : "initial") + " original=" + lock);
        mc.stop();
    }
}
