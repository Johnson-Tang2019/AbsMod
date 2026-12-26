package test.local.absfield;

import static test.local.absfield.FirstStepsAudit.*;

import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import java.nio.file.Files;
import java.util.function.Function;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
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
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** New survival player, vanilla crafting slots, regular input, real mobs and paid workshop visits. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class FirstStepsField {
    private enum Phase { SETUP, TABLE, BUILD, START, FIGHT, COLLECT, HEART, TEMPER, RETURN, BOOK, END }

    // Pairs of vanilla crafting menu slot numbers: source, destination. One unit per occupied grid cell.
    private static final int[][] GRIDS = {
            {10, 2, 10, 5, 11, 8},
            {37, 5, 12, 2, 12, 4, 12, 6, 12, 8, 13, 1, 14, 9},
            {12, 2, 12, 4, 12, 6, 12, 8, 15, 5, 13, 1}
    };
    private static final String[] CRAFTS = {"01-diamond-sword", "02-meow-blade", "03-resonance-heart"};
    private final FirstStepsAudit audit = new FirstStepsAudit();
    private final String world = System.getProperty("absmod.firstStepsField", "");
    private boolean launched, done, pressed, targetSeen;
    private int t, stage, ingredient, preview, round, entityId, rank;
    private Phase phase = Phase.SETUP;
    private QuestScreen quests;

    public FirstStepsField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-first-steps-[0-9]+"), "invalid session");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) {
                check(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "save exists");
                check(mc.getLanguageManager().getSelected().equals("zh_cn"), "expected Chinese locale");
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.getWindow().setWindowed(1320, 816);
                launched = true;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                        false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(18744L, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
            }
            var game = mc.getSingleplayerServer();
            if (!launched || mc.player == null || mc.level == null || game == null || mc.player.tickCount < 50
                    || phase == Phase.SETUP && mc.screen != null) return;
            check(game.getWorldData().getLevelName().equals(world) && !game.isPublished()
                    && game.getPlayerCount() == 1 && mc.player.isAlive(), "unexpected world state");
            check(++t < 360, "stage timed out");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            run(mc);
        } catch (Throwable error) {
            done = true;
            mc.options.keyAttack.setDown(false);
            mc.options.keyShift.setDown(false);
            System.out.println("FIELD_FAIL first_steps phase=" + phase + " round=" + round + " tick=" + t
                    + " craft=" + stage + "/" + ingredient + " screen=" + mc.screen + " error=" + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    private static <T> T server(Minecraft mc, Function<ServerPlayer, T> operation) {
        var game = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return game.submit(() -> operation.apply(game.getPlayerList().getPlayer(id))).join();
    }

    private void next(Phase phase) {
        this.phase = phase;
        t = 0;
    }

    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void run(Minecraft mc) {
        var me = mc.player;
        switch (phase) {
            case SETUP -> {
                server(mc, p -> { audit.setup(p); return null; });
                next(Phase.TABLE);
            }
            case TABLE -> {
                if (t == 18) {
                    check(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(TABLE), "workbench aim");
                    KeyMapping.click(mc.options.keyUse.getKey());
                }
                if (mc.screen instanceof CraftingScreen && t > 28) next(Phase.BUILD);
            }
            case BUILD -> craft(mc);
            case START -> {
                if (t == 10) {
                    check(mc.screen == null && me.getMainHandItem().is(item("meow_blade")), "missing crafted blade");
                    server(mc, p -> { audit.afterCraft(p); return null; });
                    encounter(mc);
                }
            }
            case FIGHT -> fight(mc);
            case COLLECT -> {
                if (t == 7) {
                    if (round == 5 || FULL && server(mc, p -> audit.triggered()))
                        check(me.hasEffect(MobEffects.MOVEMENT_SPEED), "speed missing from client");
                    capture(mc, "05-kill-" + round);
                }
                // Leave the orbs to the vanilla attraction, pickup and level calculation.
                if (t >= 34 && me.totalExperience == round * 5) {
                    server(mc, p -> { audit.kill(p, round); return null; });
                    if (round == ROUNDS) next(Phase.BOOK);
                    else if (rank + 1 < REQUIREMENTS.length && round == REQUIREMENTS[rank + 1]) next(Phase.HEART);
                    else encounter(mc);
                }
            }
            case HEART -> {
                if (t == 1) {
                    me.setXRot(-12);
                    KeyMapping.click(mc.options.keyHotbarSlots[1].getKey());
                }
                if (t == 7) mc.options.keyShift.setDown(true);
                if (t == 13) {
                    check(me.getMainHandItem().is(item("resonance_heart")) && me.isShiftKeyDown()
                            && mc.hitResult.getType() == HitResult.Type.MISS, "expected sneaking use in air");
                    KeyMapping.click(mc.options.keyUse.getKey());
                }
                if (t == 17) mc.options.keyShift.setDown(false);
                if (t > 21 && mc.screen instanceof TemperingScreen) next(Phase.TEMPER);
            }
            case TEMPER -> temper(mc);
            case RETURN -> {
                if (t == 2) KeyMapping.click(mc.options.keyHotbarSlots[0].getKey());
                if (t == 15) {
                    check(mc.screen == null && me.getMainHandItem().is(item("meow_blade"))
                            && (rank > 1 || !me.hasEffect(MobEffects.MOVEMENT_SPEED)), "unexpected post-payment state");
                    encounter(mc);
                }
            }
            case BOOK -> {
                if (t == 2) quests = ClientQuestFile.openGui();
                if (t == 9) quests.selectChapter(ClientQuestFile.getInstance().getChapter(0x1C4E810187B7DDC2L));
                if (t == 16) quests.addZoom((16 - quests.getZoom()) / 4.0);
                if (t == 21) quests.questPanel.scrollTo(-5, -.5);
                if (t == 33) capture(mc, "08-tasks");
                if (t == 39) quests.viewQuest(ClientQuestFile.getInstance().getQuest(OPEN + (FULL ? 6 : 3)));
                if (t == 55) {
                    check(mc.screen != null && quests != null, "quest page missing");
                    capture(mc, FULL ? "09-rank-three" : "09-awaken");
                    next(Phase.END);
                }
            }
            case END -> {
                if (t == 24) {
                    done = true;
                    System.out.println("FIELD_PASS first_steps kills=" + round + " rank=" + rank
                            + " art=2 ftb=" + (FULL ? 6 : 4));
                    mc.stop();
                }
            }
        }
    }

    private static void slot(Minecraft mc, CraftingMenu menu, int index, int button) {
        mc.gameMode.handleInventoryMouseClick(menu.containerId, index, button, ClickType.PICKUP, mc.player);
    }

    private void craft(Minecraft mc) {
        var menu = ((CraftingScreen) mc.screen).getMenu();
        if (ingredient < GRIDS[stage].length) {
            if (t % 3 != 0) return;
            int from = GRIDS[stage][ingredient++];
            int dest = GRIDS[stage][ingredient++];
            check(menu.getCarried().isEmpty() && menu.getSlot(from).hasItem() && !menu.getSlot(dest).hasItem(),
                    "unexpected crafting slots");
            slot(mc, menu, from, 0);
            slot(mc, menu, dest, 1);
            if (!menu.getCarried().isEmpty()) slot(mc, menu, from, 0);
            return;
        }
        var output = stage == 0 ? Items.DIAMOND_SWORD : item(stage == 1 ? "meow_blade" : "resonance_heart");
        int hotbar = stage == 2 ? 38 : 37;
        if (preview < 10) {
            if (!menu.getSlot(0).getItem().is(output)) return;
            if (++preview == 6) capture(mc, CRAFTS[stage]);
            if (preview == 10) {
                check(!menu.getSlot(hotbar).hasItem(), "destination occupied");
                slot(mc, menu, 0, 0);
                slot(mc, menu, hotbar, 0);
            }
            return;
        }
        if (++preview < 18) return;
        check(menu.getCarried().isEmpty() && menu.getSlot(hotbar).getItem().is(output), "output not held");
        for (int i = 0; i <= 9; ++i) check(!menu.getSlot(i).hasItem(), "unused crafting cell " + i);
        ingredient = preview = 0;
        if (++stage == GRIDS.length) {
            mc.screen.onClose();
            next(Phase.START);
        }
    }

    private void encounter(Minecraft mc) {
        ++round;
        entityId = server(mc, audit::spawn);
        pressed = targetSeen = false;
        next(Phase.FIGHT);
    }

    private void fight(Minecraft mc) {
        var me = mc.player;
        check(mc.screen == null && me.getMainHandItem().is(item("meow_blade")), "interrupted combat");
        var target = mc.level.getEntity(entityId);
        if (target instanceof LivingEntity mob && mob.isAlive()) {
            targetSeen = true;
            var dir = mob.position().add(0, 1.28, 0).subtract(me.getEyePosition());
            me.setYRot((float) Math.toDegrees(Math.atan2(-dir.x, dir.z)));
            me.setXRot((float) -Math.toDegrees(Math.atan2(dir.y, dir.horizontalDistance())));
            if (round == 1 && t == 12) capture(mc, "04-approach");
            if (me.distanceTo(mob) < 2.85) pressed = true;
            mc.options.keyAttack.setDown(pressed);
            return;
        }
        mc.options.keyAttack.setDown(false);
        if (targetSeen && pressed && WeaponMastery.read(me.getMainHandItem()).points() == round) next(Phase.COLLECT);
    }

    private static void click(TemperingScreen screen, int x, int y) {
        check(screen.mouseClicked(screen.getGuiLeft() + x, screen.getGuiTop() + y, 0), "button disabled");
    }

    private void temper(Minecraft mc) {
        var screen = (TemperingScreen) mc.screen;
        var menu = screen.getMenu();
        if (t == 5) {
            ++rank;
            check(menu.position() == 0 && menu.check(false, 2) == TemperingMenu.State.READY,
                    "client did not recognize original weapon");
            server(mc, p -> { audit.beforePay(p); return null; });
            click(screen, 34, 73);
            click(screen, 136, 99);
        }
        String suffix = rank == 1 ? "" : "-" + rank;
        if (t == 15) capture(mc, "06-ready" + suffix);
        if (t == 21) {
            // A second real click before server feedback must never charge for a second transaction.
            click(screen, 232, 198);
            click(screen, 232, 198);
        }
        if (t == 39) {
            check(menu.done() && WeaponMastery.read(menu.weapon()).equals(new WeaponMastery.Progress(round, round, rank, 2)),
                    "incorrect client mastery");
            server(mc, p -> { audit.paid(p); return null; });
            capture(mc, "07-tempered" + suffix);
        }
        if (t == 46) {
            click(screen, 232, 198);
            next(Phase.RETURN);
        }
    }
}
