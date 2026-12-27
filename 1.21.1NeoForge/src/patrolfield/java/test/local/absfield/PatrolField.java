package test.local.absfield;

import static com.abyssredemption.absmod.combat.BlossomRelay.Role.*;
import static test.local.absfield.PatrolAudit.HOME;
import static test.local.absfield.PatrolAudit.WORLDS;
import static test.local.absfield.PatrolAudit.item;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;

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
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Two real game starts, one isolated player, no direct writes to any tracked goal. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class PatrolField {
    private record Step(String name, int delay, Predicate<Minecraft> task, int timeout) {
        Step(String name, int delay, Predicate<Minecraft> task) { this(name, delay, task, 650); }
    }
    private final String name = System.getProperty("absmod.patrolField", "");
    private final boolean calibration = Boolean.getBoolean("absmod.fieldTemperTest");
    private final boolean reopen = Boolean.getBoolean("absmod.patrolReopen");
    private final boolean gun = Boolean.getBoolean("absmod.patrolGun");
    private final boolean journal = Boolean.getBoolean("absmod.patrolJournal");
    private final PatrolBook book = new PatrolBook();
    private final PatrolAudit audit = new PatrolAudit();
    private final PatrolBattle battle = new PatrolBattle();
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private boolean opened, backup, done;
    private int busy, wait, hits;
    private String photo;

    public PatrolField() {
        check(name.matches("absmod-patrol-[0-9]{13}"), "Expected an isolated patrol session");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
        NeoForge.EVENT_BUS.addListener(this::notice);
        if (calibration) {
            check(!reopen && journal && gun, "Bad field temper scenario");
            var edge = System.getProperty("absmod.fieldTemperEdge", "");
            new FieldTemperProbe(this).schedule(edge);
            act("save trial", 30, mc -> {
                release(mc);
                check(hits == (edge.isEmpty() ? 6 : 1) && photo == null, "Missing combat checks");
                server(mc, p -> p.server.saveEverything(true, true, true));
                System.out.println("CALIBRATION_PASS hits=" + hits);
            });
            act("exit trial", 0, mc -> {
                done = true;
                mc.stop();
            });
            return;
        }
        act("prepare", 32, mc -> server(mc, p -> {
            if (!reopen) PatrolBattle.setup(p, gun, journal);
            audit.attach(p);
        }));
        if (reopen) second();
        else first();
        act("save", 28, mc -> {
            release(mc);
            check(hits == (reopen ? 8 : 10) && photo == null, "Incomplete fights or screenshots");
            server(mc, p -> p.server.saveEverything(true, true, true));
            System.out.println("PATROL_PASS reopen=" + reopen + " gun=" + gun + " hits=" + hits);
        });
        act("close", 0, mc -> {
            done = true;
            System.out.println("PATROL_CLOSED");
            mc.stop();
        });
    }

    private void first() {
        verify("empty", "..../..../....", 0);
        camp(0, 0);
        journal("idle", 2);
        use("overworld", true, false, "----/..../....", 0);
        photo("01-mark");
        camp(1, 0);
        use("nether", true, false, "----/----/....", 0);
        camp(2, 0);
        use("end", true, false, "----/----/----", 0);
        String empty = "----/----/S---";
        fight("prior", 2, STAFF, 0, 0, -20, 0, empty, 0);
        fight("dummy", 0, STAFF, 0, 0, 15, 0, empty, 0);
        fight("unlit", 0, STAFF, 0, 0, 19, 0, empty, 0);
        String east = "-B--/----/S---";
        fight("east", 0, BLADE, 12, 0, 0, 0, east, 0);
        fight("duplicate", 0, STAFF, 16, 0, 0, 0, east, 0);
        photo("03-duplicate");
        fight("near", 0, BLADE, 0, 0, 11, 0, east, 0);
        fight("far", 0, STAFF, -65, 0, 0, 0, east, 0);
        fight("high", 0, BOW, 0, 25, -16, 0, east, 0);
        fight("outside", 0, BOW, -64, 0, 0, 17, east, 0);
        swap(5);
        String partial = "-B--/--S-/S---";
        fight("bag", 1, STAFF, 0, 0, 18, 0, partial, 0);
        photo("05-bag");
        swap(5);
        camp(1, 0);
        use("missing", false, false, partial, 0);
        gear("saved", 2, 2, 5, 0);
        photo("06-saved");
        journal("saved", 3);
    }

    private void second() {
        verify("restored", "-B--/--S-/S---", 0);
        gear("restored", 2, 2, 5, 0);
        photo("07-reopened");
        journal("restored", 2);
        fight("edge", 1, BOW, -64, 0, 0, 16, "-B--/--SA/S---", 0);
        String relay = "-B--/B-SA/S---";
        fight("height", 1, BLADE, 0, 24, -20, 0, relay, 0);
        camp(1, 4);
        use("tooFar", false, false, relay, 0);
        photo("08-outside");
        journal("outside", 3);
        String one = "-B--/..../S---";
        camp(1, 3);
        use("relay", false, false, one, 18);
        photo("09-relay");
        use("secondUse", false, false, one, 18);
        camp(0, 0);
        use("resume", true, false, one, 18);
        fight("tie", 0, BLADE, -16, 0, 16, 0, "-B-B/..../S---", 18);
        fight("south64", 0, BLADE, 0, 0, 64, 0, "-BBB/..../S---", 18);
        fight("fourth", 0, STAFF, 0, 0, -20, 0, "-BBB/..../S---", 18);
        camp(0, 0);
        String two = "..../..../S---";
        journal("focus", 2);
        use("focus", false, false, two, 27);
        photo("10-focus");
        camp(2, 0);
        swap(6);
        use("confirm", true, true, two, 27);
        swap(6);
        use("restart", true, false, "..../..../----", 27);
        photo("11-restart");
        String role = gun ? "G" : "B";
        fight("eastEnd", 2, gun ? GUN : BLADE, 12, 0, 0, 0, "..../..../-" + role + "--", 27);
        fight("northEnd", 2, BOW, 0, 0, -18, 0, "..../..../A" + role + "--", 27);
        fight("southEnd", 2, STAFF, 0, 0, 18, 0, "..../..../A" + role + "S-", 27);
        photo("13-ready");
        camp(2, 0);
        journal("end", 4);
        use("complete", false, false, "..../..../....", 63);
        photo("14-complete");
        use("again", false, false, "..../..../....", 63);
        journal("cleared", 4);
        gear("final", gun ? 5 : 6, 4, 7, gun ? 1 : 0);
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var game = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        game.submit(() -> action.accept(game.getPlayerList().getPlayer(owner))).join();
    }

    void act(String label, int after, Consumer<Minecraft> action) {
        steps.addLast(new Step(label, after, mc -> { action.accept(mc); return true; }));
    }

    void until(String label, Predicate<Minecraft> action, int timeout) {
        steps.addLast(new Step(label, 0, action, timeout));
    }

    void until(String label, Predicate<Minecraft> action) {
        steps.addLast(new Step(label, 0, action));
    }

    private void verify(String label, String expected, int mask) {
        act("state " + label, 2, mc -> server(mc, p -> audit.state(p, label, expected, mask)));
    }

    private void gear(String label, int blade, int bow, int staff, int shots) {
        act("gear " + label, 1, mc -> server(mc, p -> PatrolAudit.gear(p, label, gun, blade, bow, staff, shots)));
    }

    void camp(int world, int east) {
        act("move to camp " + world, 22, mc -> server(mc, p -> PatrolBattle.camp(p, world, east)));
        until("land " + world, mc -> mc.level.dimension() == WORLDS.get(world) && mc.player.onGround()
                && mc.player.blockPosition().equals(HOME.east(east)));
    }

    void slot(int index) {
        act("select " + index, 8, mc -> KeyMapping.click(mc.options.keyHotbarSlots[index].getKey()));
        until("hotbar " + index, mc -> mc.player.getInventory().selected == index);
    }

    void swap(int index) {
        slot(index);
        act("swap " + index, 10, mc -> {
            KeyMapping.click(mc.options.keySwapOffhand.getKey());
            System.out.println("PATROL_SWAP " + index);
        });
    }

    private void use(String label, boolean mark, boolean charcoal, String notes, int mask) {
        slot(0);
        if (mark) {
            until("out of combat", mc -> {
                var game = mc.getSingleplayerServer();
                var id = mc.player.getUUID();
                return game.submit(() -> PatrolAudit.safeToMark(game.getPlayerList().getPlayer(id))).join();
            });
            act("sneak", 5, mc -> mc.options.keyShift.setDown(true));
        }
        act("wayfinder " + label, 8, mc -> {
            check(mc.player.isShiftKeyDown() == mark && mc.player.onGround() && !mc.player.isUsingItem()
                    && mc.player.getMainHandItem().is(item("rose_wayfinder"))
                    && mc.player.getOffhandItem().is(charcoal ? Items.CHARCOAL : item("cherry_blossom_lantern"))
                    && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS, "Expected wayfinder air use");
            server(mc, p -> {
                check(p.isShiftKeyDown() == mark && (!mark || p.blockPosition().equals(HOME)), "Wrong server stance");
                audit.beforeUse(p, charcoal);
                System.out.println("PATROL_USE " + label + " sneak=" + mark + " charcoal=" + charcoal
                        + " distance2=" + (int)p.blockPosition().distSqr(HOME));
            });
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        act("release " + label, 20, PatrolField::release);
        act("inventory " + label, 1, mc -> server(mc, audit::afterUse));
        verify(label, notes, mask);
    }

    static void release(Minecraft mc) {
        mc.options.keyUse.setDown(false);
        mc.options.keyAttack.setDown(false);
        mc.options.keyShift.setDown(false);
    }

    void fight(String label, int world, Role role, int x, int y, int z, int west, String notes, int mask) {
        var test = new PatrolBattle.Fight(label, world, role, x, y, z, west);
        slot(test.slot());
        act("move " + label, role == GUN ? 65 : 22, mc -> server(mc, p -> PatrolBattle.position(p, test)));
        until("settle " + label, mc -> mc.level.dimension() == WORLDS.get(world) && mc.player.onGround()
                && mc.player.position().distanceToSqr(test.shooter()) < .0001);
        act("spawn " + label, 18, mc -> server(mc, p -> battle.spawn(p, test, calibration)));
        until("target " + label, mc -> mc.level.getEntity(battle.targetId()) != null
                && (role != BLADE || mc.hitResult instanceof EntityHitResult hit && hit.getEntity().getId() == battle.targetId()));
        if (role == GUN) {
            until("fire " + label, mc -> PatrolGun.fire(mc.player));
            if (!calibration) photo("12-end");
        } else {
            act("attack " + label, role == BOW ? 23 : 3, mc -> {
                check(mc.player.getInventory().selected == test.slot() && !mc.player.isUsingItem()
                        && !mc.player.isShiftKeyDown(), "Wrong held weapon or pose");
                if (role == BLADE) mc.options.keyAttack.setDown(true);
                else {
                    if (role == BOW) mc.options.keyUse.setDown(true);
                    KeyMapping.click(mc.options.keyUse.getKey());
                }
            });
            if (label.equals("east")) photo("02-blade");
            if (label.equals("outside")) photo("04-draw");
            if (label.equals("eastEnd")) photo("12-end");
        }
        act("release " + label, 32, mc -> {
            int draw = mc.player.getTicksUsingItem();
            if (role == BOW) check(draw >= 20, "Partial draw " + draw);
            release(mc);
            System.out.println("PATROL_INPUT " + label + " source=" + switch (role) {
                case BLADE -> "attack";
                case BOW -> "draw";
                case STAFF -> "use";
                case GUN -> "tacz";
            } + " draw=" + draw);
        });
        act("hit " + label, 2, mc -> {
            server(mc, battle::verify);
            ++hits;
        });
        if (!calibration) verify(label, notes, mask);
    }

    private void journal(String label, int target) {
        if (!journal) return;
        slot(7);
        act("open book " + label, 6, mc -> {
            server(mc, book::before);
            book.hand(mc, true);
            check(!mc.player.isShiftKeyDown() && mc.hitResult != null
                    && mc.hitResult.getType() == HitResult.Type.MISS, "Expected air use for the journal");
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        until("book " + label, mc -> mc.screen instanceof BookViewScreen);
        act("pages " + label, 4, mc -> book.read(mc, label));
        if (label.equals("restored")) photo("journal-index");
        act("realm " + target, 5, mc -> PatrolBook.click(mc, target));
        photo("journal-" + label);
        if (label.equals("idle")) {
            act("tips", 5, mc -> PatrolBook.click(mc, 5));
            photo("journal-rules");
            act("restart", 5, mc -> PatrolBook.click(mc, 6));
            photo("journal-reset");
        }
        act("index", 4, mc -> PatrolBook.click(mc, 1));
        act("close book", 10, mc -> {
            book.hand(mc, false);
            mc.screen.onClose();
        });
        act("unchanged", 2, mc -> {
            check(mc.screen == null, "Book still open");
            book.hand(mc, false);
            server(mc, book::after);
        });
    }

    void photo(String label) {
        act("request " + label, 0, mc -> photo = label);
        until("frame " + label, mc -> photo == null);
    }

    private void frame(RenderFrameEvent.Post event) {
        if (photo == null || done) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null && !(journal && mc.screen instanceof BookViewScreen) || mc.getOverlay() != null) return;
        Screenshot.grab(mc.gameDirectory, photo + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("PATROL_FRAME " + photo);
        photo = null;
    }

    private void notice(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents text && text.getKey().startsWith("patrol.absmod.")) {
            System.out.println("PATROL_NOTICE " + text.getKey().substring("patrol.absmod.".length())
                    + " text=" + event.getMessage().getString());
        }
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith(calibration ? "season30/field-temper" : "season24/patrol") && name.equals("absmod-patrol-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && Files.exists(save) == reopen,
                        "Expected an isolated test profile");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.patrolLanguage")), "Wrong language");
                opened = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.getWindow().setWindowed(calibration ? 960 : 1320, calibration ? 720 : 816);
                if (reopen) {
                    check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")),
                            "Expected the initial test save");
                    mc.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("Cannot reopen test save"); });
                } else {
                    var rules = new GameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                    rules.getRule(GameRules.RULE_DOMOBLOOT).set(false, null);
                    mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL,
                            false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                            new WorldOptions(24019L, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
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
            if (mc.screen != null && !(journal && mc.screen instanceof BookViewScreen) || mc.getOverlay() != null) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (wait > 0) { --wait; return; }
            var step = steps.getFirst();
            check(++busy < step.timeout(), "Timeout " + step.name());
            if (step.task().test(mc)) {
                steps.removeFirst();
                busy = 0;
                wait = step.delay();
            }
        } catch (Throwable error) {
            done = true;
            release(mc);
            System.out.println("PATROL_FAIL " + (steps.isEmpty() ? "exit" : steps.getFirst().name()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
