package test.local.absfield;

import com.abyssredemption.absmod.client.BladeCalibration;
import com.abyssredemption.absmod.client.BladeCalibrationScreen;
import com.abyssredemption.absmod.client.animation.BladeFraming;
import net.minecraft.client.CameraType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Verify live carry edits, cancellation, view restrictions and a cold reload on a disposable player. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class BladeFramingField {
    private record Step(String name, int delay, Predicate<Minecraft> task) {}
    private final String name = System.getProperty("absmod.bladeFramingField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.bladeFramingReopen");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private static final BladeFraming SAVED = new BladeFraming(-8, 9, 16, 11, true);
    private static final BladeFraming DEFAULT = BladeFraming.DEFAULT;
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final Set<String> shots = new HashSet<>();
    private final AtomicInteger written = new AtomicInteger();
    private boolean opened, backup, done;
    private int busy, wait;
    private String shot;

    public BladeFramingField() {
        check(name.matches("absmod-blade-framing-[0-9]{13}"), "Expected a blade-framing test world");
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, this::tick);
        bus.addListener(this::frame);
        act("setup", 25, mc -> server(mc, this::load));
        act("first person", 16, mc -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.mainHand().set(HumanoidArm.RIGHT);
            check(mc.player.getMainHandItem().is(item("meow_blade").getItem()), "Missing original blade");
            check(mc.player.getOffhandItem().is(Items.PINK_STAINED_GLASS), "Missing offhand");
            check(BladeCalibration.KEY.isDefault() && !BladeCalibration.KEY.isUnbound()
                    && BladeCalibration.KEY.getKey().getValue() == GLFW.GLFW_KEY_RIGHT_BRACKET, "Default key");
        });
        if (reopen) second();
        else first();
        steps.addLast(new Step("write images", 2, mc -> written.get() == shots.size()));
        act("save", 20, mc -> {
            check(mc.screen == null && shot == null && mc.player.onGround(), "Expected an idle player");
            server(mc, p -> {
                check(p.containerMenu == p.inventoryMenu, "Menu still open");
                inventory(p);
                p.server.saveEverything(true, true, true);
            });
            System.out.println("FRAMING_PASS reopen=" + reopen + " frames=" + shots.size());
        });
        act("close", 0, mc -> {
            done = true;
            System.out.println("FRAMING_CLOSED");
            mc.stop();
        });
    }


    private static ItemStack item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", id))
                .orElseThrow().getDefaultInstance();
    }

    private static void inventory(ServerPlayer player) {
        var inv = player.getInventory();
        check(inv.selected == 0 && inv.getItem(0).is(item("meow_blade").getItem())
                && inv.getItem(1).is(item("dark_meow_blade").getItem()) && inv.getItem(2).is(Items.DIAMOND_SWORD)
                && inv.getItem(0).getDamageValue() == 0 && inv.getItem(1).getDamageValue() == 0
                && inv.getItem(2).getDamageValue() == 0 && player.getOffhandItem().is(Items.PINK_STAINED_GLASS),
                "Equipment changed");
    }

    private void load(ServerPlayer player) {
        if (!reopen) {
            var inv = player.getInventory();
            check(inv.isEmpty(), "Expected a new player");
            inv.setItem(0, item("meow_blade"));
            inv.setItem(1, item("dark_meow_blade"));
            inv.setItem(2, Items.DIAMOND_SWORD.getDefaultInstance());
            player.setItemInHand(InteractionHand.OFF_HAND, Items.PINK_STAINED_GLASS.getDefaultInstance());
            player.inventoryMenu.broadcastChanges();
        }
        inventory(player);
        player.teleportTo(player.serverLevel(), player.getX(), player.getY(), player.getZ(), java.util.Set.of(), 15, -5);
        System.out.println("FRAMING_OWNER " + player.getUUID());
    }

    private void photo(String label) {
        act("photo " + label, 1, mc -> shot = label);
        steps.addLast(new Step("render " + label, 2, mc -> shot == null));
    }

    private void open(BladeFraming expected) {
        act("open panel", 4, mc -> {
            check(mc.screen == null && carry(mc).equals(expected), "Wrong carry before opening");
            KeyMapping.click(BladeCalibration.KEY.getKey());
        });
        act("panel", 1, mc -> {
            check(mc.screen instanceof BladeCalibrationScreen, "No calibration panel on default binding");
            check(!compact || mc.screen.width == 320 && mc.screen.height == 240, "Viewport");
            check(carry(mc).equals(expected), "Unexpected preview");
            check(mc.screen.children().size() == 8, "Wrong number of controls");
            for (var widget : mc.screen.children()) {
                var control = (net.minecraft.client.gui.components.AbstractWidget) widget;
                check(control.getX() >= 0 && control.getY() >= 0
                        && control.getRight() <= mc.screen.width && control.getBottom() <= mc.screen.height
                        && !control.getMessage().getString().contains("blade_view.absmod."), "Clipped widget or label");
            }
        });
    }

    private static BladeFraming carry(Minecraft mc) {
        return BladeCalibration.framing(mc, mc.player, mc.player.getMainHandItem(), null);
    }

    private static void click(Minecraft mc, int dx, int dy) {
        var screen = mc.screen;
        int x = (mc.player.getMainArm() == HumanoidArm.RIGHT ? 8 : screen.width - 154) + dx;
        int y = (screen.height - 208) / 2 + dy;
        check(screen.mouseClicked(x, y, 0), "Missed calibration button " + dx + "," + dy);
        if (mc.screen == screen) screen.mouseReleased(x, y, 0);
    }

    private static void key(Minecraft mc, int code) {
        var screen = mc.screen;
        check(screen.keyPressed(code, 0, 0), "Missing key " + code);
        if (mc.screen == screen) screen.keyReleased(code, 0, 0);
    }

    private static void set(Minecraft mc, BladeFraming frame) {
        int i = 0;
        for (var control : BladeFraming.Control.values()) {
            key(mc, GLFW.GLFW_KEY_1 + i++);
            key(mc, GLFW.GLFW_KEY_HOME);
            int n = frame.get(control);
            for (int at = 0; at < Math.abs(n); ++at)
                key(mc, n < 0 ? GLFW.GLFW_KEY_LEFT : GLFW.GLFW_KEY_RIGHT);
        }
        check(carry(mc).equals(frame), "Wrong slider value");
    }

    private void first() {
        // Vanilla weapons and third person must not consume a new edit session.
        slot(2);
        act("vanilla", 6, mc -> KeyMapping.click(BladeCalibration.KEY.getKey()));
        act("ignore vanilla", 2, mc -> check(mc.screen == null && carry(mc).equals(DEFAULT), "Changed vanilla sword"));
        photo("01-vanilla");
        slot(0);
        act("other view", 5, mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
        act("reject third", 4, mc -> KeyMapping.click(BladeCalibration.KEY.getKey()));
        act("back to main", 55, mc -> {
            check(mc.screen == null && carry(mc).equals(DEFAULT), "Enabled calibration in third person");
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        });
        photo("02-default");
        open(DEFAULT);
        photo("03-panel");
        act("pointer", 1, mc -> {
            click(mc, 120, 45);
            check(carry(mc).outward() > 10, "Mouse adjustment");
            key(mc, GLFW.GLFW_KEY_1);
            key(mc, GLFW.GLFW_KEY_HOME);
            check(carry(mc).equals(DEFAULT), "Home reset");
            set(mc, SAVED);
        });
        photo("04-adjusted");
        act("compare", 1, mc -> {
            check(mc.screen.keyPressed(GLFW.GLFW_KEY_SPACE, 0, 0) && carry(mc).equals(DEFAULT), "Compare");
            key(mc, GLFW.GLFW_KEY_RIGHT);
            check(carry(mc).equals(DEFAULT), "Comparison changed saved view");
        });
        photo("05-compare");
        act("release", 2, mc -> {
            check(mc.screen.keyReleased(GLFW.GLFW_KEY_SPACE, 0, 0) && carry(mc).equals(SAVED), "Release");
            click(mc, 73, 155);
            check(carry(mc).equals(SAVED.toggleIdle()), "Actions only");
        });
        photo("06-hidden");
        act("reset and cancel", 6, mc -> {
            click(mc, 39, 189);
            check(carry(mc).equals(DEFAULT), "Reset");
            set(mc, SAVED);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            check(mc.screen == null && carry(mc).equals(DEFAULT), "Cancel committed a draft");
            check(!Files.exists(mc.gameDirectory.toPath().resolve("config/absmod-blade-view.json")), "Cancel wrote a file");
        });
        open(DEFAULT);
        act("commit", 75, mc -> {
            set(mc, SAVED);
            click(mc, 107, 189);
            check(mc.screen == null && carry(mc).equals(SAVED), "Save failed");
        });
        photo("07-saved");
        act("mirror", 10, mc -> mc.options.mainHand().set(HumanoidArm.LEFT));
        open(SAVED);
        photo("08-left");
        act("discard when changing hand", 6, mc -> {
            click(mc, 39, 189);
            mc.options.mainHand().set(HumanoidArm.RIGHT);
        });
        act("discarded", 3, mc -> check(mc.screen == null && carry(mc).equals(SAVED), "Hand change leaked preview"));
        slot(1);
        open(SAVED);
        photo("09-dark");
        act("cancel dark", 5, mc -> {
            click(mc, 39, 189);
            click(mc, 128, 13);
            check(mc.screen == null && carry(mc).equals(SAVED), "Close did not restore");
        });
        slot(0);
        act("shield", 12, mc -> server(mc, p -> {
            p.setItemInHand(InteractionHand.OFF_HAND, Items.SHIELD.getDefaultInstance());
            p.inventoryMenu.broadcastChanges();
        }));
        open(SAVED);
        photo("10-shield");
        act("hurt while adjusting", 15, mc -> {
            click(mc, 39, 189);
            server(mc, p -> check(p.hurt(p.damageSources().generic(), 1), "Missing damage event"));
        });
        act("damage cancels", 16, mc -> {
            check(mc.screen == null && carry(mc).equals(SAVED), "Damage committed edits");
            server(mc, p -> {
                p.setItemInHand(InteractionHand.OFF_HAND, Items.PINK_STAINED_GLASS.getDefaultInstance());
                p.inventoryMenu.broadcastChanges();
            });
        });
        System.out.println("FRAMING_PLAN saves=1 hand=both shields=1 dark=1");
    }

    private void second() {
        act("check file", 20, mc -> check(carry(mc).equals(SAVED), "Persistence"));
        photo("11-restored");
        open(SAVED);
        photo("12-reopened");
        act("toggle off", 4, mc -> {
            click(mc, 73, 155);
            click(mc, 107, 189);
            check(mc.screen == null && carry(mc).equals(SAVED.toggleIdle()), "Actions only not saved");
        });
        photo("13-action-only");
        open(SAVED.toggleIdle());
        act("toggle on", 6, mc -> {
            click(mc, 73, 155);
            click(mc, 107, 189);
            check(mc.screen == null && carry(mc).equals(SAVED), "View not restored");
        });
        photo("14-final");
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var game = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        game.submit(() -> action.accept(game.getPlayerList().getPlayer(owner))).join();
    }

    private void act(String label, int after, Consumer<Minecraft> action) {
        steps.addLast(new Step(label, after, mc -> { action.accept(mc); return true; }));
    }

    private void server(String label, Consumer<ServerPlayer> action) {
        act(label, 12, mc -> server(mc, action));
    }

    private void slot(int slot) {
        act("slot " + slot, 9, mc -> {
            check(mc.screen == null, "Cannot select while in a menu");
            KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
        });
    }

    private void frame(RenderFrameEvent.Post event) {
        if (!opened || done) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || mc.player == null || mc.level == null) return;
        try {
            var label = shot;
            if (label == null) return;
            check(shots.add(label), "Duplicate shot " + label);
            Screenshot.grab(mc.gameDirectory, label + ".png", mc.getMainRenderTarget(), ignored -> written.incrementAndGet());
            System.out.println("FRAMING_FRAME " + label);
            shot = null;
        } catch (Throwable ex) {
            done = true;
            mc.options.keyAttack.setDown(false);
            System.out.println("FRAMING_FAIL frame " + ex);
            ex.printStackTrace();
            mc.stop();
        }
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("forge18/blade-framing") && name.equals("absmod-blade-framing-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && Files.exists(save) == reopen,
                        "Expected an isolated test profile");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.bladeFramingLanguage")), "Wrong language");
                opened = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.getWindow().setWindowed(compact ? 960 : 1320, compact ? 720 : 816);
                if (reopen) {
                    check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")),
                            "Expected the initial test save");
                    mc.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("Cannot reopen test save"); });
                } else {
                    var rules = new GameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                    rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                    mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL,
                            false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                            new WorldOptions(26019L, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
                                    .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
                }
                return;
            }
            if (reopen && opened && !backup && mc.screen instanceof BackupConfirmScreen dialog) {
                check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")), "Not a test copy");
                String message = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                var button = dialog.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> message.equals(b.getMessage().getString())).findFirst().orElseThrow();
                backup = true;
                button.onPress();
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 50) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && name.equals(game.getWorldData().getLevelName())
                    && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(save), "Not the disposable solo world");
            if (mc.getOverlay() != null) return;
            if (mc.screen != null && !(mc.screen instanceof BladeCalibrationScreen)) {
                if (++busy >= 100) throw new AssertionError("Unexpected menu " + mc.screen);
                return;
            }
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (wait > 0) { --wait; return; }
            var step = steps.getFirst();
            check(++busy < 300, "Timeout " + step.name());
            if (step.task().test(mc)) {
                steps.removeFirst();
                busy = 0;
                wait = step.delay();
            }
        } catch (Throwable error) {
            done = true;
            mc.options.keyShift.setDown(false);
            mc.options.keyAttack.setDown(false);
            System.out.println("FRAMING_FAIL " + (steps.isEmpty() ? "exit" : steps.getFirst().name()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
