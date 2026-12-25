package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.boss.MoonveilHart;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.entity.EntityKineticBullet;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.EnumMap;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import static com.abyssredemption.absmod.neoforge.MoonveilGarden.*;
import static com.abyssredemption.absmod.neoforge.MoonveilVerification.check;

/** Server-side observations and player positioning. All attacks come from the client. */
final class MoonveilTrial {
    enum Tool { OFFERING, BLADE, GUN, BOW, STAFF, HEART }
    record Frame(int entity, Tool tool, boolean attack, boolean fullDraw, boolean clean, String photo, boolean finished) {}

    private static final List<String> GOALS = List.of("call", "phase", "victory", "blessing");
    private static final long FIRST_QUEST = 0x56D0715C1100001AL;
    private final EnumMap<Tool, Float> damage = new EnumMap<>(Tool.class);
    private MoonveilHart hart;
    private Stance previous;
    private Tool lastHit;
    private int start = -1;
    private int lastImpact = -100;
    private int rushes;
    private int received;
    private int before;
    private boolean moved;
    private boolean chargeAvoided;
    private boolean stompAvoided;
    private boolean starAvoided;
    private boolean moonlitRest;
    private int victory = -1;
    private int blessed = -1;

    Frame step(ServerPlayer player) {
        if (start == -1) {
            start = player.tickCount;
            prepare(player);
            verifyGoals(player, 0, true);
        }
        check(player.isAlive(), "player died, damage=" + damage);
        int elapsed = player.tickCount - start;
        if (hart == null) {
            if (elapsed >= 50) summon(player);
            return new Frame(-1, Tool.OFFERING, false, false, true, null, false);
        }
        check(!hart.isNoAi(), "unexpected disabled AI");
        if (!hart.isAlive()) return reward(player);
        check(elapsed < 1300, "combat stalled at " + hart.stance() + ", HP=" + hart.getHealth() + ", damage=" + damage);
        var pose = hart.stance();
        int age = hart.stanceTicks();
        if (pose != previous) enter(player, pose);
        if (pose == Stance.ASCEND) check(hart.getHealth() == hart.getMaxHealth() * .5F, "lost phase protection");
        if (pose == Stance.IDLE && !moved && age >= 10) {
            move(player, .5, 6.4);
            moved = true;
        }
        if (pose == Stance.GATHER && rushes != 2 && !moved && age >= 12) {
            var toward = direction(player);
            var step = new Vec3(toward.z, 0, -toward.x).scale(4.5);
            if (player.position().subtract(ALTAR.getCenter()).dot(step) > 0) step = step.scale(-1);
            move(player, player.getX() + step.x, player.getZ() + step.z);
            moved = true;
        }
        if (pose == Stance.REAR && !moved && age >= 13) {
            atDistance(player, 7.6);
            moved = true;
        }
        if (pose == Stance.STARFALL && !moved && age >= 13) {
            // Keep the falling stars beside the hart instead of directly in front of its face.
            atOffset(player, 10.6, 2.9);
            moved = true;
        }
        if (damage.containsKey(Tool.BLADE) && !stompAvoided && player.distanceTo(hart) < 3) {
            move(player, hart.getX() + 3.95, hart.getZ() - 3.7);
        }

        var tool = chooseTool();
        boolean portrait = moonlitRest && age < 15;
        boolean attacking = !portrait && chargeAvoided && pose != Stance.ASCEND && pose != Stance.STARFALL
                && player.tickCount - lastImpact >= 12 && player.getInventory().selected == tool.ordinal();
        if (tool == Tool.GUN && damage.containsKey(Tool.GUN)) attacking = false;
        if (damage.size() == 4 && received == 0) attacking = false;
        boolean clean = portrait || pose == Stance.IDLE || pose == Stance.GATHER && moved
                || pose == Stance.REAR && moved || pose == Stance.STARFALL && moved
                || pose == Stance.ASCEND && age < 21;
        boolean fullDraw = tool == Tool.BOW && player.isUsingItem() && player.getTicksUsingItem() >= 21;
        return new Frame(hart.getId(), tool, attacking, fullDraw, clean, photo(pose, age, tool, player), false);
    }

