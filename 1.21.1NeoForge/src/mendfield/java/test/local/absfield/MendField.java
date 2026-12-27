package test.local.absfield;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;

/** Actual combat, native XP pickup and one replacement in the same hotbar slot. No network input synthesis. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class MendField {
    private enum Phase { SETUP, READY, CONTROL, GAP, ARM, FIRST, PICKUP, AFTER, SWAP, UP, FRESH, QUIET }
    private final String world = System.getProperty("absmod.mendField", "");
    private final boolean legacy = Boolean.getBoolean("absmod.mendControl");
    private final Set<UUID> ids = new HashSet<>();
    private final UUID[] weapons = new UUID[3];
    private final int partial = legacy ? 1 : 4;
    private Phase phase = Phase.SETUP;
    private boolean launched, held, done;
    private int elapsed, presses, releases, swaps, photos;
    private String shot, error;
    private UUID last, stopped;
    private ItemStack clientBefore;
    private int targetId;

    // Mutated only in the server thread. Client-side checks use immutable identity values and received packets.
    private ServerPlayer owner;
    private ItemStack original;
    private Mob target;
    private ExperienceOrb orb;
    private int hits, pickups, selected;
    private float damage;
    private String fault;

    public MendField() {
        check(world.matches("absmod-mend-[0-9]{13}"), "Unknown test world");
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, this::tick);
        bus.addListener(this::render);
        bus.addListener(this::damage);
        bus.addListener(this::pickup);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static UUID id(ItemStack stack) {
        var history = stack.get(WeaponMastery.COMPONENT);
        return history == null ? null : history.id();
    }

    private void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var game = mc.getSingleplayerServer();
        var player = mc.player.getUUID();
        game.submit(() -> {
            var p = game.getPlayerList().getPlayer(player);
            check(p != null && p.isAlive() && !p.isCreative() && !p.isSpectator() && p.containerMenu == p.inventoryMenu,
                    "Survival player unavailable");
            check(fault == null, fault);
            action.accept(p);
            return true;
        }).join();
    }

    private void pickup(PlayerXpEvent.PickupXp event) {
        if (owner == null || event.getEntity() != owner) return;
        if (++pickups != 1 || event.getOrb() != orb || orb.getValue() != 5 || selected != 1 || hits != 5
                || owner.getMainHandItem() != original || original.getDamageValue() != 41)
            fault = "Unexpected player, XP or equipped item during pickup";
        System.out.println("MEND_PICKUP tick=" + owner.level().getGameTime() + " uuid=" + event.getOrb().getUUID()
                + " xp=" + event.getOrb().getValue() + " wear=" + original.getDamageValue());
    }

    private void damage(LivingDamageEvent.Post event) {
        if (target == null || event.getEntity() != target) return;
        if (event.getSource().getEntity() != owner || event.getSource().getDirectEntity() != owner
                || event.getNewDamage() <= 0 || owner.getMainHandItem() != original || !identity(owner, selected))
            fault = "Unexpected damage origin or identity";
        damage += event.getNewDamage();
        System.out.println("MEND_DAMAGE blade=" + selected + " n=" + ++hits + " tick=" + owner.level().getGameTime()
                + " amount=" + event.getNewDamage() + " remaining=" + target.getHealth());
    }

    private boolean identity(net.minecraft.world.entity.player.Player player, int blade) {
        var stack = player.getMainHandItem();
        return player.getInventory().selected == 0 && weapons[blade].equals(id(stack))
                && !stack.has(BladeSoulComponents.REFERENCE) && stack.isEnchanted() && stack.getCount() == 1;
    }

    private void equip(ServerPlayer p, int index, int wear) {
        var bag = p.getInventory();
        var fresh = BuiltInRegistries.ITEM.getOptional(Petalweaver.id("meow_blade")).orElseThrow().getDefaultInstance();
        check(WeaponMastery.imprint(fresh, 2, 1), "Cannot imprint test blade");
        fresh.enchant(p.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.MENDING), 1);
        fresh.setDamageValue(wear);
        if (index > 0) {
            check(original == p.getMainHandItem() && identity(p, index - 1), "Changed original");
            if (index == 2) {
                var normalized = fresh.copy();
                normalized.set(WeaponMastery.COMPONENT, original.get(WeaponMastery.COMPONENT));
                check(ItemStack.matches(normalized, original), "Second item must differ only by identity");
            }
            bag.setItem(8 + index, bag.removeItemNoUpdate(0));
        }
        selected = index;
        original = fresh;
        weapons[index] = id(fresh);
        bag.setItem(0, fresh);
        check(identity(p, index), "Weapon not ready");
        p.inventoryMenu.broadcastFullState();
        System.out.println("MEND_EQUIP blade=" + index + " weapon=" + id(fresh) + " wear=" + wear
                + " tick=" + p.level().getGameTime());
    }

    private void setup(ServerPlayer p) {
        owner = p;
        var level = p.serverLevel();
        p.getInventory().clearContent();
        p.getInventory().selected = 0;
        for (var pos : BlockPos.betweenClosed(-5, 99, -5, 5, 99, 7))
            level.setBlockAndUpdate(pos, Blocks.CHERRY_PLANKS.defaultBlockState());
        p.teleportTo(level, .5, 100.125, .5, Set.of(), 0, 0);
        equip(p, 0, 40);
        target = EntityType.IRON_GOLEM.create(level);
        target.moveTo(.5, 100, 3.04, 180, 0);
        target.setNoAi(true);
        targetId = target.getId();
        check(target.getHealth() == 100 && level.addFreshEntity(target), "Missing full-health vanilla golem");
        p.server.getCommands().performPrefixedCommand(p.server.createCommandSourceStack(), "absmod combat probe @a true");
        System.out.println("MEND_START player=" + p.getUUID() + " legacy=" + legacy);
    }

    private void spawn(ServerPlayer p) {
        check(original == p.getMainHandItem() && identity(p, 1) && original.getDamageValue() == 41
                && hits == 5 && p.totalExperience == 0 && pickups == 0, "Expected normal first hit");
        orb = new ExperienceOrb(p.level(), p.getX(), p.getY() + .1, p.getZ(), 5);
        orb.setDeltaMovement(Vec3.ZERO);
        check(p.level().addFreshEntity(orb), "XP entity rejected");
        System.out.println("MEND_ORB uuid=" + orb.getUUID() + " tick=" + p.level().getGameTime());
    }

    private void saved(ServerPlayer p, int count) {
        check(original == p.getMainHandItem() && identity(p, selected) && hits == count && target.isAlive()
                && Math.abs(100 - target.getHealth() - damage) < .001, "Extra or missing damage");
        check(original.getDamageValue() == (selected == 0 ? 44 : 30 + count - 4), "Unexpected wear");
        if (selected > 0) check(orb.isRemoved() && pickups == 1 && p.totalExperience == 0, "XP not spent on Mending");
        System.out.println("MEND_CHECK blade=" + selected + " hits=" + count + " wear=" + original.getDamageValue()
                + " loss=" + (100 - target.getHealth()) + " tick=" + p.level().getGameTime());
    }

    private void listen(Minecraft mc) {
        var swing = ClientPayloadBridge.swing;
        ClientPayloadBridge.swing = packet -> {
            swing.accept(packet);
            last = packet.attackId();
            if (!held || !ids.add(last) || ids.size() != packet.sequence() || !packet.playerId().equals(mc.player.getUUID())
                    || !packet.origin().matches(mc.player, true) || packet.origin().rank() != 2
                    || packet.origin().soul().isPresent() || packet.style() != BladeSwingStyle.NORMAL
                    || BladeMotionPlayer.pose(mc.player, .5F) == null) error = "Unexpected swing " + packet;
            System.out.println("MEND_ACK id=" + last + " seq=" + packet.sequence() + " blade="
                    + packet.origin().weapon().orElse(null) + " tick=" + packet.startedTick()
                    + " interval=" + packet.intervalTicks() + " held=" + held);
            shot = "cut-" + ids.size();
        };
        var release = ClientPayloadBridge.release;
        ClientPayloadBridge.release = packet -> {
            release.accept(packet);
            if (!packet.playerId().equals(mc.player.getUUID()) || !packet.attackId().equals(last))
                error = "Unexpected release";
            if (held) {
                stopped = packet.attackId();
                swaps++;
            }
            System.out.println("MEND_STOP id=" + packet.attackId() + " held=" + held);
        };
    }

    private static boolean aimed(Minecraft mc, int target) {
        return mc.hitResult instanceof EntityHitResult hit && hit.getEntity().getId() == target;
    }

    private void next(Phase value) {
        phase = value;
        elapsed = 0;
    }

    private void press(Minecraft mc, int index, Phase start) {
        var key = mc.options.keyAttack;
        check(!held && !key.isDown() && aimed(mc, targetId) && mc.player.onGround() && identity(mc.player, index),
                "Not lined up for blade " + index);
        held = true;
        key.setDown(true);
        KeyMapping.click(key.getKey());
        System.out.println("MEND_DOWN index=" + ++presses + " acks=" + ids.size());
        next(start);
    }

    private void up(Minecraft mc, Phase lastPhase) {
        held = false;
        mc.options.keyAttack.setDown(false);
        System.out.println("MEND_UP index=" + ++releases + " acks=" + ids.size());
        next(lastPhase);
    }

    private void play(Minecraft mc) {
        int count = ids.size();
        var stack = mc.player.getMainHandItem();
        int wear = stack.getDamageValue();
        check(held == mc.options.keyAttack.isDown() && error == null && ++elapsed < 135,
                phase + " elapsed=" + elapsed + " acks=" + count + " wear=" + wear + " error=" + error);
        switch (phase) {
            case SETUP -> {
                listen(mc);
                server(mc, this::setup);
                next(Phase.READY);
            }
            case READY -> {
                if (elapsed >= 16 && BladeCombatClient.isAvailable() && mc.player.onGround() && aimed(mc, targetId)
                        && identity(mc.player, 0) && wear == 40) press(mc, 0, Phase.CONTROL);
            }
            case CONTROL -> {
                if (count == 4 && wear == 44) {
                    up(mc, Phase.GAP);
                    server(mc, p -> saved(p, 4));
                }
            }
            case GAP -> {
                check(count == 4, "Late control hit");
                if (elapsed >= 22) {
                    server(mc, p -> equip(p, 1, 40));
                    next(Phase.ARM);
                }
            }
            case ARM -> {
                if (elapsed >= 20 && identity(mc.player, 1) && wear == 40) press(mc, 1, Phase.FIRST);
            }
            case FIRST -> {
                if (count == 5 && wear == 41) {
                    clientBefore = stack;
                    server(mc, this::spawn);
                    next(Phase.PICKUP);
                }
            }
            case PICKUP -> {
                check(count == 5 && identity(mc.player, 1) && aimed(mc, targetId), "XP must precede the next attack");
                if (wear == 31) {
                    check(stack != clientBefore && clientBefore.getDamageValue() == 41, "No authoritative repair update");
                    server(mc, p -> saved(p, 5));
                    System.out.println("MEND_SYNC weapon=" + id(stack) + " wear=41->31 down=true acks=5");
                    shot = "repaired";
                    next(Phase.AFTER);
                }
            }
            case AFTER -> {
                check(aimed(mc, targetId) && identity(mc.player, 1) && swaps == 0, "Stopped before replacement");
                if (legacy) check(count == 5, "Old build did not reproduce interruption");
                if (count != 4 + partial || wear != 30 + partial || elapsed < (legacy ? 30 : 1)) return;
                server(mc, p -> {
                    saved(p, 4 + partial);
                    equip(p, 2, 30 + partial);
                });
                next(Phase.SWAP);
            }
            case SWAP -> {
                check(count == 4 + partial && aimed(mc, targetId), "A held key attacked with a replacement");
                if (elapsed < 32) return;
                check(identity(mc.player, 2) && wear == 30 + partial && swaps == 1 && last.equals(stopped)
                        && BladeMotionPlayer.pose(mc.player, .5F) == null, "Missing stop or motion transferred");
                server(mc, p -> saved(p, 4 + partial));
                System.out.println("MEND_SWAPPED stillDown=" + elapsed + " acks=" + count + " weapon=" + id(stack));
                shot = "replacement";
                up(mc, Phase.UP);
            }
            case UP -> {
                if (elapsed >= 18) press(mc, 2, Phase.FRESH);
            }
            case FRESH -> {
                if (count == 5 + partial && wear == 31 + partial) up(mc, Phase.QUIET);
            }
            case QUIET -> {
                if (elapsed < 28) return;
                check(count == 5 + partial && presses == 3 && releases == 3 && swaps == 1
                        && Set.of(weapons).size() == 3 && identity(mc.player, 2), "Unexpected final state");
                server(mc, p -> {
                    saved(p, 5 + partial);
                    p.server.saveEverything(true, true, true);
                });
                done = true;
                System.out.println("MEND_PASS legacy=" + legacy + " hits=" + count + " photos=" + photos);
                mc.stop();
            }
        }
    }

    private void render(RenderFrameEvent.Post event) {
        if (shot == null || done) return;
        var mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, shot + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("MEND_FRAME " + shot);
        shot = null;
        photos++;
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) {
                var folder = mc.gameDirectory.toPath().toRealPath();
                check(folder.getParent().endsWith("season41/mend") && world.equals("absmod-mend-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json"))
                        && !Files.exists(folder.resolve("saves").resolve(world)), "Not a disposable world");
                launched = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.getWindow().setWindowed(960, 720);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                        Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(410L, false, false),
                        lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!launched || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 55) return;
            if (phase == Phase.SETUP && (mc.getOverlay() != null || mc.screen != null)) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && game.getWorldData().getLevelName().equals(world)
                    && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(mc.gameDirectory.toPath().toRealPath()
                    .resolve("saves").resolve(world)) && mc.getOverlay() == null && mc.screen == null, "Unexpected world or UI");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            play(mc);
        } catch (Throwable failure) {
            done = true;
            mc.options.keyAttack.setDown(false);
            System.out.println("MEND_FAIL " + phase + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }
}
