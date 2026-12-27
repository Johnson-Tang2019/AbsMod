package test.local.absfield;

import static test.local.absfield.RoleLedger.*;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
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
import net.minecraft.world.InteractionHand;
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
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Assisted positioning and supplies. No direct attacks on server entities and no edits to combat, rewards or journals. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class RoleReviewField {
    private enum Phase { START, SWAP, GUIDE, OPEN, BOOK, BACK, WAIT, READY, INVOKE, FIGHT, RETREAT, END, STOP }
    private final String world = System.getProperty("absmod.roleField", "");
    private final String mode = System.getProperty("absmod.roleMode", "");
    private final boolean legacy = mode.equals("legacy"), restored = !mode.equals("fresh");
    private final boolean guns = Boolean.getBoolean("absmod.roleGuns");
    private final RoleLedger ledger;
    private Phase phase = Phase.START;
    private boolean started, done, portrait;
    private int age, since, round, slot, equipped, lastAction, checkpoint, aligned, acks;
    private String label;
    private RoleBook book;
    private Report report;
    private List<Integer> order;
    private int index;

    public RoleReviewField() {
        if (world.isBlank()) { ledger = null; return; }
        check(world.matches((legacy ? "absmod-review-" : "absmod-rolereview-") + "[0-9]{13}")
                && List.of("fresh", "cold", "legacy").contains(mode), "unexpected verification world");
        ledger = new RoleLedger(NeoForge.EVENT_BUS, guns);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    private void launch(Minecraft mc) {
        check(Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)) == restored, "wrong world");
        check(ModList.get().isLoaded("tacz") == guns, "wrong gun profile");
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getWindow().setWindowed(960, 720);
        if (restored) {
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("lost closed save"); });
            return;
        }
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(7043, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static <T> T server(Minecraft mc, Function<ServerPlayer, T> operation) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return server.submit(() -> operation.apply(server.getPlayerList().getPlayer(id))).join();
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!started && mc.screen instanceof TitleScreen) launch(mc);
            if (restored && started && mc.screen instanceof BackupConfirmScreen warning
                    && warning.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))) {
                for (var child : List.copyOf(warning.children()))
                    if (child instanceof Button button && button.getMessage().getString()
                            .equals(Component.translatable("selectWorld.backupJoinSkipButton").getString())) {
                        button.onPress();
                        return;
                    }
            }
            if (!started || mc.level == null || mc.player == null || mc.getSingleplayerServer() == null
                    || mc.getOverlay() != null || mc.player.tickCount < 40) return;
            var integrated = mc.getSingleplayerServer();
            check(!integrated.isPublished() && integrated.getPlayerCount() == 1
                    && world.equals(integrated.getWorldData().getLevelName()), "not the isolated solo world");
            if (mc.screen != null && !(mc.screen instanceof BookViewScreen) && age == 0) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            int timeout = switch (phase) {
                case BOOK -> 1200;
                case FIGHT -> 800;
                default -> 340;
            };
            check(++age < 5500 && age - since < timeout, "phase timeout");
            if (age == 1) {
                server(mc, p -> { ledger.start(p, restored); return true; });
                var original = ClientPayloadBridge.swing;
                ClientPayloadBridge.swing = swing -> {
                    original.accept(swing);
                    ++acks;
                    System.out.println("ROLE_SWING n=" + round + " id=" + swing.attackId() + " seq=" + swing.sequence());
                };
                System.out.println("ROLE_PROFILE mode=" + mode + " player=" + mc.player.getUUID()
                        + " lang=" + mc.getLanguageManager().getSelected() + " guns=" + guns);
            }
            if (age >= 45) play(mc, age - since);
        } catch (Throwable failure) {
            done = true;
            System.out.println("ROLE_FAIL mode=" + mode + " round=" + round + " phase=" + phase
                    + " slot=" + slot + " tick=" + age + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }

    private void next(Phase next) {
        phase = next;
        since = age;
        System.out.println("ROLE_PHASE n=" + round + " name=" + next + " age=" + age);
    }

    private static void press(KeyMapping key) {
        key.setDown(true);
        KeyMapping.click(key.getKey());
    }

    private static void slot(Minecraft mc, int slot) { KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey()); }

    private static void aim(Minecraft mc, double x, double y, double z) {
        var eye = mc.player.getEyePosition();
        double dx = x - eye.x, dz = z - eye.z;
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float) Math.toDegrees(Math.atan2(eye.y - y, Math.hypot(dx, dz))));
    }

    private void inspect(Minecraft mc, String name) {
        label = name;
        report = server(mc, p -> ledger.audit(p, name, restored, legacy));
        book = new RoleBook(name, report, restored || round == 0);
        mc.player.setXRot(-40);
        slot(mc, restored ? 2 : 0);
        next(restored ? Phase.GUIDE : Phase.SWAP);
    }

    private void equip(Minecraft mc, int hits) {
        slot = order.get(index++);
        checkpoint = hits;
        slot(mc, slot);
        aligned = 0;
        equipped = age;
        lastAction = age;
        portrait = false;
        System.out.println("ROLE_EQUIP n=" + round + " slot=" + slot + " age=" + age);
    }

    private void fight(Minecraft mc) {
        State state = server(mc, ledger::state);
        if (!state.alive()) {
            mc.options.keyAttack.setDown(false);
            check(state.hp() == 0 && index == order.size() && round != 2, "premature end");
            next(Phase.END);
            return;
        }
        if (state.hits() > checkpoint && round == 2) {
            mc.options.keyAttack.setDown(false);
            check(state.hp() > 48, "missed retreat window");
            server(mc, p -> { place(p, .5, 36.5); return true; });
            next(Phase.RETREAT);
            return;
        }
        if (state.hits() > checkpoint && index < order.size()) {
            equip(mc, state.hits());
            return;
        }
        var point = state.spot();
        if (state.stance() == Stance.CHARGE || state.stance() == Stance.ASCEND) {
            aligned = 0;
            return;
        }
        // Keep the shooter in the lane. Do not alter the guardian's movement or its attack schedule.
        double distance = mc.player.position().subtract(point).horizontalDistance();
        if (distance < 1.65 || distance > 2.85) {
            if (age - equipped >= 5 && age - aligned >= 5) {
                server(mc, p -> { place(p, point.x, point.z + (point.z > .5 ? -2.35 : 2.35)); return true; });
                aligned = age;
            }
            return;
        }
        aim(mc, point.x, point.y + (slot == 4 ? .12 : 0), point.z);
        if (aligned <= 0) aligned = age;
        if (age - aligned < 3 || age - equipped < (slot == 6 ? 44 : 9)
                || !(mc.hitResult instanceof EntityHitResult target)
                || !(target.getEntity() instanceof GuardianEncounter)) return;
        check(mc.player.getInventory().selected == slot, "wrong hotbar index");
        var stack = mc.player.getMainHandItem();
        if (!portrait) {
            RoleBook.photo(mc, ledger.name(round) + "-slot-" + slot);
            portrait = true;
        }
        switch (slot) {
            case 1 -> {
                check(stack.is(item(BLADE)), "missing blade");
                if (!mc.options.keyAttack.isDown()) press(mc.options.keyAttack);
            }
            case 3 -> {
                check(stack.is(Items.IRON_SWORD), "missing vanilla control");
                if (age - lastAction < 15 || mc.player.getAttackStrengthScale(0) < .95) return;
                mc.gameMode.attack(mc.player, target.getEntity());
                lastAction = age;
            }
            case 4 -> {
                check(stack.is(item(BOW)), "missing bow");
                if (!mc.player.isUsingItem()) {
                    if (age - lastAction < 6) return;
                    mc.options.keyUse.setDown(true);
                    check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "draw failed");
                    lastAction = age;
                } else if (mc.player.getTicksUsingItem() >= (round == 1 ? 9 : 22)) {
                    mc.options.keyUse.setDown(false);
                    mc.gameMode.releaseUsingItem(mc.player);
                    lastAction = age;
                }
            }
            case 5 -> {
                check(stack.is(item(STAFF)), "missing staff");
                if (age - lastAction < 13 || mc.player.getCooldowns().isOnCooldown(stack.getItem())) return;
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                lastAction = age;
            }
            case 6 -> {
                if (age - lastAction < 10) return;
                RoleGun.fire(mc);
                lastAction = age;
            }
            default -> throw new AssertionError("unexpected slot " + slot);
        }
    }

    private void play(Minecraft mc, int elapsed) {
        var keys = mc.options;
        check(mc.screen == null || mc.screen instanceof BookViewScreen, "unexpected screen " + mc.screen);
        switch (phase) {
            case START -> {
                check(BladeCombatClient.isAvailable(), "missing combat channel");
                inspect(mc, restored ? mode : "empty");
            }
            case SWAP -> {
                if (elapsed < 6) return;
                check(mc.player.getMainHandItem().is(item("cherry_crystal")), "no crystal");
                KeyMapping.click(keys.keySwapOffhand.getKey());
                next(Phase.GUIDE);
            }
            case GUIDE -> {
                if (elapsed < 6 || !mc.player.getOffhandItem().is(item("cherry_crystal"))) return;
                slot(mc, 2);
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
                if (!(mc.screen instanceof BookViewScreen screen) || !book.tick(mc, screen)) return;
                if (restored || round == ledger.count()) next(Phase.STOP);
                else {
                    slot(mc, 0);
                    next(Phase.BACK);
                }
            }
            case BACK -> {
                if (elapsed < 7) return;
                check(mc.player.getMainHandItem().is(Items.CARROT), "no offering");
                KeyMapping.click(keys.keySwapOffhand.getKey());
                next(Phase.WAIT);
            }
            case WAIT -> {
                if (elapsed < 7 || !mc.player.getOffhandItem().is(Items.CARROT)) return;
                ++round;
                server(mc, p -> { place(p, .5, 2.85); return true; });
                next(Phase.READY);
            }
            case READY -> {
                if (elapsed < 8) return;
                keys.keyShift.setDown(true);
                aim(mc, .5, 99.99, .5);
                if (elapsed < 16 || !mc.player.isShiftKeyDown()) return;
                check(mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        && hit.getDirection() == Direction.UP && hit.getBlockPos().equals(ALTAR), "wrong ritual target");
                check(mc.player.getMainHandItem().is(item("cherry_crystal")) && mc.player.getOffhandItem().is(Items.CARROT),
                        "incomplete ritual kit");
                press(keys.keyUse);
                next(Phase.INVOKE);
            }
            case INVOKE -> {
                keys.keyUse.setDown(false);
                var state = server(mc, ledger::state);
                if (state.attempt() != round || !state.alive()) return;
                keys.keyShift.setDown(false);
                order = switch (ledger.name(round)) {
                    case "mixed" -> guns ? List.of(3, 4, 6, 5, 1) : List.of(3, 4, 5, 1);
                    case "bow" -> List.of(4);
                    case "staff" -> List.of(5);
                    case "gun" -> List.of(6);
                    default -> List.of(1);
                };
                index = 0;
                equip(mc, 0);
                next(Phase.FIGHT);
            }
            case FIGHT -> fight(mc);
            case RETREAT -> {
                if (elapsed < 25) return;
                var state = server(mc, ledger::state);
                check(state.gone() && state.hp() > 0, "withdrawal failed");
                RoleBook.photo(mc, "retreat-away");
                inspect(mc, "retreat");
            }
            case END -> {
                if (elapsed < 32) return;
                inspect(mc, ledger.name(round));
            }
            case STOP -> {
                if (elapsed < 25) return;
                check(report.equals(server(mc, p -> ledger.audit(p, "finish", restored, legacy))), "reading changed data");
                check((acks == 0) == restored, "unexpected swing history");
                done = true;
                System.out.println("ROLE_PASS mode=" + mode + " attempts=" + round + " wins=" + report.row().wins()
                        + " acks=" + acks + " guns=" + guns);
                mc.stop();
            }
        }
    }
}
