package test.local.absfield;

import static test.local.absfield.ReviewChecks.*;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import java.nio.file.Files;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A withdrawal, an absorption-only hit, then a clean run with a higher burst blade. No scripted damage. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class ReviewField {
    private enum Phase {
        START, SWAP, READ, OPEN, BOOK, BACK, RETURN, READY, INVOKE, AIM, CONTACT, WITHDRAW,
        EAT, APPLE, WAIT, FIGHT, WIN, FINISH
    }

    private final String name = System.getProperty("absmod.reviewField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.reviewReopen");
    private final ReviewChecks audit = new ReviewChecks();
    private boolean launched, done, counter, ascent;
    private int age, since, round, acks;
    private Phase phase = Phase.START;
    private String chapter;
    private ReviewBook journal;
    private ReviewChecks.Record row;

    public ReviewField() {
        if (name.isBlank()) return;
        check(name.matches("absmod-review-[0-9]{13}"), "unexpected save name");
        audit.listen(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    private void launch(Minecraft mc) {
        check(Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(name)) == reopen, "unexpected save");
        launched = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getWindow().setWindowed(1152, 768);
        if (reopen) {
            mc.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("missing save"); });
            return;
        }
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL, false,
                Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(7022, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static <T> T server(Minecraft mc, Function<ServerPlayer, T> op) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return server.submit(() -> op.apply(server.getPlayerList().getPlayer(id))).join();
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) launch(mc);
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
                    || mc.getOverlay() != null || mc.player.tickCount < 40) return;
            var integrated = mc.getSingleplayerServer();
            check(!integrated.isPublished() && integrated.getPlayerCount() == 1
                    && name.equals(integrated.getWorldData().getLevelName()), "unexpected world");
            if (mc.screen != null && !(mc.screen instanceof BookViewScreen) && age == 0) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age < 2000 && age - since < 260, "phase timeout");
            if (age == 1) {
                server(mc, p -> { audit.setup(p, reopen); return true; });
                var original = ClientPayloadBridge.swing;
                ClientPayloadBridge.swing = swing -> {
                    original.accept(swing);
                    ++acks;
                    System.out.println("REVIEW_SWING round=" + round + " style=" + swing.style()
                            + " seq=" + swing.sequence() + " id=" + swing.attackId());
                };
                System.out.println("REVIEW_PROFILE locale=" + mc.getLanguageManager().getSelected()
                        + " player=" + mc.player.getUUID() + " reopen=" + reopen);
            }
            if (age >= 45) play(mc, age - since);
        } catch (Throwable failure) {
            done = true;
            System.out.println("FIELD_FAIL review round=" + round + " phase=" + phase + " tick=" + age + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }

    private void next(Phase value) {
        since = age;
        phase = value;
        System.out.println("REVIEW_PHASE " + value + " round=" + round + " tick=" + age);
    }

    private static void press(KeyMapping binding) {
        binding.setDown(true);
        KeyMapping.click(binding.getKey());
    }

    private static void choose(Minecraft mc, int slot) { KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey()); }

    private static void aim(Minecraft mc, double x, double y, double z) {
        var eye = mc.player.getEyePosition();
        double dx = x - eye.x, dz = z - eye.z;
        mc.player.setYRot((float)Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float)Math.toDegrees(Math.atan2(eye.y - y, Math.hypot(dx, dz))));
    }

    private static void photo(Minecraft mc, String scene) {
        Screenshot.grab(mc.gameDirectory, scene + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void read(Minecraft mc, String label, int wins) {
        chapter = label;
        journal = new ReviewBook();
        row = server(mc, p -> audit.verify(p, label, round, wins, reopen));
        mc.player.setXRot(-30);
        choose(mc, reopen ? 2 : 0);
        next(reopen ? Phase.READ : Phase.SWAP);
    }

    private void prepare(Minecraft mc) {
        ++round;
        counter = ascent = false;
        choose(mc, 0);
        server(mc, p -> { place(p, .5, 2.85); return true; });
        next(Phase.READY);
    }

    private void play(Minecraft mc, int elapsed) {
        var keys = mc.options;
        if (mc.screen != null && !(mc.screen instanceof BookViewScreen))
            throw new AssertionError("unexpected screen " + mc.screen);
        switch (phase) {
            case START -> {
                check(BladeCombatClient.isAvailable(), "no combat channel");
                if (reopen) round = 3;
                read(mc, reopen ? "reopen" : "empty", reopen ? 2 : 0);
            }
            case SWAP -> {
                if (elapsed < 6) return;
                check(mc.player.getMainHandItem().is(item("cherry_crystal")), "journal crystal missing");
                KeyMapping.click(keys.keySwapOffhand.getKey());
                next(Phase.READ);
            }
            case READ -> {
                if (elapsed < 6 || !mc.player.getOffhandItem().is(item("cherry_crystal"))) return;
                choose(mc, 2);
                next(Phase.OPEN);
            }
            case OPEN -> {
                if (elapsed < 6) return;
                check(mc.player.getMainHandItem().is(item("field_guide")) && !mc.player.isShiftKeyDown()
                        && mc.hitResult.getType() == HitResult.Type.MISS, "wrong guide gesture");
                press(keys.keyUse);
                next(Phase.BOOK);
            }
            case BOOK -> {
                keys.keyUse.setDown(false);
                if (!(mc.screen instanceof BookViewScreen book) || !journal.tick(mc, book, chapter, row)) return;
                if (round == 3) next(Phase.FINISH);
                else {
                    choose(mc, 0);
                    next(Phase.BACK);
                }
            }
            case BACK -> {
                if (elapsed < 6) return;
                check(mc.player.getMainHandItem().is(Items.CARROT), "no offering to swap back");
                KeyMapping.click(keys.keySwapOffhand.getKey());
                next(Phase.RETURN);
            }
            case RETURN -> {
                if (elapsed >= 7 && mc.player.getOffhandItem().is(Items.CARROT)) prepare(mc);
            }
            case READY -> {
                if (elapsed < 8) return;
                keys.keyShift.setDown(true);
                aim(mc, .5, 99.99, .5);
                if (elapsed < 17 || !mc.player.isShiftKeyDown()) return;
                check(mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        && hit.getDirection() == Direction.UP && hit.getBlockPos().equals(ALTAR), "wrong altar aim");
                check(mc.player.getMainHandItem().getCount() == 5 - round && mc.player.getMainHandItem().is(item("cherry_crystal"))
                        && mc.player.getOffhandItem().is(Items.CARROT) && mc.player.getOffhandItem().getCount() == 4 - round,
                        "wrong offering");
                press(keys.keyUse);
                next(Phase.INVOKE);
            }
            case INVOKE -> {
                keys.keyUse.setDown(false);
                var state = server(mc, audit::sample);
                if (state.round() != round || !state.alive()) return;
                keys.keyShift.setDown(false);
                aim(mc, state.x(), 100.98, state.z());
                choose(mc, round == 3 ? 4 : 1);
                next(Phase.AIM);
            }
            case AIM -> {
                var state = server(mc, audit::sample);
                check(state.alive() && !state.gone(), "lost target");
                aim(mc, state.x(), 100.98, state.z());
                if (elapsed < 7 || !(mc.hitResult instanceof EntityHitResult hit)
                        || !(hit.getEntity() instanceof GuardianEncounter)) return;
                check(!keys.keyAttack.isDown() && mc.player.getMainHandItem().is(item(
                        round == 3 ? "dark_meow_blade_stage_7" : "meow_blade_stage_9")), "wrong blade");
                if (!counter) photo(mc, "summon-" + round);
                press(keys.keyAttack);
                next(counter || round == 3 ? Phase.FIGHT : Phase.CONTACT);
            }
            case CONTACT -> {
                var state = server(mc, audit::sample);
                if (state.hits() == 0) return;
                keys.keyAttack.setDown(false);
                check(!state.awake() && state.hp() > 48 && state.hp() < 96, "missed opening window");
                if (round == 1) {
                    server(mc, p -> { place(p, .5, 36.5); return true; });
                    next(Phase.WITHDRAW);
                } else next(Phase.WAIT);
            }
            case WITHDRAW -> {
                if (elapsed < 28) return;
                var state = server(mc, audit::sample);
                check(state.gone() && state.hp() > 0 && state.hits() > 0, "withdrawal did not end the encounter");
                server(mc, p -> audit.verify(p, "withdraw", 1, 0, false));
                photo(mc, "withdraw");
                mc.player.setXRot(-30);
                choose(mc, 3);
                next(Phase.EAT);
            }
            case EAT -> {
                if (elapsed < 7) return;
                check(mc.player.getMainHandItem().is(Items.GOLDEN_APPLE), "missing apple");
                press(keys.keyUse);
                next(Phase.APPLE);
            }
            case APPLE -> {
                if (elapsed == 18) {
                    check(mc.player.isUsingItem(), "not actually eating");
                    photo(mc, "apple");
                }
                if (elapsed < 32 || !mc.player.getMainHandItem().isEmpty() || mc.player.isUsingItem()) return;
                keys.keyUse.setDown(false);
                float value = server(mc, audit::sample).absorption();
                check(value >= 4, "missing absorption " + value);
                System.out.println("REVIEW_APPLE absorption=" + value);
                prepare(mc);
            }
            case WAIT -> {
                var state = server(mc, audit::sample);
                if (state.losses() == 0) return;
                check(state.absorption() > 0 && state.absorption() < 4, "missing absorption loss");
                photo(mc, "absorbed");
                server(mc, p -> { place(p, state.x(), state.z() + 2.35); return true; });
                counter = true;
                next(Phase.AIM);
            }
            case FIGHT -> {
                var state = server(mc, audit::sample);
                if (state.alive()) {
                    check(keys.keyAttack.isDown(), "lost held attack");
                    aim(mc, state.x(), 100.98, state.z());
                    if (state.awake() && !ascent) {
                        ascent = true;
                        check(state.hp() == 48, "missing half-health transition");
                        photo(mc, "phase-" + round);
                    }
                    return;
                }
                keys.keyAttack.setDown(false);
                check(ascent && state.hp() == 0, "not a real kill");
                next(Phase.WIN);
            }
            case WIN -> {
                if (elapsed == 6) photo(mc, "victory-" + round);
                if (elapsed >= 35) read(mc, round == 2 ? "first" : "again", round - 1);
            }
            case FINISH -> {
                if (elapsed < 27) return;
                check(row.equals(server(mc, p -> audit.verify(p, "finish", 3, 2, reopen))), "journal changed data");
                check(reopen == (acks == 0), "missing or replayed swings");
                done = true;
                System.out.println("FIELD_PASS review reopen=" + reopen + " acks=" + acks
                        + " wins=2 clean=1 crests=2 goals=3");
                mc.stop();
            }
        }
    }
}
