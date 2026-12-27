package test.local.absfield;

import static test.local.absfield.NineArena.*;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import java.nio.file.Files;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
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
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A packaged candidate, one disposable survival world and two real clients run in sequence. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class NineReviewField {
    private enum Phase { START, TRAVEL, SNACK, EATING, AIM, OFFER, BATTLE, SUCCESS, RESTORE, MANUAL,
        MANUAL_OPEN, SWAP, GUIDE, CRYSTAL, GUIDE_OPEN, JOURNAL, FINISH }

    private final String name = System.getProperty("absmod.nineField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.nineReopen");
    private final NineAudit audit = new NineAudit();
    private final NineScreen screens = new NineScreen(reopen);
    private boolean launched, done;
    private int age, since, rank, photos;
    private GuardianKind kind;
    private Phase phase = Phase.START;
    private NineFootwork walk;
    private List<NineLog.Entry> entries;

    public NineReviewField() {
        if (name.isBlank()) return;
        check(name.matches("absmod-nine-[0-9]{13}"), "unexpected world name");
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
                Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(9022, false, false),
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
                    || mc.getOverlay() != null || age == 0 && (mc.player.tickCount < 45 || mc.screen != null)) return;
            var integrated = mc.getSingleplayerServer();
            check(!integrated.isPublished() && integrated.getPlayerCount() == 1
                    && name.equals(integrated.getWorldData().getLevelName()), "unexpected world");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(audit.problem == null, audit.problem);
            int timeout = switch (phase) {
                case BATTLE -> 2500;
                case SWAP -> 1200;
                default -> 400;
            };
            check(++age < 23000 && age - since < timeout, "phase timeout");
            if (phase == Phase.TRAVEL && mc.screen != null) return;
            if (mc.screen != null && !(mc.screen instanceof BookViewScreen))
                throw new AssertionError("unexpected screen " + mc.screen);
            play(mc, age - since);
        } catch (Throwable failure) {
            done = true;
            System.out.println("FIELD_FAIL nine rank=" + rank + " phase=" + phase + " age=" + age + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }

    private void next(Phase step) {
        phase = step;
        since = age;
        System.out.println("NINE_STEP rank=" + rank + " name=" + phase + " tick=" + age);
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

    private void travel(Minecraft mc) {
        kind = KINDS[rank++];
        walk = new NineFootwork();
        photos = 0;
        server(mc, p -> { prepare(p, kind); return true; });
        next(Phase.TRAVEL);
    }

    private void photo(Minecraft mc, String scene, int flag) {
        if ((photos & flag) == 0) {
            NineScreen.photo(mc, kind.id() + "-" + scene);
            photos |= flag;
        }
    }

    private void battle(Minecraft mc) {
        if (audit.wins == rank) {
            NineFootwork.release(mc);
            check(photos == 7, "missing phase views " + photos);
            next(Phase.SUCCESS);
            return;
        }
        if (!(mc.level.getEntity(audit.entity) instanceof GuardianEncounter target) || !target.isAlive()) {
            NineFootwork.release(mc);
            return;
        }
        check(target.kind() == kind, "wrong client entity");
        if (!mc.player.getMainHandItem().is(staff(kind))) return;
        walk.steer(mc, target);
        if (target.stanceTicks() < 6) return;
        if (target.stance() == Stance.ASCEND) photo(mc, "ascend", 2);
        else if (!target.warnings().isEmpty()) {
            if (target.awakened()) photo(mc, "counter", 4);
            else photo(mc, "warning", 1);
        }
    }

    private void play(Minecraft mc, int elapsed) throws java.io.IOException {
        var keys = mc.options;
        var player = mc.player;
        switch (phase) {
            case START -> {
                System.out.println("NINE_PROFILE locale=" + mc.getLanguageManager().getSelected()
                        + " player=" + player.getUUID() + " reopen=" + reopen);
                entries = server(mc, p -> {
                    if (!reopen) stock(p);
                    return audit.begin(p, reopen);
                });
                if (reopen) {
                    rank = 9;
                    choose(mc, 0);
                    next(Phase.RESTORE);
                } else travel(mc);
            }
            case TRAVEL -> {
                if (elapsed < 28 || mc.level.dimension() != kind.dimension() || !player.onGround()
                        || mc.level.getBlockState(ALTAR).getBlock() != kind.altar()
                        || !player.getOffhandItem().is(kind.offering())) return;
                player.setXRot(-40);
                choose(mc, 3);
                next(Phase.SNACK);
            }
            case SNACK -> {
                if (elapsed < 7) return;
                check(player.getMainHandItem().is(Items.GOLDEN_APPLE) && player.getMainHandItem().getCount() == 10 - rank,
                        "golden apple count");
                press(keys.keyUse);
                next(Phase.EATING);
            }
            case EATING -> {
                if (elapsed == 17) check(player.isUsingItem(), "not actually eating");
                if (elapsed < 32 || player.getMainHandItem().getCount() != 9 - rank) return;
                keys.keyUse.setDown(false);
                choose(mc, 0);
                next(Phase.AIM);
            }
            case AIM -> {
                if (elapsed < 7) return;
                keys.keyShift.setDown(true);
                aim(mc, CENTER.x, CENTER.y - .01, CENTER.z);
                if (elapsed < 17 || !player.isShiftKeyDown()) return;
                check(mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        && hit.getDirection() == Direction.UP && hit.getBlockPos().equals(ALTAR), "wrong altar aim");
                check(player.getMainHandItem().is(item("cherry_crystal")) && player.getMainHandItem().getCount() == 11 - rank
                        && player.getOffhandItem().is(kind.offering()) && player.getOffhandItem().getCount() == 1,
                        "wrong materials");
                press(keys.keyUse);
                next(Phase.OFFER);
            }
            case OFFER -> {
                keys.keyUse.setDown(false);
                if (audit.rank != rank) return;
                keys.keyShift.setDown(false);
                choose(mc, 1);
                next(Phase.BATTLE);
            }
            case BATTLE -> battle(mc);
            case SUCCESS -> {
                if (elapsed == 7) photo(mc, "victory", 8);
                if (elapsed < 38) return;
                entries = server(mc, p -> NineLog.validate(p, rank, audit, false));
                if (rank < 9) travel(mc);
                else next(Phase.MANUAL);
            }
            case RESTORE -> {
                if (elapsed < 6) return;
                check(player.getMainHandItem().is(Items.GLASS_BOTTLE)
                        && player.getOffhandItem().is(item("cherry_crystal")), "wrong saved equipment");
                KeyMapping.click(keys.keySwapOffhand.getKey());
                next(Phase.MANUAL);
            }
            case MANUAL -> {
                if (elapsed < 7 || !player.getOffhandItem().is(Items.GLASS_BOTTLE)) return;
                screens.clientQuests(mc);
                player.setXRot(-45);
                choose(mc, 2);
                next(Phase.MANUAL_OPEN);
            }
            case MANUAL_OPEN, GUIDE_OPEN -> {
                if (elapsed < 7) return;
                check(player.getMainHandItem().is(item("field_guide")) && !player.isShiftKeyDown()
                        && mc.hitResult.getType() == HitResult.Type.MISS, "wrong guide gesture");
                press(keys.keyUse);
                next(phase == Phase.MANUAL_OPEN ? Phase.SWAP : Phase.JOURNAL);
            }
            case SWAP -> {
                keys.keyUse.setDown(false);
                if (!(mc.screen instanceof BookViewScreen book) || !screens.manual(mc, book)) return;
                choose(mc, 0);
                next(Phase.GUIDE);
            }
            case GUIDE -> {
                if (elapsed < 7) return;
                check(player.getMainHandItem().is(item("cherry_crystal")), "no final crystal");
                KeyMapping.click(keys.keySwapOffhand.getKey());
                next(Phase.CRYSTAL);
            }
            case CRYSTAL -> {
                if (elapsed < 6 || !player.getOffhandItem().is(item("cherry_crystal"))) return;
                choose(mc, 2);
                next(Phase.GUIDE_OPEN);
            }
            case JOURNAL -> {
                keys.keyUse.setDown(false);
                if (!(mc.screen instanceof BookViewScreen book) || !screens.journal(mc, book, entries)) return;
                next(Phase.FINISH);
            }
            case FINISH -> {
                if (elapsed < 30) return;
                check(player.getMainHandItem().is(item("field_guide"))
                        && player.getOffhandItem().is(item("cherry_crystal")), "guide changed kit");
                done = true;
                System.out.println("FIELD_PASS nine reopen=" + reopen
                        + " wins=9 records=9 regions=3 crests=9 " + screens.sizes());
                mc.stop();
            }
        }
    }
}
