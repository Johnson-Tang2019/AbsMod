package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianJournal;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BlossomWeaponStage;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static com.abyssredemption.absmod.neoforge.GuardianGrounds.*;
import static com.abyssredemption.absmod.neoforge.GuardianVerification.check;

/** A survival run with scripted placement, gear and input. The summons, AI, damage and drops are live. */
final class GuardianTrial {
    static final long QUEST = 0x56D0715C11000000L;
    static final int[] VICTORIES = {30,31,32,28,33,34,35,36,37};
    static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    static final InteractionHand OFF = InteractionHand.OFF_HAND;
    static final AABB SITE = new AABB(ALTAR).inflate(35);
    record Frame(int entity, String shot, boolean clean, boolean recording, boolean done) {}
    private static final Frame WAIT = new Frame(-1, null, false, false, false);
    private final EnumSet<Stance> seen = EnumSet.noneOf(Stance.class);
    static final boolean WALK = Boolean.getBoolean("absmod.guardianWalk");
    private Vec3 lastFeet;
    private double walked, longestStep;
    private GuardianKind kind;
    private GuardianEncounter boss;
    private GuardianEncounter expiring;
    private int timeoutStart;
    private int rank, start, blows, victory, half, finished, lastUse;
    private int reposition, lastSwitch;
    private boolean journal;
    private boolean initialized;
    private float lowHealth;
    private long previousTime = -1;

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", id)).orElseThrow();
    }

    private static boolean use(ServerPlayer p) {
        return p.gameMode.useItem(p, p.level(), p.getMainHandItem(), MAIN).consumesAction();
    }

    private static void checkQuests(ServerPlayer p, int count) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        var entries = file.getChapter(0x1C4E810187B7DDC2L);
        check(entries != null && entries.getQuests().size() == 191, "FTB chapter load");
        for (var g : GuardianKind.values()) {
            boolean expected = g.tier() <= count;
            var goal = p.server.getAdvancements().get(ResourceLocation.parse("absmod:progression/" + g.advancement()));
            check(goal != null && p.getAdvancements().getOrStartProgress(goal).isDone() == expected, "advancement " + g);
            var quest = file.getQuest(QUEST + VICTORIES[g.ordinal()]);
            check(quest != null && team.isCompleted(quest) == expected, "quest " + g + " at " + count);
            check(p.getInventory().countItem(item(g.trophy())) == (expected ? 1 : 0), "personal reward " + g);
        }
        check(team.isCompleted(file.getQuest(QUEST + 38)) == (count == 9)
                && GuardianJournal.complete(p) == (count == 9), "nine wins at " + count);
    }

    private void prepare(ServerPlayer p) {
        var level = p.server.getLevel(kind.dimension());
        check(level != null, "dimension unavailable");
        level.setDayTime(kind.isHart() ? 15000 : 5600);
        if (p.level() != level || rank == 1) build(level);
        level.setBlockAndUpdate(ALTAR, kind.altar().defaultBlockState());
        for (var drop : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, SITE))
            drop.discard();
        p.removeAllEffects();
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(14);
        lowHealth = p.getHealth();
        p.setItemInHand(MAIN, new ItemStack(item("cherry_crystal")));
        p.setItemInHand(OFF, new ItemStack(kind.offering()));
        place(p, level, 0, 2.9);
        p.inventoryMenu.broadcastFullState();
        start = p.tickCount;
        half = victory = blows = reposition = lastSwitch = 0;
        seen.clear();
        System.out.println("GUARDIAN_ENTER tier=" + rank + " dimension=" + level.dimension().location()
                + " altar=" + kind.altar() + " offering=" + kind.offering());
    }

    private static void offer(ServerPlayer player) {
        check(player.canInteractWithBlock(ALTAR, 0), "altar unreachable");
        player.setShiftKeyDown(true);
        try {
            player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), MAIN,
                    new BlockHitResult(ALTAR.getCenter().add(0, .5, 0), Direction.UP, ALTAR, false));
        } finally {
            player.setShiftKeyDown(false);
        }
    }

    private void rejected(ServerPlayer p, Item inOffhand, String reason) {
        offer(p);
        check(p.getMainHandItem().is(item("cherry_crystal")) && p.getMainHandItem().getCount() == 1
                && p.getOffhandItem().is(inOffhand) && p.getOffhandItem().getCount() == 1
                && p.level().getEntitiesOfClass(GuardianEncounter.class, SITE, GuardianEncounter::isAlive).isEmpty(),
                "rejected offer " + reason + " spent items or summoned " + kind);
    }

    private void summon(ServerPlayer p) {
        var level = p.serverLevel();
        var foreign = level.dimension() == Level.NETHER ? GuardianKind.BELL_HARE : GuardianKind.MAGMA_SCORPION;
        level.setBlockAndUpdate(ALTAR, foreign.altar().defaultBlockState());
        p.setItemInHand(OFF, new ItemStack(foreign.offering()));
        rejected(p, foreign.offering(), "wrong world");
        level.setBlockAndUpdate(ALTAR, kind.altar().defaultBlockState());
        rejected(p, foreign.offering(), "wrong offering");
        p.setItemInHand(OFF, new ItemStack(kind.offering()));
        level.setBlockAndUpdate(ALTAR.above(4), Blocks.GLASS.defaultBlockState());
        rejected(p, kind.offering(), "blocked");
        level.removeBlock(ALTAR.above(4), false);
        offer(p);
        var list = level.getEntitiesOfClass(GuardianEncounter.class, SITE, GuardianEncounter::isAlive);
        check(list.size() == 1 && p.getMainHandItem().isEmpty(), "summon failed at " + kind);
        check(kind == GuardianKind.ECLIPSE_DRAKE ? p.getOffhandItem().is(Items.GLASS_BOTTLE)
                : p.getOffhandItem().isEmpty(), "offering and bottle");
        boss = list.getFirst();
        check(boss.kind() == kind && boss.getHealth() == kind.health() && boss.getMaxHealth() == kind.health()
                && !boss.isNoAi() && !boss.awakened(), "not a full encounter " + kind);
        var stage = new BlossomWeaponStage(BladeRoute.NORMAL, rank);
        p.setItemInHand(MAIN, new ItemStack(item(stage.itemId("staff"))));
        p.inventoryMenu.broadcastFullState();
        if (WALK) {
            lastFeet = p.position();
            walked = longestStep = 0;
        } else pose(p);
        System.out.println("GUARDIAN_RITUAL_PASS " + kind + " wrong-world/offer/space full-AI HP="
                + boss.getHealth() + " weapon=" + stage.itemId("staff"));
    }

    private void pose(ServerPlayer p) {
        double distance = switch (kind) {
            case BELL_HARE -> 3.35;
            case DEW_CRANE -> 4.65;
            case SPRING_FOX -> 3.8;
            case MOONVEIL_HART -> 6.2;
            case CINDER_LION -> 4.85;
            case MAGMA_SCORPION -> 5.1;
            case EMBER_PHOENIX -> 6.25;
            case ASTRAL_RAY -> 6.1;
            case ECLIPSE_DRAKE -> 7;
        };
        Vec3 offset = boss.position().subtract(ORIGIN);
        var line = Vec3.directionFromRotation(0, boss.lockedYaw() + (boss.awakened() ? 26 : -24));
        if (line.scale(distance).add(offset).horizontalDistance() > 16)
            line = offset.normalize().scale(-1);
        var spot = line.scale(distance).add(offset);
        place(p, p.serverLevel(), spot.x, spot.z);
    }

    private void reposition(ServerPlayer p, boolean dodge) {
        var base = boss.position().subtract(ORIGIN);
        Vec3 d = p.position().subtract(boss.position()).multiply(1, 0, 1).normalize();
        if (d.lengthSqr() < .9) d = new Vec3(0,0,1);
        if (dodge) {
            double sign = base.dot(d.yRot(1.25F)) <= base.dot(d.yRot(-1.25F)) ? 1 : -1;
            d = d.yRot((float) sign * 1.25F);
        }
        if (base.lengthSqr() > 80) d = base.normalize().scale(-1);
        var spot = d.scale(dodge ? 8.5 : 6.8).add(base);
        place(p, p.serverLevel(), spot.x, spot.z);
        reposition++;
    }

    private void cast(ServerPlayer p) {
        var d = boss.getBoundingBox().getCenter().subtract(p.getEyePosition());
        p.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        p.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
        float hp = boss.getHealth();
        check(use(p), "staff use for " + kind);
        check(boss.getHealth() < hp, "staff missed " + kind + " from " + d + " at " + boss.stance());
        blows++;
    }

    private Frame fight(ServerPlayer p) {
        var stance = boss.stance();
        int age = boss.stanceTicks();
        seen.add(stance);
        lowHealth = Math.min(p.getHealth(), lowHealth);
        if (WALK) {
            blows = p.getMainHandItem().getDamageValue();
            double delta = p.position().subtract(lastFeet).horizontalDistance();
            walked += delta;
            longestStep = Math.max(longestStep, delta);
            lastFeet = p.position();
        }
        if (boss.awakened() && half == 0) {
            check(boss.getHealth() == kind.health() / 2 && stance == Stance.ASCEND, "missed halfway " + kind);
            half = boss.tickCount;
            if (!WALK) pose(p);
            System.out.println("GUARDIAN_PHASE " + kind + " hp=" + boss.getHealth() + " hits=" + blows);
        }
        int elapsed = boss.tickCount;
        int since = half == 0 ? -1 : elapsed - half;
        boolean portrait = elapsed < 20;
        boolean awakened = since >= 0 && since < 19;
        boolean alert = stance == Stance.GATHER || stance == Stance.STARFALL || stance == Stance.REAR;
        String shot = null;
        if (portrait && elapsed >= 16) shot = "portrait";
        else if (awakened && since >= 14) shot = "awakened";
        else if (alert && age >= 7 && age <= 14) shot = half == 0 ? "warning" : "counter";
        else if (stance == Stance.CHARGE && age >= 3 && age < 7) shot = "dash";
        else if (stance == Stance.REST && age >= 8 && age < 14) shot = "rest";
        if (WALK) {
            String key = kind.id() + "-" + (shot == null ? "" : shot);
            return new Frame(boss.getId(), key, false, rank == 9, false);
        }
        if (!portrait && !awakened && alert && age >= 15 && boss.tickCount - lastSwitch > 16) {
            lastSwitch = boss.tickCount;
            reposition(p, true);
        } else if (!portrait && !awakened && stance == Stance.REST && age < 4
                && (p.distanceTo(boss) < 4 || p.distanceTo(boss) > 11)) reposition(p, false);
        if (elapsed > 68 && stance != Stance.CHARGE && stance != Stance.ASCEND
                && (half == 0 || since > 68) && !p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem())) {
            if (p.distanceTo(boss) > 14 || p.distanceTo(boss) < 2) reposition(p, false);
            cast(p);
        }
        boolean recording = elapsed >= 6 && elapsed < 74 || since >= 5 && since < 73;
        return new Frame(boss.getId(), kind.id() + "-" + (shot == null ? "" : shot), portrait || awakened, recording, false);
    }

    private void activate(ServerPlayer p) {
        var bag = p.getInventory();
        var gift = item(kind.trophy());
        int found = bag.findSlotMatchingItem(gift.getDefaultInstance());
        check(found >= 0 && bag.countItem(gift) == 1, "reward missing or duplicate " + kind);
        var prize = bag.getItem(found);
        bag.setItem(found, ItemStack.EMPTY);
        p.setItemInHand(MAIN, prize);
        var effect = switch (kind) {
            case BELL_HARE -> MobEffects.JUMP;
            case DEW_CRANE -> MobEffects.SLOW_FALLING;
            case SPRING_FOX -> MobEffects.WATER_BREATHING;
            case MOONVEIL_HART -> MobEffects.ABSORPTION;
            case CINDER_LION -> MobEffects.FIRE_RESISTANCE;
            case MAGMA_SCORPION -> MobEffects.DIG_SPEED;
            case EMBER_PHOENIX -> MobEffects.REGENERATION;
            case ASTRAL_RAY -> MobEffects.MOVEMENT_SPEED;
            case ECLIPSE_DRAKE -> MobEffects.DAMAGE_RESISTANCE;
        };
        int[] seconds = {12,15,24,8,20,16,6,12,8};
        int[] amplifiers = {1,0,0,1,0,1,1,1,1};
        var stronger = new net.minecraft.world.effect.MobEffectInstance(effect, 40, 2);
        check(p.addEffect(stronger) && !use(p) && p.getEffect(effect) == stronger
                && !p.getCooldowns().isOnCooldown(gift) && bag.countItem(gift) == 1,
                "overwrote stronger effect or spent cooldown " + kind);
        p.removeEffect(effect);
        check(use(p), "activate " + kind);
        var active = p.getEffect(effect);
        check(active != null && active.getDuration() == seconds[rank-1] * 20 && active.getAmplifier() == amplifiers[rank-1],
                "effect " + kind);
        check(!use(p) && bag.countItem(gift) == 1, "instant reuse or consumption " + kind);
        for (var other : GuardianKind.values()) {
            if (other.isHart() == kind.isHart()) check(p.getCooldowns().isOnCooldown(item(other.trophy())), "cooldown " + other);
        }
        if (!kind.isHart()) lastUse = p.tickCount;
        p.inventoryMenu.broadcastFullState();
        System.out.println("GUARDIAN_REWARD " + kind + " item=" + gift + " blessing=" + active
                + " stronger-kept=true won-all=" + GuardianJournal.complete(p));
    }

    private Frame celebrate(ServerPlayer p) {
        if (victory == 0) {
            check(boss.isDeadOrDying() && seen.containsAll(List.of(Stance.ASCEND, Stance.REST))
                    && seen.stream().anyMatch(s -> s == Stance.GATHER || s == Stance.REAR || s == Stance.STARFALL),
                    "missing combat phases " + kind + " " + seen);
            victory = p.tickCount;
            if (WALK) {
                blows = p.getMainHandItem().getDamageValue();
                check(walked > 3 && longestStep < 2.5 && blows > 0, "invalid movement " + kind + " " + longestStep);
                System.out.println("GUARDIAN_WALK rank=" + rank + " blocks=" + walked + " longest=" + longestStep
                        + " casts=" + blows + " minHP=" + lowHealth + " ticks=" + boss.tickCount);
            }
            System.out.println("GUARDIAN_VICTORY rank=" + rank + " kind=" + kind + " hits=" + blows
                    + " ticks=" + boss.tickCount + " low-HP=" + lowHealth + " moves=" + reposition + " seen=" + seen);
        }
        int since = p.tickCount - victory;
        if (since < 30) return WALK && rank == 9 ? new Frame(-1, "-", false, true, false) : WAIT;
        if (rank <= 2 && p.getOffhandItem().is(item(kind.trophy()))) {
            if (p.tickCount - finished < 43) return WAIT;
            if (p.tickCount - finished < 53) return new Frame(-1, kind.id() + "-offhand", false, false, false);
            p.setItemInHand(MAIN, p.getOffhandItem());
            p.setItemInHand(OFF, ItemStack.EMPTY);
            p.inventoryMenu.broadcastFullState();
        }
        if (p.getMainHandItem().is(item(kind.trophy()))) {
            if (rank <= 2 && p.tickCount - finished >= 26 && p.tickCount - finished < 43) {
                p.setItemInHand(OFF, p.getMainHandItem());
                p.setItemInHand(MAIN, ItemStack.EMPTY);
                p.inventoryMenu.broadcastFullState();
                return WAIT;
            }
            if (p.tickCount - finished < 12) return WAIT;
            if (p.tickCount - finished < 35) return new Frame(-1, kind.id() + "-reward", false, false, false);
            p.getInventory().setItem(9 + rank, p.getMainHandItem());
            p.setItemInHand(MAIN, ItemStack.EMPTY);
            boss = null;
            kind = null;
            return WAIT;
        }
        if (!kind.isHart() && lastUse > 0) {
            boolean cooldown = p.getCooldowns().isOnCooldown(item(kind.trophy()));
            int dt = p.tickCount - lastUse;
            check(cooldown == (dt < 600), "shared cooldown at " + dt);
            if (cooldown) return WAIT;
        }
        checkQuests(p, rank);
        activate(p);
        finished = p.tickCount;
        return WAIT;
    }

    private static void checkBook(ServerPlayer p, boolean guardian) {
        p.setItemInHand(MAIN, new ItemStack(item("field_guide")));
        p.setItemInHand(OFF, guardian ? new ItemStack(item("cherry_crystal")) : ItemStack.EMPTY);
        p.inventoryMenu.broadcastFullState();
        check(use(p), "open field guide");
        var book = p.getMainHandItem().get(DataComponents.WRITTEN_BOOK_CONTENT);
        check(book != null && book.pages().size() == (guardian ? 13 : 100), "journal page count");
        if (guardian) {
            String index = book.pages().getFirst().raw().getString();
            check(index.chars().filter(ch -> ch == '+').count() >= 9, "journal victories " + index);
            check(p.getOffhandItem().is(item("cherry_crystal")), "crystal consumed by journal");
        }
        System.out.println("GUARDIAN_BOOK pages=" + book.pages().size());
    }

    // Run this only after the full nine fights. Skip the first 4:58 of a separate timeout probe.
    private Frame expiryProbe(ServerPlayer p) {
        if (expiring == null) {
            checkQuests(p, 9);
            place(p, p.serverLevel(), 0, 3);
            p.setItemInHand(MAIN, new ItemStack(item("cherry_crystal")));
            p.setItemInHand(OFF, new ItemStack(Items.DRAGON_BREATH));
            offer(p);
            var list = p.level().getEntitiesOfClass(GuardianEncounter.class, SITE, GuardianEncounter::isAlive);
            check(list.size() == 1 && p.getOffhandItem().is(Items.GLASS_BOTTLE), "timeout probe summon");
            expiring = list.getFirst();
            expiring.tickCount = 5958;
            timeoutStart = p.tickCount;
            place(p, p.serverLevel(), 0, 7);
            p.inventoryMenu.broadcastFullState();
            return WAIT;
        }
        int elapsed = p.tickCount - timeoutStart;
        if (elapsed < 41) {
            check(expiring.isAlive(), "premature timeout");
            return new Frame(expiring.getId(), elapsed >= 32 ? "countdown" : null, false, false, false);
        }
        if (elapsed < 51) return WAIT;
        check(expiring.isRemoved() && p.level().getEntitiesOfClass(GuardianEncounter.class, SITE).isEmpty(),
                "expired guardian retained");
        if (elapsed < 64) return new Frame(-1, "timeout", false, false, false);
        checkQuests(p, 9);
        System.out.println("GUARDIAN_TIMEOUT_PASS tick=" + expiring.tickCount + " no duplicate reward");
        System.out.println("GUARDIAN_FINALE personal=9/9 FTB=9+1 cooldown=480t journal=13+100");
        return new Frame(-1, null, false, false, true);
    }

    Frame step(ServerPlayer p, boolean reopen) {
        if (!initialized) {
            initialized = true;
            if (reopen) {
                checkQuests(p, 9);
                System.out.println("GUARDIAN_REOPEN 9/9 + finale, all rewards retained");
                return new Frame(-1, null, false, false, true);
            }
            p.server.setDifficulty(Difficulty.NORMAL, true);
            var over = p.server.overworld();
            over.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, p.server);
            over.setWeatherParameters(20000, 0, false, false);
            p.stopRiding();
            p.setGameMode(GameType.SURVIVAL);
            p.getInventory().clearContent();
            p.getInventory().selected = 0;
            for (var spirit : p.level().getEntitiesOfClass(com.abyssredemption.absmod.entity.BladeSpiritEntity.class,
                    p.getBoundingBox().inflate(120), entity -> p.getUUID().equals(entity.ownerId()) && entity.active())) {
                com.abyssredemption.absmod.spirit.SpiritTransformationService.recall(p, spirit, 34);
            }
            p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
            p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
            p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
            p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
            if (WALK) {
                var protection = p.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                        .getHolderOrThrow(net.minecraft.world.item.enchantment.Enchantments.PROTECTION);
                for (var armor : p.getArmorSlots()) armor.enchant(protection, 4);
            }
            checkQuests(p, 0);
        }
        check(p.isAlive(), "participant died during " + kind);
        long now = p.server.getTickCount();
        if (now == previousTime) return WAIT;
        previousTime = now;
        if (kind == null && rank == 9) {
            int dt = p.tickCount - lastUse;
            boolean cooldown = p.getCooldowns().isOnCooldown(item(GuardianKind.BELL_HARE.trophy()));
            check(cooldown == (dt < 480), "reduced cooldown at " + dt);
            if (cooldown) return WAIT;
            if (!journal) {
                checkQuests(p, 9);
                journal = true;
                checkBook(p, true);
                return WAIT;
            }
            if (dt < 525) return WAIT;
            if (p.getOffhandItem().is(item("cherry_crystal"))) {
                checkBook(p, false);
                return WAIT;
            }
            if (dt < 570) return WAIT;
            return expiryProbe(p);
        }
        if (kind == null) {
            kind = GuardianKind.values()[rank++];
            prepare(p);
            return WAIT;
        }
        check(p.tickCount - start < 2400, "trial timeout " + kind + " hp=" + (boss == null ? -1 : boss.getHealth()));
        if (boss == null) {
            if (p.tickCount - start > 55) summon(p);
            return WAIT;
        }
        if (!boss.isAlive()) return celebrate(p);
        return fight(p);
    }
}