    private void summon(ServerPlayer player) {
        var level = player.serverLevel();
        var area = new AABB(ALTAR).inflate(48);
        offer(player, ALTAR, 3);
        check(level.getEntitiesOfClass(MoonveilHart.class, area).isEmpty(), "daytime summon");
        level.setDayTime(14800);
        level.setBlockAndUpdate(ALTAR.above(3), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        offer(player, ALTAR, 3);
        check(level.getEntitiesOfClass(MoonveilHart.class, area).isEmpty(), "blocked summon");
        level.removeBlock(ALTAR.above(3), false);
        verifyGoals(player, 0, false);
        offer(player, ALTAR, 2);
        var harts = level.getEntitiesOfClass(MoonveilHart.class, area);
        check(harts.size() == 1, "single night summon, found " + harts.size());
        hart = harts.getFirst();
        check(hart.getHealth() == 320 && hart.getMaxHealth() == 320, "full starting health");
        offer(player, SECOND, 2);
        check(level.getEntitiesOfClass(MoonveilHart.class, area).size() == 1, "duplicate at a second, clear altar");
        verifyGoals(player, 1, false);
        player.getInventory().setItem(8, player.getOffhandItem());
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        player.inventoryMenu.broadcastFullState();
        move(player, -3.2, 5);
        System.out.println("MOONVEIL_RITUAL_PASS day=denied obstruction=denied night=1+1 duplicate=denied HP=320");
    }

    private void enter(ServerPlayer player, Stance pose) {
        moonlitRest = false;
        System.out.println("MOONVEIL_POSE " + pose + " HP=" + hart.getHealth() + " player=" + player.getHealth()
                + " distance=" + player.distanceTo(hart) + " damage=" + damage);
        if (pose == Stance.REST) {
            if (previous == Stance.CHARGE && rushes == 1) {
                check(moved && received == 0 && hart.distanceToSqr(ALTAR.getCenter()) > 16, "first sidestep");
                chargeAvoided = true;
                move(player, hart.getX() + 2.6, hart.getZ() - .5);
            } else if (previous == Stance.CHARGE && rushes == 2) {
                check(received == before + 1, "standing in charge must cause exactly one hit, got " + (received - before));
                atDistance(player, 5.6);
            } else if (previous == Stance.STOMP && !stompAvoided) {
                check(received == before && player.distanceTo(hart) > 6, "stomp escape");
                stompAvoided = true;
            } else if (previous == Stance.STARFALL && !starAvoided) {
                check(moved && received == before, "starfall escape");
                starAvoided = true;
                moonlitRest = true;
                atOffset(player, 4.6, 3.5);
            }
        }
        if (pose == Stance.GATHER) rushes++;
        if (pose == Stance.ASCEND) {
            check(hart.awakened() && damage.size() == 4, "phase before four real weapon hits " + damage);
            verifyGoals(player, 2, false);
            atDistance(player, 6.1);
        }
        if (pose == Stance.GATHER || pose == Stance.REAR || pose == Stance.STARFALL) {
            before = received;
            moved = false;
        }
        previous = pose;
    }

    private Vec3 direction(ServerPlayer player) {
        return player.position().subtract(hart.position()).multiply(1, 0, 1).normalize();
    }

    private void atDistance(ServerPlayer player, double distance) {
        atOffset(player, distance, 0);
    }

    private void atOffset(ServerPlayer player, double distance, double side) {
        var facing = direction(player);
        var center = ALTAR.getCenter();
        if (facing.lengthSqr() < .5 || hart.position().add(facing.scale(distance)).distanceToSqr(center) > 250)
            facing = center.subtract(hart.position()).multiply(1, 0, 1).normalize();
        var destination = hart.position().add(facing.scale(distance));
        var lateral = new Vec3(facing.z, 0, -facing.x).scale(side);
        if (destination.add(lateral).distanceToSqr(center) >= 268) lateral = lateral.scale(-1);
        move(player, destination.x + lateral.x, destination.z + lateral.z);
    }

    private Tool chooseTool() {
        if (!damage.containsKey(Tool.BLADE)) return Tool.BLADE;
        if (!damage.containsKey(Tool.GUN) || !stompAvoided) return Tool.GUN;
        if (!damage.containsKey(Tool.STAFF)) return Tool.STAFF;
        return lastHit == Tool.STAFF ? Tool.BOW : Tool.STAFF;
    }

    private String photo(Stance pose, int age, Tool tool, ServerPlayer player) {
        if (pose == Stance.IDLE && age >= 13) return "portrait";
        if (pose == Stance.IDLE && age >= 7 && age < 10) return "quarter";
        if (moonlitRest && age >= 10 && age < 15 && !hart.hasEffect(MobEffects.GLOWING)) return "moonlit";
        if (pose == Stance.GATHER && rushes == 1 && age >= 20) return "flank";
        if (pose == Stance.GATHER && rushes == 1 && age >= 7 && age < 12) return "charge-warning";
        if (pose == Stance.CHARGE && rushes == 1 && age >= 5) return "rush";
        if (pose == Stance.REAR && age >= 23) return "ring-warning";
        if (pose == Stance.REAR && age >= 8 && age < 13 && tool == Tool.GUN) return "rifle";
        if (pose == Stance.ASCEND && age >= 28) return "half";
        if (pose == Stance.ASCEND && age >= 15) return "awaken";
        if (pose == Stance.STARFALL && age >= 25) return "starfall";
        if (pose == Stance.STARFALL && age >= 9 && age < 13) return "marked";
        if (tool == Tool.BOW && player.getTicksUsingItem() >= 16) return "bow";
        return null;
    }

    void recordDamage(LivingDamageEvent.Post event) {
        if (hart == null || event.getNewDamage() <= 0 || event.getEntity().level().isClientSide()) return;
        var source = event.getSource();
        if (source.getEntity() == hart && event.getEntity() instanceof ServerPlayer) {
            received++;
            System.out.println("MOONVEIL_STRUCK " + hart.stance() + " damage=" + event.getNewDamage());
        }
        if (event.getEntity() != hart || !(source.getEntity() instanceof ServerPlayer player)) return;
        var direct = source.getDirectEntity();
        if (direct instanceof EntityKineticBullet bullet) {
            check(bullet.getGunId().toString().equals("absmod:blossom_gun_stage_9"), "wrong TaCZ gun");
            lastHit = Tool.GUN;
        } else if (direct instanceof AbstractArrow arrow) {
            check(arrow.getPersistentData().getBoolean("absmod:full_draw"), "partial bow release");
            lastHit = Tool.BOW;
        } else if (source.is(DamageTypes.INDIRECT_MAGIC)) {
            lastHit = Tool.STAFF;
        } else {
            check(source.is(DamageTypes.PLAYER_ATTACK) && player.getInventory().selected == Tool.BLADE.ordinal(),
                    "unexpected source " + source);
            lastHit = Tool.BLADE;
        }
        lastImpact = player.tickCount;
        damage.merge(lastHit, event.getNewDamage(), Float::sum);
        System.out.println("MOONVEIL_HIT " + lastHit + " damage=" + event.getNewDamage() + " HP=" + hart.getHealth());
    }

    private Frame reward(ServerPlayer player) {
        var bag = player.getInventory();
        var heart = stack("moonveil_heart", 1).getItem();
        check(hart.isDeadOrDying() && chargeAvoided && stompAvoided && starAvoided && received > 0,
                "missing victory / dodges / incoming damage " + damage);
        check(bag.countItem(heart) == 1 && player.serverLevel().getEntitiesOfClass(ItemEntity.class,
                new AABB(ALTAR).inflate(48), item -> item.getItem().is(heart)).isEmpty(), "expected exactly one heart");
        if (victory == -1) {
            victory = player.tickCount;
            var gun = bag.getItem(Tool.GUN.ordinal());
            int rounds = IGun.getIGunOrNull(gun).getCurrentAmmoCount(gun);
            check(rounds < 40 && bag.getItem(6).getCount() < 32, "real ammunition usage");
            verifyGoals(player, 3, false);
            int slot = bag.findSlotMatchingItem(heart.getDefaultInstance());
            check(slot >= 0, "missing dropped reward");
            if (slot != Tool.HEART.ordinal()) {
                var prize = bag.getItem(slot);
                bag.setItem(slot, bag.getItem(Tool.HEART.ordinal()));
                bag.setItem(Tool.HEART.ordinal(), prize);
                player.inventoryMenu.broadcastFullState();
            }
            System.out.println("MOONVEIL_BATTLE_PASS dodge=charge/stomp/starfall taken=" + received
                    + " rounds=" + rounds + " damage=" + damage);
        }
        int wait = player.tickCount - victory;
        String photo = wait >= 18 && wait < 28 ? "reward" : null;
        if (wait >= 30 && blessed == -1) {
            check(player.getMainHandItem().is(heart) && !player.hasEffect(MobEffects.ABSORPTION), "hold earned heart");
            check(useHeart(player), "heart activation");
            var effect = player.getEffect(MobEffects.ABSORPTION);
            check(effect != null && effect.getAmplifier() == 1 && effect.getDuration() == 160
                    && player.getAbsorptionAmount() == 8, "8 seconds of absorption II");
            check(!useHeart(player) && player.getCooldowns().isOnCooldown(heart), "instant second activation");
            blessed = player.tickCount;
            verifyGoals(player, 4, false);
        }
        int since = blessed == -1 ? -1 : player.tickCount - blessed;
        if (since >= 12 && since < 30) photo = "blessing";
        if (since >= 165 && since < 595) {
            check(!player.hasEffect(MobEffects.ABSORPTION) && player.getCooldowns().isOnCooldown(heart),
                    "absorption expiry / cooldown at " + since);
        }
        boolean done = since >= 602;
        if (done) {
            verifyGoals(player, 4, true);
            check(!player.getCooldowns().isOnCooldown(heart) && useHeart(player) && bag.countItem(heart) == 1,
                    "heart reuse after cooldown");
            System.out.println("MOONVEIL_REWARD_PASS 1 heart, absorption=160t cooldown=600t FTB=4/4");
        }
        return new Frame(-1, Tool.HEART, false, false, false, photo, done);
    }

    private static boolean useHeart(ServerPlayer player) {
        return player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND)
                .consumesAction();
    }

    private static void verifyGoals(ServerPlayer player, int completed, boolean includeQuests) {
        var file = ServerQuestFile.INSTANCE;
        check(file.getChapter(0x1C4E810187B7DDC2L).getQuests().size() == 175, "FTB chapter count");
        for (int i = 0; i < GOALS.size(); ++i) {
            var key = ResourceLocation.parse("absmod:progression/moonveil_" + GOALS.get(i));
            var advancement = player.server.getAdvancements().get(key);
            check(advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone() == (i < completed),
                    "advancement " + key + " at step " + completed);
            if (includeQuests) {
                var quest = file.getQuest(FIRST_QUEST + i);
                check(quest != null && file.getTeamData(player).orElseThrow().isCompleted(quest) == (i < completed),
                        "FTB quest " + (26 + i) + " at step " + completed);
            }
        }
    }
}
