package test.local.absfield;

import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.neoforge.growth.TemperingEvents;
import com.abyssredemption.absmod.network.MasteryCue;
import com.abyssredemption.absmod.network.RelayCue;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.DefaultGunAttachments;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** A fresh world with one stationary opponent. Switch only via client hotbar and real attack/use inputs. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class FeedbackField {
    private static final long QUEST = 0x56D0715C1100004DL;
    private static final Role[] FINISH = {Role.BLADE, Role.BOW, Role.BLADE, Role.STAFF, Role.GUN};
    private static final int PERIOD = 203;
    private final String world = System.getProperty("absmod.feedbackField", "");
    private final List<RelayCue> events = new ArrayList<>();
    private final Set<Integer> bullets = new HashSet<>();
    private int age, damageEvents, gunEvents, earlyFrame = -1;
    private boolean launched, done;
    private String photo;
    private Husk target;

    public FeedbackField() {
        if (world.isEmpty()) return;
        check(world.matches("absmod-feedback-[0-9]+"), "wrong test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post event) -> {
            if (event.getEntity() == target && event.getNewDamage() > 0) {
                damageEvents++;
                if (event.getSource().getDirectEntity() instanceof EntityKineticBullet bullet) {
                    gunEvents++;
                    bullets.add(bullet.getId());
                }
            }
        });
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    private void setup(ServerPlayer player) {
        var level = player.serverLevel();
        for (var pos : BlockPos.betweenClosed(-6, 89, -6, 6, 89, 10))
            level.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
        player.teleportTo(level, .5, 90, .5, Set.of(), 0, 9);
        var bag = player.getInventory();
        bag.clearContent();
        for (var entry : List.of("blossom_staff", "blossom_bow", "meow_blade")) {
            bag.add(BuiltInRegistries.ITEM.getOptional(Petalweaver.id(entry)).orElseThrow().getDefaultInstance());
        }
        var gun = Petalweaver.id("blossom_gun");
        bag.setItem(3, GunItemBuilder.create().setId(gun).setCount(1).setAmmoCount(16)
                .setFireMode(FireMode.SEMI).putAllVirtualAttachment(DefaultGunAttachments.defaults(gun))
                .build(player.registryAccess()));
        bag.setItem(8, new ItemStack(Items.ARROW, 16));
        player.inventoryMenu.broadcastFullState();
        target = EntityType.HUSK.create(level);
        target.moveTo(.5, 90, 2.95, 180, 0);
        target.setNoAi(true);
        target.setPersistenceRequired();
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(500);
        check(level.addFreshEntity(target), "missing target");
    }

    private void verify(ServerPlayer player, int round) {
        var advancement = player.server.getAdvancements().get(Petalweaver.id("progression/feedback/relay"));
        var record = player.getAdvancements().getOrStartProgress(advancement);
        var actual = new HashSet<String>();
        record.getCompletedCriteria().forEach(actual::add);
        var expected = new HashSet<>(List.of("bow", "blade", "staff").subList(0, Math.min(3, round)));
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(player).orElseThrow();
        boolean quest = team.isCompleted(java.util.Objects.requireNonNull(file.getQuest(QUEST), "missing FTB quest"));
        boolean effect = switch (FINISH[round]) {
            case BLADE -> player.hasEffect(MobEffects.DAMAGE_RESISTANCE);
            case BOW -> target.hasEffect(MobEffects.GLOWING)
                    && target.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier() == 1;
            case STAFF -> player.getHealth() == 14;
            case GUN -> player.hasEffect(MobEffects.MOVEMENT_SPEED);
        };
        System.out.println("FIELD_RESULT relay=" + round + " role=" + FINISH[round] + " criteria=" + actual
                + " done=" + record.isDone() + " quest=" + quest + " effect=" + effect
                + " damageEvents=" + damageEvents + " gunEvents=" + gunEvents + " bullets=" + bullets.size());
        check(actual.equals(expected) && record.isDone() == (round >= 3) && quest == record.isDone(),
                "personal or FTB requirements");
        check(target.isAlive() && effect && MasteryCombat.cooldownTicks(player) == 0, "wrong effect or timer");
        if (round == 4) check(bullets.size() == 1 && gunEvents > 0, "not exactly one TaCZ bullet");
    }

    private void start(Minecraft mc) {
        check(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "existing world");
        launched = true;
        System.out.println("FIELD_PLAN feedback=2");
        mc.options.pauseOnLostFocus = false;
        mc.getWindow().setFramerateLimit(60);
        mc.getWindow().setWindowed(960, 720);
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        var original = TemperingEvents.receive;
        TemperingEvents.receive = packet -> {
            original.accept(packet);
            check(!(packet instanceof MasteryCue), "training enemy credited a defeat");
            if (packet instanceof RelayCue relay) {
                events.add(relay);
                if (relay.recovering()) earlyFrame = age + 8;
                System.out.println("FIELD_RELAY role=" + relay.role() + " recovery=" + relay.recovering()
                        + " tick=" + relay.serverTick() + " target=" + relay.targetId());
            }
        };
        mc.createWorldOpenFlows().createFreshLevel(world,
                new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.EASY, false, new GameRules(),
                        WorldDataConfiguration.DEFAULT), new WorldOptions(10976L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static void use(Minecraft mc, boolean draw) {
        if (draw) mc.options.keyUse.setDown(true);
        check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "use failed");
    }

    private static void fireBow(Minecraft mc) {
        check(mc.player.getTicksUsingItem() >= 20, "short draw " + mc.player.getTicksUsingItem());
        mc.options.keyUse.setDown(false);
        mc.gameMode.releaseUsingItem(mc.player);
    }

    private void round(Minecraft mc, ServerPlayer player, int index, int tick) {
        var role = FINISH[index];
        var me = mc.player;
        var server = player.server;
        var bag = me.getInventory();
        boolean arrowFirst = role == Role.STAFF;
        if (tick == 0) {
            events.clear();
            server.submit(() -> {
                player.setGameMode(index == 0 ? GameType.CREATIVE : index == 3 ? GameType.ADVENTURE : GameType.SURVIVAL);
                if (index == 3) player.setHealth(12);
            }).join();
            bag.selected = arrowFirst ? 1 : 0;
            me.setXRot(9);
            me.setYRot(0);
        }
        if (tick == 6 && arrowFirst) use(mc, true);
        if (tick == 31) {
            if (arrowFirst) fireBow(mc);
            else use(mc, false);
        }
        if (tick == 39) photo = index + "-open";
        if (tick == 41) me.setYRot(90);
        if (tick == 44) photo = index + "-away";
        if (tick == 46) {
            me.setYRot(0);
            bag.selected = switch (role) { case STAFF -> 0; case BOW -> 1; case BLADE -> 2; case GUN -> 3; };
        }
        if (tick == 53) photo = index + "-switch";
        if (role == Role.BOW && tick == 55) use(mc, true);
        if (tick == 72) {
            if (role == Role.BLADE) mc.options.keyAttack.setDown(true);
            if (role == Role.STAFF) use(mc, false);
        }
        if (tick == 76 && role == Role.BLADE) mc.options.keyAttack.setDown(false);
        if (tick == 79 && role == Role.BOW) fireBow(mc);
        if (tick == 82 && role == Role.GUN) {
            var op = IClientPlayerGunOperator.fromLocalPlayer(me);
            System.out.println("FIELD_SHOT " + op.shoot());
        }
        if (age == earlyFrame) photo = index + "-early";
        if (tick == 95) {
            check(events.size() == 2 && events.getFirst().role() == (arrowFirst ? Role.BOW : Role.STAFF)
                    && !events.getFirst().recovering() && events.getLast().role() == role && events.getLast().recovering()
                    && events.getFirst().targetId().equals(events.getLast().targetId()), "wrong relay " + events);
            server.submit(() -> verify(player, index)).join();
        }
        if (tick == 110) photo = index + "-cooling";
        if (tick == 114 && index == 1) bag.selected = 0;
        if (tick == 120 && index == 1) use(mc, false);
        if (tick == 147) photo = index + "-late";
        if (tick == 194) {
            check(events.size() == 2, "cooldown bypass or extra hit");
            photo = index + "-expired";
        }
    }

    private void frame(RenderFrameEvent.Post event) {
        if (photo == null || done) return;
        var mc = Minecraft.getInstance();
        if (mc.screen != null || mc.getOverlay() != null) return;
        System.out.println("FIELD_FRAME photo=" + photo + " soft=" + CombatVisuals.conservative()
                + " tick=" + mc.level.getGameTime());
        Screenshot.grab(mc.gameDirectory, photo + ".png", mc.getMainRenderTarget(), ignored -> {});
        photo = null;
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) start(mc);
            if (!launched || done || mc.level == null || mc.player == null || mc.screen != null
                    || mc.getOverlay() != null || mc.gameMode == null) return;
            var server = mc.getSingleplayerServer();
            var player = server.getPlayerList().getPlayer(mc.player.getUUID());
            if (player == null) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            if (++age == 26) server.submit(() -> setup(player)).join();
            // Keep a record of the initial toast stack; play the encounter after the equip notices settle.
            if (age == 119) photo = "0-notices";
            int elapsed = age - 426;
            if (elapsed < 0) return;
            if (elapsed < PERIOD * FINISH.length) round(mc, player, elapsed / PERIOD, elapsed % PERIOD);
            else {
                done = true;
                System.out.println("FIELD_PASS feedback relays=5 criteria=3 bullets=1");
                mc.stop();
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("FIELD_FAIL feedback tick=" + age + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
