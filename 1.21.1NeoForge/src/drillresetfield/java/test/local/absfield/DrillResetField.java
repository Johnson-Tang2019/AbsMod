package test.local.absfield;

import static test.local.absfield.DrillWorld.*;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.combat.BladePractice;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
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
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/** The same down state crosses screens and dimension changes. Only down() creates a new attack click. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class DrillResetField {
    private enum Test { HURT, MENU, RELOAD, REMOVED, TRAVEL, FAST }
    private enum Phase {
        READY, DARK, REFUSED, TARGETING, ENTER, AIM, DRAW, BLOCK, INTERRUPT, AWAY, RETURN, WATCH,
        UP, FRESH, NEXT, SETTLE, FIVE, EXTRA, FOOTWORK, EXIT, DIRTPREP, MINE, NORMAL, HIT, FINISH
    }
    private final Minecraft mc = Minecraft.getInstance();
    private final String world = System.getProperty("absmod.drillReset", "");
    private final DrillWorld setup = new DrillWorld();
    private final Set<UUID> ids = new HashSet<>();
    private Phase phase = Phase.READY;
    private Test test = Test.HURT;
    private boolean started, done, open, hold, sawMenu, mining;
    private int tick, since, acks, opens, closes, overlays, reasserted, presses, releases;
    private volatile int dark, hurt, attacks, broken;
    private long generation, watchStart;
    private CompletableFuture<Void> reload;
    private String error;

    public DrillResetField() {
        if (world.isEmpty()) return;
        check(world.matches("absmod-drillreset-[0-9]+"), "unexpected save name");
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((ClientTickEvent.Pre event) -> {
            if (hold && !done && !mc.options.keyAttack.isDown()) {
                mc.options.keyAttack.setDown(true);
                ++reasserted;
            }
        });
        bus.addListener(EventPriority.LOWEST, this::post);
        bus.addListener((LivingDamageEvent.Post event) -> {
            if (event.getNewDamage() <= 0) return;
            if (event.getEntity() instanceof ServerPlayer) ++hurt;
            if (event.getSource().getEntity() instanceof ServerPlayer) ++attacks;
        });
        bus.addListener((PlayerInteractEvent.RightClickBlock event) -> {
            if (event.getEntity() instanceof ServerPlayer && TARGET.equals(event.getPos())
                    && event.getItemStack().is(sword("dark_meow_blade").getItem())) ++dark;
        });
        bus.addListener((BlockEvent.BreakEvent event) -> {
            if (event.getPlayer() instanceof ServerPlayer && DIRT.equals(event.getPos())
                    && event.getState().is(Blocks.DIRT)) ++broken;
        });
    }

    private void launch() {
        check(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "existing save");
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(1152, 768);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(731L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void observe() {
        var mode = ClientPayloadBridge.practice;
        ClientPayloadBridge.practice = packet -> {
            mode.accept(packet);
            if (packet.open() == open || !packet.anchor().equals(TARGET) || packet.slot() != 0)
                error = "unexpected practice acknowledgement " + packet;
            open = packet.open();
            if (open) ++opens; else ++closes;
        };
        var swing = ClientPayloadBridge.swing;
        ClientPayloadBridge.swing = packet -> {
            swing.accept(packet);
            boolean permitted = switch (phase) {
                case DRAW, FIVE -> open;
                case FRESH, HIT -> !open;
                default -> false;
            };
            if (!permitted || !hold || !ids.add(packet.attackId()) || ++acks > (phase == Phase.FIVE ? 5 : 1)
                    || packet.style() != BladeSwingStyle.NORMAL || packet.origin().slot() != 0
                    || packet.intervalTicks() > 4.01f || packet.intervalTicks() <= 0)
                error = "unexpected swing " + phase + " " + packet;
            System.out.println("DRILL_ACK " + test + " " + phase + " id=" + packet.attackId()
                    + " interval=" + packet.intervalTicks() + " at=" + packet.startedTick());
            if (phase == Phase.FRESH || phase == Phase.HIT) up();
        };
    }

    private <T> T server(Function<ServerPlayer, T> function) {
        var game = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return game.submit(() -> function.apply(game.getPlayerList().getPlayer(id))).orTimeout(24, TimeUnit.SECONDS).join();
    }

    private void run(Consumer<ServerPlayer> action) {
        server(p -> { action.accept(p); return true; });
    }

    private void next(Phase next) {
        phase = next;
        since = tick;
        System.out.println("DRILL_PHASE " + test + " " + next + " tick=" + tick);
    }

    private void down(Phase next) {
        check(!hold && !mc.options.keyAttack.isDown(), "missing release");
        acks = 0;
        ++presses;
        hold = true;
        mc.options.keyAttack.setDown(true);
        KeyMapping.click(mc.options.keyAttack.getKey());
        next(next);
    }

    private void up() {
        check(hold, "extra release");
        ++releases;
        hold = false;
        mc.options.keyAttack.setDown(false);
    }

    private void aim(boolean block) {
        var eye = mc.player.getEyePosition();
        double dx = .5 - eye.x, dz = .5 - eye.z;
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float) Math.toDegrees(Math.atan2(eye.y - (block ? 100.5 : 101.6), Math.hypot(dx, dz))));
    }

    private boolean target() {
        return mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && hit.getBlockPos().equals(TARGET);
    }

    private boolean facing() {
        return mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Husk && server(setup::aimed);
    }

    private void use() {
        check(target(), "no target under crosshair");
        mc.options.keyUse.setDown(true);
        KeyMapping.click(mc.options.keyUse.getKey());
    }

    private void photo(String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void post(ClientTickEvent.Post event) {
        if (done) return;
        try {
            if (!started && mc.screen instanceof TitleScreen) launch();
            if (!started || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || tick == 0 && (mc.player.tickCount < 40 || mc.screen != null)) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            var game = mc.getSingleplayerServer();
            check(!game.isPublished() && world.equals(game.getWorldData().getLevelName())
                    && game.getPlayerCount() == 1, "wrong server");
            check(error == null, error);
            check(++tick < 2600 && tick - since < 440, "phase timeout");
            check(attacks == 0 || phase == Phase.HIT || phase == Phase.FINISH, "damage before positive control");
            if (tick == 1) {
                observe();
                run(setup::setup);
            }
            mc.options.keyUse.setDown(false);
            if (mc.getOverlay() != null) {
                if (reload != null && phase == Phase.INTERRUPT) ++overlays;
                return;
            }
            if (mc.screen != null) {
                if (test == Test.MENU && phase == Phase.INTERRUPT && mc.screen instanceof InventoryScreen) {
                    sawMenu = true;
                    if (tick - since >= 9) mc.screen.onClose();
                }
                return;
            }
            if (!mc.isPaused() && tick >= 45) play(tick - since);
        } catch (Throwable ex) {
            done = true;
            mc.options.keyAttack.setDown(false);
            System.out.println("FIELD_FAIL drillreset test=" + test + " phase=" + phase + " tick=" + tick
                    + " open=" + open + " hold=" + hold + " acks=" + acks + " error=" + ex);
            ex.printStackTrace();
            mc.stop();
        }
    }

    private void interrupt() {
        next(Phase.INTERRUPT);
        switch (test) {
            case HURT -> run(p -> {
                float hp = p.getHealth();
                check(p.hurt(p.damageSources().generic(), 2) && p.getHealth() < hp, "no real damage");
            });
            case MENU -> KeyMapping.click(mc.options.keyInventory.getKey());
            case RELOAD -> {
                generation = BladeMotionPlayer.generation();
                reload = mc.reloadResourcePacks();
            }
            case REMOVED -> run(p -> check(p.level().removeBlock(TARGET, false), "target removal"));
            case TRAVEL -> {
                run(p -> { setup.remove(p); travel(p, true); });
                next(Phase.AWAY);
            }
            case FAST -> throw new AssertionError();
        }
    }

    private void play(int elapsed) {
        var keys = mc.options;
        switch (phase) {
            case READY -> {
                check(mc.player.onGround() && BladeCombatClient.isAvailable() && BladeMotionPlayer.isReady(), "not ready");
                aim(true);
                KeyMapping.click(keys.keyHotbarSlots[1].getKey());
                next(Phase.DARK);
            }
            case DARK -> {
                if (elapsed < 8 || !target()) return;
                check(mc.player.getMainHandItem().is(sword("dark_meow_blade").getItem()), "missing dark blade");
                use();
                next(Phase.REFUSED);
            }
            case REFUSED -> {
                if (elapsed < 14) return;
                check(dark > 0 && opens == 0 && !open && server(BladePractice::snapshot) == null, "dark gate");
                System.out.println("DRILL_DARK attempts=" + dark + " opened=0");
                KeyMapping.click(keys.keyHotbarSlots[0].getKey());
                next(Phase.TARGETING);
            }
            case TARGETING -> {
                if (elapsed < 8 || !target()) return;
                run(p -> setup.unchanged(p, 0));
                use();
                next(Phase.ENTER);
            }
            case ENTER -> {
                if (elapsed < 8 || !open) return;
                var s = server(BladePractice::snapshot);
                check(s != null && s.lesson().equals("draw") && s.cuts() == 0, "wrong lesson " + s);
                aim(false);
                next(Phase.AIM);
            }
            case AIM -> {
                if (elapsed < 9 || mc.hitResult.getType() != HitResult.Type.MISS) return;
                down(Phase.DRAW);
            }
            case DRAW -> {
                if (acks < 1) return;
                var s = server(BladePractice::snapshot);
                check(open && s != null && s.cuts() == 1 && !s.settling(), "no first cut");
                if (test == Test.FAST) {
                    up();
                    next(Phase.SETTLE);
                } else {
                    run(setup::spawn);
                    next(Phase.BLOCK);
                }
            }
            case BLOCK -> {
                if (elapsed < 6 || !facing()) return;
                check(hold && open && keys.keyAttack.isDown(), "unexpected release");
                interrupt();
            }
            case AWAY -> {
                if (mc.level.dimension() != Level.NETHER || open || !mc.player.onGround()) return;
                check(server(BladePractice::snapshot) == null && keys.keyAttack.isDown(), "travel did not abort");
                aim(false);
                next(Phase.RETURN);
            }
            case RETURN -> {
                if (elapsed < 20) return;
                check(mc.level.dimension() == Level.NETHER && keys.keyAttack.isDown()
                        && mc.hitResult.getType() == HitResult.Type.MISS, "not holding in nether");
                photo("nether");
                run(p -> { travel(p, false); setup.spawn(p); });
                next(Phase.INTERRUPT);
            }
            case INTERRUPT -> {
                if (test == Test.RELOAD) {
                    if (!reload.isDone()) return;
                    reload.join();
                    check(overlays > 0 && BladeMotionPlayer.generation() > generation
                            && BladeMotionPlayer.isReady(), "reload missing");
                }
                if (elapsed < 6 || open || mc.level.dimension() != Level.OVERWORLD || !mc.player.onGround()
                        || !facing() || server(BladePractice::snapshot) != null) return;
                check(switch (test) {
                    case HURT -> hurt == 1;
                    case MENU -> sawMenu;
                    case REMOVED -> mc.level.isEmptyBlock(TARGET);
                    default -> true;
                }, "missing interruption");
                watchStart = server(p -> p.level().getGameTime());
                next(Phase.WATCH);
            }
            case WATCH, EXTRA -> {
                check(hold && keys.keyAttack.isDown() && !mc.gameMode.isDestroying(), "held key was released");
                if (phase == Phase.EXTRA && watchStart == -1) {
                    if (!facing()) return;
                    watchStart = server(p -> p.level().getGameTime());
                }
                check(facing() && open == (phase == Phase.EXTRA), "lost target");
                long duration = server(p -> p.level().getGameTime()) - watchStart;
                if (duration < 22) return;
                photo(test.name().toLowerCase(java.util.Locale.ROOT));
                if (phase == Phase.EXTRA) {
                    var state = server(BladePractice::snapshot);
                    check(state != null && state.lesson().equals("chain") && state.cuts() == 5, "chain spill");
                } else check(server(BladePractice::snapshot) == null, "session restored while held");
                run(p -> {
                    setup.remove(p);
                    if (test == Test.REMOVED) p.level().setBlockAndUpdate(TARGET, Blocks.TARGET.defaultBlockState());
                });
                System.out.println("DRILL_SAFE " + test + " ticks=" + duration + " cuts=" + acks + " damage=0 hp=80");
                up();
                next(test == Test.FAST ? Phase.FOOTWORK : Phase.UP);
            }
            case UP -> {
                if (elapsed < 9 || mc.hitResult.getType() != HitResult.Type.MISS) return;
                run(p -> setup.unchanged(p, 0));
                down(Phase.FRESH);
            }
            case FRESH -> {
                if (acks != 1) return;
                check(!hold, "fresh attack did not release");
                next(Phase.NEXT);
            }
            case NEXT -> {
                if (elapsed < 32) return;
                run(p -> setup.unchanged(p, 0));
                test = Test.values()[test.ordinal() + 1];
                aim(true);
                next(Phase.TARGETING);
            }
            case SETTLE, FOOTWORK -> {
                if (elapsed < 35) return;
                var s = server(BladePractice::snapshot);
                if (s == null || s.settling()) return;
                if (phase == Phase.SETTLE) {
                    check(s.lesson().equals("chain") && !keys.keyAttack.isDown(), "missing chain");
                    down(Phase.FIVE);
                } else {
                    check(s.lesson().equals("step"), "missing step");
                    aim(true);
                    next(Phase.EXIT);
                }
            }
            case FIVE -> {
                if (acks < 5) return;
                run(setup::spawn);
                watchStart = -1;
                next(Phase.EXTRA);
            }
            case EXIT -> {
                if (elapsed < 8 || !target()) return;
                use();
                next(Phase.DIRTPREP);
            }
            case DIRTPREP -> {
                if (elapsed < 10 || open) return;
                run(p -> {
                    setup.unchanged(p, 3);
                    check(p.level().setBlockAndUpdate(DIRT, Blocks.DIRT.defaultBlockState()), "dirt");
                });
                aim(false);
                next(Phase.MINE);
            }
            case MINE -> {
                if (!hold) {
                    if (elapsed < 8 || !(mc.hitResult instanceof BlockHitResult block)
                            || !block.getBlockPos().equals(DIRT) || block.getType() != HitResult.Type.BLOCK) return;
                    check(mc.mouseHandler.isMouseGrabbed(), "vanilla mining needs mouse capture");
                    down(Phase.MINE);
                    return;
                }
                if (mc.gameMode.isDestroying() && !mining) {
                    mining = true;
                    photo("mining");
                }
                if (broken != 1 || !mc.level.isEmptyBlock(DIRT)) return;
                up();
                check(mining && server(p -> p.level().isEmptyBlock(DIRT)
                        && p.getMainHandItem().getDamageValue() == 2), "native mining failed");
                run(setup::spawn);
                next(Phase.NORMAL);
            }
            case NORMAL -> {
                if (elapsed < 12 || !facing()) return;
                check(attacks == 0 && !open && !mc.gameMode.isDestroying(), "early attack");
                down(Phase.HIT);
            }
            case HIT -> {
                if (acks == 1 && attacks == 1) next(Phase.FINISH);
            }
            case FINISH -> {
                if (elapsed < 24) return;
                check(opens == 6 && closes == 6 && attacks == 1 && broken == 1 && hurt == 1 && !hold
                        && releases == presses && server(setup::health) < 80, "bad controls");
                System.out.println("FIELD_PASS drillreset opens=" + opens + " closes=" + closes + " attacks="
                        + attacks + " breaks=" + broken + " hurt=" + hurt + " presses=" + presses
                        + " releases=" + releases + " reasserted=" + reasserted + " overlay=" + overlays);
                done = true;
                mc.stop();
            }
        }
    }
}
