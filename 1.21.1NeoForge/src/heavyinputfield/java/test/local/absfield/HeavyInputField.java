package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;
import static test.local.absfield.InputBindings.*;
import static test.local.absfield.InputBindings.Layout.*;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.item.Petalweaver;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Automated input to one integrated client, restricted to a fresh directory created by heavy_input.py. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class HeavyInputField {
    private enum Action {
        TAP, HOLD, SWAP, INVENTORY, RELOAD, ATTACK, REPEAT, IN_MENU, CTRL, SHIFT, BLOCK, CHANGE,
        QUICK_SWAP, QUICK_MENU, RELEASE_CTRL, RELEASE_SHIFT
    }
    private record Trial(String name, int slot, Layout layout, int code, Action action, boolean ready) {}
    private final ArrayDeque<Trial> trials = new ArrayDeque<>();
    private final String world = System.getProperty("absmod.inputField", "");
    private final boolean guns = Boolean.getBoolean("absmod.inputGuns");
    private final boolean reopen = Boolean.getBoolean("absmod.inputReopen");
    private final boolean modifiers = Boolean.getBoolean("absmod.inputModifiers");
    private final boolean baseline = Boolean.getBoolean("absmod.inputBaseline");
    public static volatile int heldModifier;
    private static volatile String scene = "startup";
    private static volatile int frame;
    private boolean launched, confirmed, done;
    private InputTrace log;
    private InputBindings keys;
    private Trial trial;
    private Layout layout;
    private int delay, screenTicks, overlays;
    private String photo;
    private long generation;
    private CompletableFuture<Void> reload;
    private Mob target;
    private int targetId;
    private ServerPlayer owner;

    public HeavyInputField() {
        check(world.matches("absmod-heavy-input-[0-9]{13}"), "Expected a numeric test session");
        check(ModList.get().isLoaded("tacz") == guns && ModList.get().isLoaded("curios"), "Dependency mismatch");
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, this::tick);
        bus.addListener(this::capture);
        bus.addListener(this::damage);
        schedule();
    }

    private void schedule() {
        if (modifiers) {
            check(!reopen && guns, "Unexpected modifier profile");
            add("default-ctrl-dark", 0, DEFAULT, G, Action.CTRL, true);
            add("held-to-dark-blade", 1, DEFAULT, G, Action.CHANGE, false);
            add("block-target", 0, DEFAULT, G, Action.BLOCK, true);
            add("stock-ak47", 4, DEFAULT, G, Action.TAP, false);
            if (!baseline) {
                add("pending-swap", 0, DEFAULT, G, Action.QUICK_SWAP, true);
                add("pending-inventory", 0, DEFAULT, G, Action.QUICK_MENU, true);
            }
            add("held-to-firearm", 0, DEFAULT, G, Action.CHANGE, true);
            add("default-shift-dark", 0, DEFAULT, G, Action.SHIFT, true);
            if (!baseline) {
                add("shift-lift-dark", 0, DEFAULT, G, Action.RELEASE_SHIFT, true);
                add("unbound-fire", 1, NO_FIRE, G, Action.TAP, false);
                add("ctrl-lift-gun", 1, CTRL_GUN, G, Action.RELEASE_CTRL, false);
                add("ctrl-lift-dark", 0, CTRL_HEAVY, G, Action.RELEASE_CTRL, true);
            }
            add("ctrl-single-menu", 0, CTRL_HEAVY, G, Action.TAP, false);
            add("ctrl-single-dark", 0, CTRL_HEAVY, G, Action.CTRL, true);
            add("ctrl-all-wrong", 0, CTRL_ALL, G, Action.TAP, true);
            add("ctrl-all-gun", 1, CTRL_ALL, G, Action.CTRL, false);
            add("ctrl-all-menu", 3, CTRL_ALL, G, Action.CTRL, false);
            add("ctrl-all-dark", 0, CTRL_ALL, G, Action.CTRL, true);
            return;
        }
        if (reopen) {
            if (guns) add("cold-gun", 1, SHARED_KEY, SHARED, Action.TAP, false);
            if (guns && !baseline) add("cold-held-gun", 1, SHARED_KEY, SHARED, Action.CHANGE, false);
            add("cold-menu", 3, SHARED_KEY, SHARED, Action.TAP, false);
            add("cold-dark", 0, SHARED_KEY, SHARED, Action.TAP, true);
            return;
        }
        add("default-dark", 0, DEFAULT, G, Action.HOLD, true);
        if (guns) add("default-gun", 1, DEFAULT, G, Action.REPEAT, false);
        add("default-normal", 2, DEFAULT, G, Action.TAP, false);
        add("default-empty", 3, DEFAULT, G, Action.TAP, false);
        add("normal-hold", 2, DEFAULT, LEFT, Action.ATTACK, false);
        add("cancel-swap", 0, DEFAULT, G, Action.SWAP, true);
        if (guns) add("split-gun", 1, SPLIT, GUN, Action.TAP, false);
        add("split-menu", 0, SPLIT, MENU, Action.TAP, false);
        add("split-old", 0, SPLIT, G, Action.TAP, false);
        add("split-dark", 0, SPLIT, HEAVY, Action.TAP, true);
        add("cooldown", 0, SPLIT, HEAVY, Action.TAP, false);
        add("in-menu", 0, SPLIT, HEAVY, Action.IN_MENU, false);
        add("cancel-inventory", 0, SPLIT, HEAVY, Action.INVENTORY, true);
        if (guns) add("mouse-gun", 1, MOUSE, SIDE, Action.TAP, false);
        add("mouse-menu", 2, MOUSE, SIDE, Action.TAP, false);
        add("mouse-dark", 0, MOUSE, SIDE, Action.TAP, true);
        add("cancel-reload", 0, DEFAULT, G, Action.RELOAD, true);
        add("unbound", 0, UNBOUND, HEAVY, Action.TAP, false);
        add("other-conflict", 0, CONFLICT, GLFW_KEY_E, Action.TAP, true);
        if (guns) add("shared-gun", 1, SHARED_KEY, SHARED, Action.TAP, false);
        add("shared-menu", 3, SHARED_KEY, SHARED, Action.TAP, false);
        add("shared-dark", 0, SHARED_KEY, SHARED, Action.TAP, true);
    }

    private void add(String name, int slot, Layout layout, int code, Action action, boolean ready) {
        trials.add(new Trial(name, slot, layout, code, action, ready));
    }

    static void trace(String type, String details) {
        System.out.println("INPUT_" + type + " " + scene + " frame=" + frame + " " + details);
    }

    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var game = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        game.submit(() -> {
            var player = game.getPlayerList().getPlayer(id);
            check(player != null && player.isAlive() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                    && player.containerMenu == player.inventoryMenu, "Survival inventory unavailable");
            action.accept(player);
            return true;
        }).join();
    }

    private static ItemStack blade(String id) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(id)).orElseThrow().getDefaultInstance();
    }

    private void setup(ServerPlayer player) {
        owner = player;
        var level = player.serverLevel();
        var bag = player.getInventory();
        if (!reopen) {
            bag.clearContent();
            bag.selected = 0;
            for (var pos : BlockPos.betweenClosed(-5, 99, -5, 5, 99, 7))
                level.setBlockAndUpdate(pos, Blocks.CHERRY_PLANKS.defaultBlockState());
            player.teleportTo(level, .5, 100.125, .5, Set.of(), 0, 0);
            bag.setItem(0, blade("dark_meow_blade_stage_8"));
            if (guns) bag.setItem(1, InputGun.build(player, false));
            if (modifiers) bag.setItem(4, InputGun.build(player, true));
            bag.setItem(2, blade("meow_blade_stage_9"));
            bag.setItem(40, blade("dark_meow_blade"));
            player.inventoryMenu.broadcastFullState();
            target = EntityType.IRON_GOLEM.create(level);
            target.moveTo(.5, 100, 3.04, 180, 0);
            target.setNoAi(true);
            target.setPersistenceRequired();
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
            target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            target.setHealth(target.getMaxHealth());
            check(level.addFreshEntity(target), "Could not spawn the test target");
        } else {
            var found = level.getEntities(EntityType.IRON_GOLEM, player.getBoundingBox().inflate(5), e -> e.isNoAi());
            check(found.size() == 1, "Missing saved target");
            target = found.getFirst();
        }
        targetId = target.getId();
        player.server.getCommands().performPrefixedCommand(player.server.createCommandSourceStack(), "absmod combat probe @a true");
        trace("START", "player=" + player.getUUID() + " target=" + target.getUUID() + " health=" + target.getHealth()
                + " reopen=" + reopen + " guns=" + guns + " " + inventory(player));
    }

    private String inventory(Player player) {
        var bag = player.getInventory();
        check(bag.getItem(0).is(blade("dark_meow_blade_stage_8").getItem())
                && bag.getItem(2).is(blade("meow_blade_stage_9").getItem())
                && bag.getItem(40).is(blade("dark_meow_blade").getItem()) && bag.getItem(40).getDamageValue() == 0
                && bag.getItem(3).isEmpty() && (guns || bag.getItem(1).isEmpty()), "Unexpected inventory");
        return "slot=" + bag.selected + " dark=" + bag.getItem(0).getDamageValue()
                + " normal=" + bag.getItem(2).getDamageValue()
                + " gun=" + (guns ? InputGun.state(bag.getItem(1), false) : "absent")
                + (modifiers ? " stock=" + InputGun.state(bag.getItem(4), true) : "");
    }

    private void damage(LivingDamageEvent.Post event) {
        if (target == null || event.getEntity() != target) return;
        var source = event.getSource();
        trace("DAMAGE", "tick=" + owner.level().getGameTime() + " slot=" + owner.getInventory().selected
                + " amount=" + event.getNewDamage() + " health=" + target.getHealth()
                + " direct=" + (source.getEntity() == owner && source.getDirectEntity() == owner));
    }

    private void snapshot(Minecraft mc, String tag) {
        var local = inventory(mc.player);
        server(mc, player -> {
            check(player == owner && target.isAlive() && inventory(player).equals(local), "Owner, target or stack mismatch");
            trace(tag, "tick=" + player.level().getGameTime() + " health=" + target.getHealth() + " " + local);
        });
    }

    private void prepare(Minecraft mc) throws ReflectiveOperationException {
        check(mc.screen == null, "Unexpected screen between cases");
        trial = trials.remove();
        scene = trial.name();
        frame = -1;
        screenTicks = overlays = delay = 0;
        if (layout != trial.layout()) {
            layout = trial.layout();
            keys.change(mc, layout);
        }
        trace("CASE", "layout=" + layout + " slot=" + trial.slot() + " code=" + trial.code() + " action=" + trial.action());
        if (modifiers) mc.player.setXRot(trial.action() == Action.BLOCK ? 70 : 0);
        if (mc.player.getInventory().selected != trial.slot()) keys.tap(mc, GLFW_KEY_1 + trial.slot());
    }

    private void begin(Minecraft mc) throws ReflectiveOperationException {
        check(++delay < 420 && mc.screen == null, "Unable to prepare " + trial.name());
        if (delay < (trial.slot() == 1 || trial.slot() == 4 ? 40 : 12) || mc.player.getInventory().selected != trial.slot()
                || !mc.player.onGround() || !mc.mouseHandler.isMouseGrabbed()) return;
        if (trial.action() == Action.BLOCK) {
            if (!(mc.hitResult instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK
                    || block.getBlockPos().getY() != 99) return;
        } else if (!(mc.hitResult instanceof EntityHitResult hit) || hit.getEntity().getId() != targetId) return;
        var state = BladeCombatClient.motionStatus(mc);
        if (trial.ready() && (!state.dark() || state.stage() != 8 || state.windupTicks() > 0 || state.cooldownSeconds() > 0))
            return;
        frame = 0;
        if (scene.equals("cooldown")) {
            check(state.cooldownSeconds() > 0 && state.windupTicks() == 0, "Cooldown expired before retry");
            trace("RETRY", "cooldown=" + state.cooldownSeconds());
        }
        if (modifiers) trace("AIM", "target=" + mc.hitResult.getType());
        snapshot(mc, "BEFORE");
        keys.report();
        InputTrace.tooltip(mc, 0);
        if (guns) InputTrace.tooltip(mc, 1);
        if (trial.slot() == 4) InputTrace.tooltip(mc, 4);
        if (trial.action() == Action.IN_MENU) keys.tap(mc, GLFW_KEY_E);
        else if (trial.action() == Action.CTRL || trial.action() == Action.RELEASE_CTRL)
            keys.chord(mc, GLFW_KEY_LEFT_CONTROL, trial.action() == Action.RELEASE_CTRL);
        else if (trial.action() == Action.SHIFT || trial.action() == Action.RELEASE_SHIFT)
            keys.chord(mc, GLFW_KEY_LEFT_SHIFT, trial.action() == Action.RELEASE_SHIFT);
        else if (trial.action() == Action.QUICK_SWAP || trial.action() == Action.QUICK_MENU) {
            keys.tap(mc, trial.code());
            keys.tap(mc, trial.action() == Action.QUICK_SWAP ? GLFW_KEY_3 : GLFW_KEY_E);
        } else if (trial.action() == Action.TAP || trial.action() == Action.BLOCK) keys.tap(mc, trial.code());
        else keys.input(mc, trial.code(), GLFW_PRESS);
    }

    private void action(Minecraft mc) throws Exception {
        if (reload != null) {
            if (!reload.isDone() || mc.getOverlay() != null) {
                ++overlays;
                return;
            }
            reload.join();
            reload = null;
            trace("RELOADED", "old=" + generation + " new=" + BladeMotionPlayer.generation() + " overlays=" + overlays);
        }
        ++frame;
        var action = trial.action();
        int key = trial.code();
        if (mc.screen != null) {
            var screen = mc.screen.getClass().getSimpleName();
            check(screen.equals("CuriosScreen") || screen.equals("InventoryScreen"), "Unexpected menu " + screen);
            if (++screenTicks == 1) {
                trace("SCREEN", "class=" + screen);
                photo = scene + "-screen-" + frame;
            }
            if (action == Action.IN_MENU && screenTicks == 3) keys.tap(mc, key);
            if (screenTicks >= 7) {
                mc.screen.onClose();
                screenTicks = 0;
            }
        }
        if (action == Action.HOLD || action == Action.REPEAT || action == Action.CHANGE
                || action == Action.RELEASE_CTRL || action == Action.RELEASE_SHIFT) {
            // Leave time to close the legacy gun's unwanted menu before the hotbar change.
            int offset = action == Action.CHANGE && trial.slot() == 1 ? 10 : 0;
            int duration = action == Action.HOLD ? 185 : 18 + offset;
            if (action == Action.CHANGE && frame == 4 + offset) {
                check(mc.screen == null, "Cannot select a hotbar slot inside an open menu");
                if (trial.slot() == 0) interruption(mc);
                keys.tap(mc, trial.slot() == 0 ? GLFW_KEY_2 : GLFW_KEY_1);
            }
            if (frame % 5 == 0 && frame > offset && frame < duration) keys.input(mc, key, GLFW_REPEAT);
            if (frame == duration) keys.input(mc, key, GLFW_RELEASE);
        } else if (action == Action.ATTACK) {
            if (frame == 15) keys.input(mc, key, GLFW_RELEASE);
        } else if (action == Action.INVENTORY || action == Action.SWAP || action == Action.RELOAD) {
            if (frame == 2) keys.input(mc, key, GLFW_RELEASE);
            if (frame == 5) {
                interruption(mc);
                if (action == Action.SWAP) keys.tap(mc, GLFW_KEY_3);
                if (action == Action.INVENTORY) keys.tap(mc, GLFW_KEY_E);
                if (action == Action.RELOAD) {
                    generation = BladeMotionPlayer.generation();
                    reload = mc.reloadResourcePacks();
                }
            }
        }
        if (frame == 4 && mc.screen == null && photo == null) photo = scene + "-play";
        int duration = switch (action) {
            case HOLD -> 220;
            case ATTACK, REPEAT, CHANGE -> 50;
            default -> 32;
        };
        if (frame < duration || mc.screen != null || photo != null) return;
        snapshot(mc, "AFTER");
        trial = null;
    }

    private static void interruption(Minecraft mc) {
        var state = BladeCombatClient.motionStatus(mc);
        trace("BREAK", "remaining=" + state.windupTicks() + " cooldown=" + state.cooldownSeconds());
    }

    private void capture(RenderFrameEvent.Post event) {
        if (done || photo == null) return;
        var mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, photo + ".png", mc.getMainRenderTarget(), ignored -> {});
        trace("SHOT", "name=" + photo);
        photo = null;
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(world);
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected an invisible unfocused window");
            if (!launched && mc.screen instanceof TitleScreen) {
                trace("WINDOW", "visible=false focused=false");
                check(folder.getParent().endsWith("season46/input-qa") && world.equals("absmod-heavy-input-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && Files.exists(save) == reopen,
                        "Expected a disposable input QA directory");
                launched = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.getWindow().setWindowed(960, 720);
                if (reopen) {
                    check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")), "Unknown save");
                    mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("Cannot reopen input world"); });
                } else {
                    var rules = new GameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                    rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                    mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                            Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(46046L, false, false),
                            lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                    .value().createWorldDimensions(), new TitleScreen());
                }
                return;
            }
            if (launched && reopen && !confirmed && mc.screen instanceof BackupConfirmScreen screen) {
                check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")), "Unknown save");
                confirmed = true;
                var text = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> text.equals(b.getMessage().getString())).findFirst().orElseThrow().onPress();
                return;
            }
            var server = mc.getSingleplayerServer();
            if (!launched || server == null || mc.level == null || mc.player == null || mc.player.tickCount < 55) return;
            check(!server.isPublished() && server.getPlayerCount() == 1 && server.getWorldData().getLevelName().equals(world)
                    && server.getWorldPath(LevelResource.ROOT).toRealPath().equals(save), "Outside the disposable world");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            if (mc.screen == null && mc.getOverlay() == null && !mc.mouseHandler.isMouseGrabbed())
                mc.mouseHandler.grabMouse();
            if (log == null) {
                if (mc.screen != null || mc.getOverlay() != null || !BladeCombatClient.isAvailable()) return;
                keys = new InputBindings(mc, guns, reopen);
                layout = reopen ? SHARED_KEY : DEFAULT;
                log = new InputTrace(mc, guns);
                server(mc, this::setup);
            }
            log.chat(mc);
            if (trial != null && frame >= 0) action(mc);
            else if (trial != null) begin(mc);
            else if (!trials.isEmpty()) prepare(mc);
            else {
                server(mc, p -> p.server.saveEverything(true, true, true));
                mc.options.save();
                trace("COMPLETE", "reopen=" + reopen + " guns=" + guns);
                done = true;
                mc.stop();
            }
        } catch (Throwable failure) {
            done = true;
            trace("FAIL", failure.toString());
            failure.printStackTrace();
            mc.stop();
        }
    }
}
