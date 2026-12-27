package test.local.absfield;

import static test.local.absfield.UpgradeChecks.*;

import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.neoforge.arsenal.PetalGuns;
import com.abyssredemption.absmod.neoforge.arsenal.PetalUpgradePayload;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.inventory.GunSmithTableMenu;
import com.tacz.guns.util.DefaultGunAttachments;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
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
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Scripted integration checks against a packaged release and the actual optional TaCZ integration. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class MasteryField {
    private enum Phase {
        SETUP, FIRST, SECOND, EARN, TEMPER, RANKED, SWAP, DARK_BLADE, HEAL, FULL, SHORT, AMBIGUOUS, REMOVED,
        DUMMY, PASSIVE, TRAINING, CANCELLED, SPLASH, STRONGER, GUN, DAY_GUN, BENCH, CHAMPION, UPGRADE, SAVE
    }

    private final String world = System.getProperty("absmod.masteryField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.masteryReopen");
    private final boolean resonance = Boolean.getBoolean("absmod.masteryResonance");
    private final boolean arsenal = Boolean.getBoolean("absmod.masteryArsenal");
    private final GunBranchChecks branches = arsenal ? new GunBranchChecks() : null;
    private final ResonanceChecks blades = new ResonanceChecks();
    private final Path snapshot = Path.of("mastery-snapshot.txt");
    private final Path cooldown = Path.of("mastery-cooldown.txt");
    private long activatedAt, readyAt;
    private volatile boolean launched, done, slash, shoot, bench;
    private int frames, menuStep;
    private Phase phase = Phase.SETUP;
    private int age, deaths, arrows, bullets, repeats;
    private Mob target, splash;
    private ItemStack blade, staff, bow, gun, dark, decoy, darkBlade, dayGun;
    private ServerPlayer owner;

    public MasteryField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-mastery-[0-9]+"), "invalid test world");
        NeoForge.EVENT_BUS.addListener(this::client);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::shot);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, this::swap);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::death);
    }

    private void client(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done) {
            mc.options.keyAttack.setDown(false);
            if (++frames > 15) mc.stop();
            return;
        }
        if (!launched && mc.screen instanceof TitleScreen) {
            check(Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)) == reopen, "unexpected save");
            launched = true;
            if (Boolean.getBoolean("absmod.masteryFeedback")) observeFeedback();
            mc.options.pauseOnLostFocus = false;
            mc.getWindow().setFramerateLimit(30);
            mc.getWindow().setWindowed(940, 600);
            mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
            if (reopen) {
                mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("test save missing"); });
            } else {
                mc.createWorldOpenFlows().createFreshLevel(world,
                        new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.EASY, false,
                                new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(15927L, false, false),
                        lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
            }
        }
        if (reopen && mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen warning
                && warning.getTitle().equals(net.minecraft.network.chat.Component.translatable("selectWorld.backupQuestion.experimental"))) {
            for (var child : List.copyOf(warning.children())) {
                if (child instanceof net.minecraft.client.gui.components.Button button && button.getMessage().getString()
                        .equals(net.minecraft.network.chat.Component.translatable("selectWorld.backupJoinSkipButton").getString())) {
                    button.onPress();
                    return;
                }
            }
        }
        var me = mc.player;
        if (!launched || me == null || mc.level == null || reopen) return;
        if (bench && me.containerMenu instanceof GunSmithTableMenu table) {
            if (arsenal) {
                branches.client(me, table);
                return;
            }
            var current = PetalGuns.source(me.getInventory().getItem(3));
            if (menuStep == 0 && Petalweaver.id("blossom_gun").equals(current)) {
                var request = new PetalUpgradePayload(table.containerId, 3, current, true);
                PacketDistributor.sendToServer(request);
                PacketDistributor.sendToServer(request);
                menuStep++;
            } else if (menuStep == 1 && Petalweaver.id("dark_blossom_gun").equals(current)) {
                PacketDistributor.sendToServer(new PetalUpgradePayload(table.containerId, 3, current, false));
                menuStep++;
            }
        }
        if (mc.screen != null) return;
        me.setYRot(0);
        me.setXRot(8);
        if (!mc.isWindowActive() && (slash || shoot)) mc.setWindowActive(true);
        mc.options.keyAttack.setDown(slash && me.getMainHandItem().getItem() instanceof MeowBladeItem);
        if (shoot && Petalweaver.owns(PetalGuns.source(me.getMainHandItem()))) {
            IClientPlayerGunOperator.fromLocalPlayer(me).shoot();
        }
    }

    /** Record the exact owner-facing packets before the HUD can hide invalid or duplicate notifications. */
    private void observeFeedback() {
        var original = com.abyssredemption.absmod.neoforge.growth.TemperingEvents.receive;
        com.abyssredemption.absmod.neoforge.growth.TemperingEvents.receive = packet -> {
            original.accept(packet);
            var mc = Minecraft.getInstance();
            check(mc.player != null && mc.player.getId() == packet.owner()
                    && mc.level.dimension().location().equals(packet.dimension()), "wrong feedback recipient");
            if (packet instanceof com.abyssredemption.absmod.network.MasteryCue cue) {
                System.out.println("MASTERY_HIT role=" + cue.role() + " tick=" + cue.serverTick()
                        + " gain=" + cue.gain() + " points=" + cue.points() + " ticks=" + cue.cooldown()
                        + " trigger=" + cue.triggered());
            } else if (packet instanceof com.abyssredemption.absmod.network.CombatFeedback.Recovery sync) {
                System.out.println("MASTERY_TIMER tick=" + sync.serverTick() + " ticks=" + sync.ticks());
            } else if (packet instanceof com.abyssredemption.absmod.network.CombatFeedback.Burst burst) {
                System.out.println("MASTERY_BURST tick=" + burst.serverTick() + " aura=" + burst.aura());
            }
        };
    }

    private void shot(EntityJoinLevelEvent event) {
        if (owner == null || event.getLevel() != owner.level()) return;
        if (event.getEntity() instanceof AbstractArrow arrow && arrow.getOwner() == owner) arrows++;
        if (event.getEntity() instanceof EntityKineticBullet bullet && bullet.getOwner() == owner) {
            bullets++;
            shoot = false;
        }
    }

    private void death(LivingDeathEvent event) {
        if (owner == null || event.getEntity() != target || event.getSource().getEntity() != owner) return;
        deaths++;
        var source = event.getSource().getDirectEntity();
        System.out.println("FIELD_KILL phase=" + phase + " direct=" + source.getClass().getSimpleName()
                + " entityId=" + source.getId() + " count=" + deaths);
        if (phase == Phase.CANCELLED) {
            event.setCanceled(true);
            target.setHealth(1);
        }
        // This one extra notification probes duplicate delivery only after an actual arrow has killed its victim.
        if (phase == Phase.FULL && repeats == 0) {
            repeats++;
            NeoForge.EVENT_BUS.post(new LivingDeathEvent(target, event.getSource()));
        }
    }

    /** Simulate another mod changing equipment before the LOWEST death listener runs. */
    private void swap(LivingDeathEvent event) {
        if (phase != Phase.SWAP || target != event.getEntity() || event.getSource().getEntity() != owner) return;
        check(owner.getMainHandItem() == blade, "expected original blade before substitution");
        decoy = item("meow_blade");
        owner.getInventory().setItem(0, decoy);
        owner.getInventory().setItem(4, blade);
        slash = false;
    }

    private void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (done || !launched || !server.getWorldData().getLevelName().equals(world) || server.getPlayerCount() != 1) return;
        owner = server.getPlayerList().getPlayers().getFirst();
        try {
            check(++age < (phase == Phase.EARN ? 1200 : 420) && owner.isAlive(), "timeout or death");
            update(owner);
        } catch (Throwable ex) {
            System.out.println("FIELD_FAIL phase=" + phase + " age=" + age + " target=" + target + " " + ex);
            ex.printStackTrace();
            done = true;
        }
    }

    private void advance() {
        System.out.println("FIELD_RESULT phase=" + phase + " ticks=" + age + " deaths=" + deaths
                + " cooldown=" + MasteryCombat.cooldownTicks(owner));
        if (target != null && !target.isRemoved()) target.discard();
        if (splash != null && !splash.isRemoved()) splash.discard();
        splash = target = null;
        phase = Phase.values()[phase.ordinal() + 1];
        age = deaths = 0;
    }

    private Mob mob(EntityType<? extends Mob> type, double x, double z) {
        var mob = type.create(owner.serverLevel());
        mob.moveTo(x, 90, z, 180, 0);
        mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        mob.setPersistenceRequired();
        mob.setHealth(1);
        check(!mob.isNoAi() && owner.serverLevel().addFreshEntity(mob), "could not spawn active target");
        return mob;
    }

    private void hold(ItemStack weapon) {
        var bag = owner.getInventory();
        bag.clearContent();
        bag.selected = 0;
        bag.setItem(0, weapon);
        owner.inventoryMenu.broadcastChanges();
    }

    private void setup(ServerPlayer p) {
        var level = p.serverLevel();
        check(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "expected survival");
        for (BlockPos pos : BlockPos.betweenClosed(-4, 89, -3, 4, 89, 12))
            level.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        p.teleportTo(level, .5, 90, .5, Set.of(), 0, 8);
        p.getFoodData().setFoodLevel(15);
        blade = item("meow_blade");
        bow = startingBow(p);
        staff = item("blossom_staff");
        dark = item("dark_blossom_staff");
        var id = Petalweaver.id("blossom_gun");
        gun = GunItemBuilder.create().setId(id).setCount(1).putAllVirtualAttachment(DefaultGunAttachments.defaults(id))
                .setFireMode(FireMode.AUTO).setAmmoCount(20).build(p.registryAccess());
        var unrelated = gun.copy();
        IGun.getIGunOrNull(unrelated).setGunId(unrelated, Petalweaver.id("blossom_gun_stage_99"));
        check(!WeaponMastery.supports(unrelated) && !WeaponMastery.supports(ItemStack.EMPTY)
                && !WeaponMastery.supports(new ItemStack(Items.STICK))
                && !WeaponMastery.supports(blade.copyWithCount(2)), "invalid weapon accepted");
        check(WeaponMastery.imprint(bow, 2, 2) && WeaponMastery.imprint(gun, 2, 2)
                && WeaponMastery.imprint(staff, 3, 1), "fixture imprint");
        expect(blade, 0, 0, 0, 0);
        hold(blade);
    }

    private void fire(ServerPlayer p) {
        hold(bow);
        p.getInventory().setItem(6, new ItemStack(Items.ARROW, 16));
        target = mob(EntityType.HUSK, .5, 5);
        int draw = phase == Phase.SHORT ? 12 : 22;
        bow.getItem().releaseUsing(bow, p.level(), p, bow.getUseDuration(p) - draw);
        check(p.getInventory().getItem(6).getCount() == 15, "arrow was not fired");
        decoy = phase == Phase.AMBIGUOUS ? bow.copy() : item("blossom_bow");
        p.getInventory().setItem(0, decoy);
        if (phase != Phase.REMOVED) p.getInventory().setItem(4, bow);
        p.inventoryMenu.broadcastChanges();
    }

    private void cast(ServerPlayer p) {
        var weapon = phase == Phase.SPLASH ? dark : staff;
        if (phase == Phase.HEAL) p.setHealth(12);
        if (phase == Phase.CHAMPION) check(WeaponMastery.imprint(staff, 3, 3), "switch to resistance");
        hold(blade);
        p.setItemInHand(InteractionHand.OFF_HAND, weapon);
        target = mob(phase == Phase.CHAMPION ? EntityType.WITHER : phase == Phase.PASSIVE
                ? EntityType.COW : EntityType.HUSK, .5, 4.5);
        if (phase == Phase.SPLASH) splash = mob(EntityType.HUSK, 1.8, 4.5);
        if (phase == Phase.DUMMY) target.setNoAi(true);
        if (phase == Phase.TRAINING) target.addTag("absmod:training");
        int wear = weapon.getDamageValue();
        if (phase == Phase.CHAMPION) {
            activatedAt = p.server.overworld().getGameTime();
            readyAt = activatedAt + 200L;
        }
        p.gameMode.useItem(p, p.level(), weapon, InteractionHand.OFF_HAND);
        check(weapon.getDamageValue() == wear + 1, "staff did not cast");
        p.inventoryMenu.broadcastChanges();
    }

    /** Compare against the final staff strike's actual game tick, independent of save and login delays. */
    private void verifyCooldown(ServerPlayer p, String point) {
        long now = p.server.overworld().getGameTime();
        long stored = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong("absmod:mastery_ready");
        int actual = MasteryCombat.cooldownTicks(p);
        System.out.println("FIELD_RESULT cooldownCheck=" + point + " tick=" + now + " activated=" + activatedAt
                + " deadline=" + readyAt + " stored=" + stored + " remaining=" + actual);
        check(activatedAt > 0 && now >= activatedAt && readyAt == activatedAt + 200L && stored == readyAt
                && actual == Math.max(0L, readyAt - now), "skill deadline or timer mismatch at " + point);
    }

    private void update(ServerPlayer p) throws Exception {
        switch (phase) {
            case SETUP -> {
                if (reopen) {
                    if (age == 1) {
                        var ticks = Files.readAllLines(cooldown);
                        activatedAt = Long.parseLong(ticks.get(0));
                        readyAt = Long.parseLong(ticks.get(1));
                        verifyCooldown(p, "login");
                    }
                    if (age < 60) return;
                    if (age == 60) {
                        check(snapshot(p).equals(Files.readString(snapshot)), "weapon history changed on restart");
                        verifyCooldown(p, "loaded");
                    }
                    if (p.server.overworld().getGameTime() < readyAt) return;
                    verifyCooldown(p, "expired");
                    System.out.println("FIELD_PASS mastery=reopen weapons=" + weaponCount()
                            + " identities=retained cooldown=" + MasteryCombat.cooldownTicks(p));
                    done = true;
                    return;
                }
                if (age < 60) return;
                setup(p);
                advance();
            }
            case FIRST, SECOND -> {
                if (age == 10) {
                    target = mob(EntityType.HUSK, .5, 2.95);
                    slash = true;
                }
                if (deaths == 0) return;
                int n = phase == Phase.FIRST ? 1 : 2;
                if (WeaponMastery.read(blade).kills() < n) return;
                expect(blade, n, n, 0, 0);
                advance();
            }
            case EARN -> {
                if (target == null) target = mob(EntityType.HUSK, .5, 2.95);
                if (!target.isDeadOrDying() || WeaponMastery.read(blade).kills() < 2 + deaths) return;
                expect(blade, 2 + deaths, 2 + deaths, 0, 0);
                if (deaths == 28) {
                    slash = false;
                    advance();
                } else {
                    target.discard();
                    target = null;
                }
            }
            case TEMPER -> {
                if (age % 7 == 0) temper(p, blade, age / 7 - 1);
                if (age == 30) {
                    hold(blade);
                    p.setHealth(11);
                    advance();
                }
            }
            case RANKED, SWAP -> {
                if (age == 9) {
                    target = mob(EntityType.HUSK, .5, 2.95);
                    slash = true;
                }
                if (deaths == 0 || target.deathTime < 2) return;
                int kills = phase == Phase.RANKED ? 31 : 32;
                expect(blade, kills, kills, 3, 1);
                check(p.getHealth() == 14 && MasteryCombat.cooldownTicks(p) > 0, "repeated blade healing");
                if (phase == Phase.SWAP) {
                    check(p.getMainHandItem() == decoy && p.getInventory().getItem(4) == blade,
                            "missing original or replacement");
                    expect(decoy, 0, 0, 0, 0);
                }
                advance();
            }
            case DARK_BLADE -> {
                if (!resonance) {
                    advance();
                    return;
                }
                if (age == 1) {
                    darkBlade = ResonanceChecks.craftDark(p);
                    p.getInventory().setItem(0, darkBlade);
                    p.inventoryMenu.broadcastChanges();
                }
                if (age < 12) return;
                if (target == null) {
                    target = mob(EntityType.HUSK, .5, 2.95);
                    slash = true;
                }
                if (!target.isDeadOrDying() || WeaponMastery.read(darkBlade).kills() < deaths) return;
                expect(darkBlade, deaths, deaths, 0, 0);
                if (deaths == 4) {
                    slash = false;
                    ResonanceChecks.temperDark(p, darkBlade);
                    advance();
                } else {
                    target.discard();
                    target = null;
                }
            }
            case HEAL, DUMMY, PASSIVE, TRAINING, CANCELLED, SPLASH, CHAMPION -> {
                if (target == null) {
                    if (age < 6 || p.getCooldowns().isOnCooldown((phase == Phase.SPLASH ? dark : staff).getItem())
                            || (phase == Phase.HEAL || phase == Phase.CHAMPION) && MasteryCombat.cooldownTicks(p) > 0) return;
                    cast(p);
                    return;
                }
                check(deaths == 1 && target.isAlive() == (phase == Phase.CANCELLED), "wrong staff death count");
                expect(blade, 32, 32, 3, 1);
                if (phase == Phase.HEAL) {
                    check(p.getHealth() == 15 && MasteryCombat.cooldownTicks(p) == 199, "heal or cooldown");
                } else if (phase == Phase.SPLASH) {
                    check(splash.isDeadOrDying(), "secondary was not killed");
                    expect(dark, 1, 1, 0, 0);
                } else if (phase == Phase.CHAMPION) {
                    var resistance = p.getEffect(MobEffects.DAMAGE_RESISTANCE);
                    check(resistance != null && resistance.getAmplifier() == 0 && resistance.getDuration() >= 78
                            && resistance.getDuration() <= 80, "resistance III mastery duration");
                    verifyCooldown(p, "trigger");
                }
                if (phase == Phase.CHAMPION) expect(staff, 2, 6, 3, 3);
                else expect(staff, 1, 1, 3, 1);
                advance();
            }
            case FULL, SHORT, AMBIGUOUS, REMOVED, STRONGER -> {
                if (target == null) {
                    if (phase == Phase.STRONGER) {
                        if (MasteryCombat.cooldownTicks(p) > 0) return;
                        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 250, 2));
                    }
                    fire(p);
                    return;
                }
                if (deaths == 0 || target.deathTime < 2) return;
                expect(bow, phase == Phase.STRONGER ? 2 : 1, phase == Phase.STRONGER ? 2 : 1, 2, 2);
                if (phase == Phase.AMBIGUOUS) expect(decoy, 1, 1, 2, 2);
                else expect(decoy, 0, 0, 0, 0);
                if (phase == Phase.STRONGER) {
                    check(p.getEffect(MobEffects.MOVEMENT_SPEED).getAmplifier() == 2
                            && MasteryCombat.cooldownTicks(p) == 0, "stronger speed replaced or cooldown spent");
                    p.removeEffect(MobEffects.MOVEMENT_SPEED);
                } else if (phase == Phase.FULL) {
                    check(deaths == 2 && repeats == 1 && !p.hasEffect(MobEffects.MOVEMENT_SPEED)
                            && MasteryCombat.cooldownTicks(p) > 0, "replay or cross-weapon cooldown");
                }
                advance();
            }
            case GUN -> {
                if (age == 1) {
                    hold(gun);
                    target = mob(EntityType.HUSK, .5, 6.5);
                }
                if (age >= 24 && bullets == 0) shoot = true;
                if (deaths == 0 || target.deathTime < 2) return;
                expect(gun, 1, 1, 2, 2);
                var speed = p.getEffect(MobEffects.MOVEMENT_SPEED);
                check(bullets == 1 && speed != null && speed.getAmplifier() == 0 && speed.getDuration() >= 95
                        && speed.getDuration() <= 100 && IGun.getIGunOrNull(gun).getCurrentAmmoCount(gun) < 20,
                        "gun projectile, ammunition or speed duration");
                advance();
            }
            case DAY_GUN -> {
                if (!arsenal) {
                    advance();
                    return;
                }
                if (age == 1) hold(ItemStack.EMPTY);
                if (age == 12) {
                    dayGun = GunBranchChecks.secondGun(p, gun);
                    hold(dayGun);
                    p.getInventory().setItem(3, gun);
                    p.inventoryMenu.broadcastFullState();
                    target = mob(EntityType.HUSK, .5, 6.5);
                }
                if (age >= 40 && bullets == 1) shoot = true;
                if (deaths == 0 || target.deathTime < 2) return;
                check(bullets == 2, "second gun fired multiple bullets");
                expect(gun, 1, 1, 2, 2);
                expect(dayGun, 1, 1, 3, 3);
                advance();
            }
            case BENCH -> {
                if (age < 12) return;
                if (arsenal) {
                    if (age == 12) {
                        branches.begin(p, gun, dayGun);
                        bench = true;
                    }
                    if (!branches.complete(p)) return;
                    bench = false;
                    gun = p.getInventory().getItem(3);
                    dayGun = p.getInventory().getItem(4);
                    advance();
                    return;
                }
                if (age == 12) {
                    openBench(p, gun);
                    bench = true;
                    return;
                }
                if (!Petalweaver.id("dark_blossom_gun_stage_2").equals(PetalGuns.source(p.getInventory().getItem(3)))) return;
                bench = false;
                gun = verifyBench(p, gun);
                advance();
            }
            case UPGRADE -> {
                if (age == 1) upgrades(p, blade, bow, staff);
                if (!resonance || blades.step(p, blade, darkBlade)) advance();
            }
            case SAVE -> {
                var bag = p.getInventory();
                if (!resonance) {
                    bag.clearContent();
                    bag.setItem(0, blade);
                }
                var weapons = List.of(bow, staff, gun, dark);
                for (int i = 0; i < weapons.size(); i++) {
                    check(bag.getItem(i + 1).isEmpty(), "save would replace an item");
                    bag.setItem(i + 1, weapons.get(i));
                }
                if (arsenal) {
                    check(bag.getItem(weaponCount() - 1).isEmpty(), "second gun save slot occupied");
                    bag.setItem(weaponCount() - 1, dayGun);
                }
                p.inventoryMenu.broadcastFullState();
                check(arrows == 5 && bullets == (arsenal ? 2 : 1) && repeats == 1, "projectile observations");
                Files.writeString(snapshot, snapshot(p));
                verifyCooldown(p, "save");
                check(MasteryCombat.cooldownTicks(p) > 0, "fixture must save during cooldown");
                Files.writeString(cooldown, activatedAt + "\n" + readyAt + "\n");
                System.out.println("FIELD_PASS mastery=initial blade=32 bow=2 staff=2 gun=1 darkStaff=1"
                        + " witherPoints=5 arrows=" + arrows + " bullets=" + bullets + " injectedReplay=" + repeats);
                done = true;
            }
        }
    }

    private int weaponCount() {
        return 5 + (resonance ? 1 : 0) + (arsenal ? 1 : 0);
    }

    private String snapshot(ServerPlayer p) {
        var result = new StringBuilder();
        for (int i = 0; i < weaponCount(); i++) {
            var item = p.getInventory().getItem(i);
            var record = item.get(WeaponMastery.COMPONENT);
            var restored = ItemStack.parse(p.registryAccess(), item.save(p.registryAccess())).orElseThrow();
            check(record != null && record.equals(restored.get(WeaponMastery.COMPONENT)), "weapon codec " + i);
            result.append(item.getItem()).append('/').append(PetalGuns.source(item)).append('/').append(record).append('\n');
        }
        if (resonance) result.append(ResonanceChecks.snapshot(p));
        if (arsenal) result.append(GunBranchChecks.snapshot(p, weaponCount() - 1));
        return result.toString();
    }
}
