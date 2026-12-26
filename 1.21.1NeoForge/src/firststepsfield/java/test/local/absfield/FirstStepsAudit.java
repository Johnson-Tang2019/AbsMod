package test.local.absfield;

import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingExperienceDropEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;

/** Server-thread observations for the guided route. Only setup and adding adult husks change the world. */
final class FirstStepsAudit {
    static final long OPEN = 0x56D0715C11000044L;
    static final boolean FULL = Boolean.getBoolean("absmod.firstStepsFull");
    static final int ROUNDS = FULL ? 33 : 5;
    static final int[] REQUIREMENTS = {0, 4, 12, 30};
    static final BlockPos TABLE = new BlockPos(-2, 90, 0);
    private static final String[] TASKS = {"open", "first", "rank_1", "awaken", "change", "rank_2", "rank_3", "champion"};
    private final List<Item> crafted = new ArrayList<>();
    private ServerPlayer owner;
    private ItemStack blade;
    private UUID identity;
    private Husk target;
    private int hits, drops, xp, orbs, gain, levelsPaid, payments, previousWear, procs;
    private int touches, levelBefore, hitCount, speedTicks, speedAmp;
    private final int[] activations = new int[4];
    private int beforeProcs, beforeCooldown, nextRank;
    private long start, procAt, defeatAt;
    private float fractionBefore;
    private boolean incorrectSource, pursued;

    static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", id)).orElseThrow();
    }

    void setup(ServerPlayer p) {
        var level = p.serverLevel();
        owner = p;
        start = level.getGameTime();
        survival(p);
        check(p.experienceLevel == 0 && p.experienceProgress == 0 && p.totalExperience == 0, "nonzero start");
        check(p.getInventory().isEmpty() && !p.hasEffect(MobEffects.MOVEMENT_SPEED), "unexpected starting equipment or status");
        for (int x = -8; x <= 8; x++) {
            for (int z = -16; z <= 16; z++) {
                var at = new BlockPos(x, 89, z);
                boolean edge = Math.abs(x) == 8 || Math.abs(z) == 16;
                level.setBlockAndUpdate(at, (edge ? Blocks.CHERRY_PLANKS : Blocks.SMOOTH_QUARTZ).defaultBlockState());
                if (edge) {
                    level.setBlockAndUpdate(at.above(), Blocks.CHERRY_FENCE.defaultBlockState());
                    if (Math.abs(x) == 8 && z % 8 == 0)
                        level.setBlockAndUpdate(at.above(2), Blocks.LANTERN.defaultBlockState());
                }
            }
        }
        level.setBlockAndUpdate(TABLE, Blocks.CRAFTING_TABLE.defaultBlockState());
        p.teleportTo(level, .5, 90, .5, Set.of(), 90, 28);
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
        p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.IRON_LEGGINGS));
        p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.IRON_BOOTS));
        var bag = p.getInventory();
        bag.setItem(9, new ItemStack(Items.DIAMOND, 2));
        bag.setItem(10, new ItemStack(Items.STICK));
        bag.setItem(11, new ItemStack(Items.AMETHYST_SHARD, 16));
        bag.setItem(12, new ItemStack(Items.PINK_DYE, 2));
        bag.setItem(13, new ItemStack(Items.COD));
        bag.setItem(14, new ItemStack(Items.GOLD_INGOT));
        bag.setItem(15, new ItemStack(Items.PINK_PETALS, 4));
        if (FULL) {
            // Include another copy of the final cost so a duplicate payment would be observable.
            bag.setItem(16, new ItemStack(item("cherry_crystal"), 10));
            bag.setItem(17, new ItemStack(item("rose_gold_ingot"), 5));
            bag.setItem(18, new ItemStack(Items.ECHO_SHARD, 2));
        }
        p.inventoryMenu.broadcastChanges();
        tasks(p, 0);
        NeoForge.EVENT_BUS.addListener(this::crafted);
        NeoForge.EVENT_BUS.addListener(this::damage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::drop);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::pickup);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::xpChange);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::levelChange);
        NeoForge.EVENT_BUS.addListener(this::effect);
        System.out.println("STEPS_START levels=0 xp=0 survival=true easy=true mobLoot=true");
    }

    private void survival(ServerPlayer p) {
        check(p == owner && p.isAlive() && !p.getAbilities().invulnerable
                && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && p.level().getDifficulty() == Difficulty.EASY
                && p.level().getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT), "not an eligible survival run");
    }

    private void crafted(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() == owner) {
            var item = event.getCrafting().getItem();
            crafted.add(item);
            System.out.println("STEPS_CRAFT item=" + BuiltInRegistries.ITEM.getKey(item));
        }
    }

    private void damage(LivingDamageEvent.Post event) {
        if (event.getEntity() != target) return;
        if (event.getSource().getEntity() != owner || event.getSource().getDirectEntity() != owner
                || owner.getMainHandItem() != blade || event.getNewDamage() <= 0) incorrectSource = true;
        if (target.getTarget() == owner) pursued = true;
        if (event.getNewDamage() > 0) hits++;
        System.out.println("STEPS_HIT entity=" + target.getId() + " damage=" + event.getNewDamage()
                + " hp=" + target.getHealth() + " distance=" + owner.distanceTo(target));
    }

    private void drop(LivingExperienceDropEvent event) {
        if (event.getEntity() != target) return;
        if (event.getAttackingPlayer() != owner || event.getOriginalExperience() != 5) incorrectSource = true;
        // This event is still inside death handling, before the deferred mastery commit.
        defeatAt = owner.level().getGameTime();
        beforeCooldown = MasteryCombat.cooldownTicks(owner);
        drops += event.getDroppedExperience();
    }

    private void pickup(PlayerXpEvent.PickupXp event) {
        if (event.getEntity() == owner) {
            orbs += event.getOrb().getValue();
            touches++;
        }
    }

    private void xpChange(PlayerXpEvent.XpChange event) {
        if (event.getEntity() == owner) xp += event.getAmount();
    }

    private void levelChange(PlayerXpEvent.LevelChange event) {
        if (event.getEntity() != owner) return;
        if (event.getLevels() < 0) {
            levelsPaid -= event.getLevels();
            payments++;
        } else gain += event.getLevels();
    }

    private void effect(MobEffectEvent.Added event) {
        if (event.getEntity() == owner && event.getEffectInstance().is(MobEffects.MOVEMENT_SPEED)) {
            procs++;
            procAt = owner.serverLevel().getGameTime();
            speedTicks = event.getEffectInstance().getDuration();
            speedAmp = event.getEffectInstance().getAmplifier();
        }
    }

    private static void tasks(ServerPlayer p, int expected) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        int vanilla = 0, ftb = 0;
        for (int i = 0; i < TASKS.length; i++) {
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/tempering/" + TASKS[i]);
            if (p.getAdvancements().getOrStartProgress(p.server.getAdvancements().get(id)).isDone()) vanilla |= 1 << i;
            if (team.isCompleted(file.getQuest(OPEN + i))) ftb |= 1 << i;
        }
        System.out.println("STEPS_TASKS expected=" + expected + " personal=" + vanilla + " ftb=" + ftb);
        check(vanilla == expected && ftb == expected, "incorrect personal or FTB task state");
    }

    private void progress(ServerPlayer p, int kills, int rank) {
        survival(p);
        var bag = p.getInventory();
        var record = blade.get(WeaponMastery.COMPONENT);
        if (identity == null && kills == 1 && record != null) identity = record.id();
        check(bag.getItem(0) == blade && bag.countItem(item("meow_blade")) == 1 && bag.countItem(item("resonance_heart")) == 1,
                "weapon or heart replaced");
        check(kills == 0 ? record == null : record != null && record.id().equals(identity), "history identity changed");
        check(WeaponMastery.read(blade).equals(new WeaponMastery.Progress(kills, kills, rank, rank == 0 ? 0 : 2)),
                "unexpected growth " + WeaponMastery.read(blade));
        int crystals = rank == 3 ? 4 : rank == 2 ? 8 : 10;
        check(bag.countItem(Items.AMETHYST_SHARD) == (rank > 0 ? 4 : 8)
                && bag.countItem(Items.PINK_PETALS) == (rank > 0 ? 2 : 4)
                && bag.countItem(item("cherry_crystal")) == (FULL ? crystals : 0)
                && bag.countItem(item("rose_gold_ingot")) == (FULL ? crystals / 2 : 0)
                && bag.countItem(Items.ECHO_SHARD) == (FULL ? rank == 3 ? 1 : 2 : 0),
                "incorrect material cost");
        check(drops == 5 * kills && orbs == drops && xp == orbs && p.totalExperience == xp, "XP source or pickup");
        check(gain - levelsPaid == p.experienceLevel && levelsPaid == rank * (rank + 1) / 2 && payments == rank,
                "incorrect level charge");
        long now = p.serverLevel().getGameTime();
        check(MasteryCombat.cooldownTicks(p) == (procs == 0 ? 0 : Math.max(0, procAt + 200 - now)),
                "cooldown reset or drift at " + kills + " kills");
        if (kills < 5) check(procs == 0 && MasteryCombat.cooldownTicks(p) == 0, "premature activation");
    }

    void afterCraft(ServerPlayer p) {
        check(p.containerMenu == p.inventoryMenu && p.inventoryMenu.getCarried().isEmpty(), "craft session open");
        check(crafted.equals(List.of(Items.DIAMOND_SWORD, item("meow_blade"), item("resonance_heart"))),
                "server crafting events " + crafted);
        blade = p.getInventory().getItem(0);
        check(p.getMainHandItem() == blade && p.getInventory().getItem(1).is(item("resonance_heart"))
                && blade.getDamageValue() == 0, "crafted equipment mismatch");
        for (var item : List.of(Items.DIAMOND, Items.STICK, Items.DIAMOND_SWORD, Items.PINK_DYE, Items.COD, Items.GOLD_INGOT))
            check(p.getInventory().countItem(item) == 0, "unused ingredient " + item);
        progress(p, 0, 0);
        tasks(p, 0);
        System.out.println("STEPS_FRESH kills=0 points=0 level=0 rank=0");
    }

    int spawn(ServerPlayer p) {
        survival(p);
        check(p.getMainHandItem() == blade && (target == null || !target.isAlive()), "wrong weapon or overlapping encounters");
        var level = p.serverLevel();
        target = EntityType.HUSK.create(level);
        boolean south = p.getZ() < 3;
        target.moveTo(p.getX(), 90, p.getZ() + (south ? 6 : -6), south ? 180 : 0, 0);
        check(target.getHealth() == 20 && target.getMaxHealth() == 20 && !target.isBaby() && !target.isNoAi()
                && level.noCollision(target) && level.addFreshEntity(target), "invalid husk");
        pursued = false;
        hitCount = hits;
        beforeProcs = procs;
        defeatAt = -1;
        System.out.println("STEPS_SPAWN entity=" + target.getId() + " hp=" + target.getHealth() + " ai=" + !target.isNoAi());
        return target.getId();
    }

    boolean triggered() {
        return procs != beforeProcs;
    }

    void kill(ServerPlayer p, int round) {
        int rank = payments;
        progress(p, round, rank);
        check(target.isDeadOrDying() && !target.isNoAi() && !incorrectSource && pursued
                && defeatAt > 0 && hits - hitCount >= 2 && blade.getDamageValue() > previousWear,
                "incomplete fight " + round);
        previousWear = blade.getDamageValue();
        tasks(p, rank == 0 ? 2 : rank == 1 ? 15 : rank == 2 ? 47 : 111);
        System.out.println("STEPS_KILL round=" + round + " id=" + identity + " hits=" + (hits - hitCount)
                + " wear=" + previousWear + " points=" + WeaponMastery.read(blade).points() + " hp=" + p.getHealth()
                + " drops=" + drops + " pickup=" + orbs + " touches=" + touches + " level=" + p.experienceLevel
                + " elapsed=" + (p.serverLevel().getGameTime() - start) + " rank=" + rank
                + " defeat=" + defeatAt + " before=" + beforeCooldown + " triggers=" + procs
                + " cooldown=" + MasteryCombat.cooldownTicks(p) + " hunger=" + p.getFoodData().getFoodLevel());
        if (procs > beforeProcs) {
            long elapsed = p.serverLevel().getGameTime() - procAt;
            check(rank > 0 && procs == beforeProcs + 1 && speedTicks == 20 * (2 * rank + 1) && speedAmp == 0
                    && procAt >= defeatAt + beforeCooldown && elapsed >= 0 && elapsed < 200,
                    "speed or shared timer mismatch");
            activations[rank]++;
            System.out.println("STEPS_ART procs=" + procs + " speedTicks=" + speedTicks + " amplifier=" + speedAmp
                    + " cooldown=" + MasteryCombat.cooldownTicks(p) + " elapsed=" + elapsed
                    + " round=" + round + " rank=" + rank + " tick=" + procAt);
        } else {
            check(rank == 0 || beforeCooldown > 0, "eligible defeat did not trigger " + round);
        }
        if (round == ROUNDS) {
            for (int i = 1; i <= rank; i++) check(activations[i] > 0, "no activation at rank " + i);
            check(rank == (FULL ? 3 : 1) && (!FULL || procs < ROUNDS - 4), "incomplete cooldown coverage");
            System.out.println("STEPS_FINAL hits=" + hits + " ranks=" + rank + " costs=" + levelsPaid
                    + " first=" + activations[1] + " second=" + activations[2] + " third=" + activations[3]
                    + " blocked=" + (round - 4 - procs) + " deadline=" + (procAt + 200)
                    + " elapsed=" + (p.serverLevel().getGameTime() - start) + " " + balance(p));
        }
    }

    private static String balance(ServerPlayer p) {
        var bag = p.getInventory();
        return "level=" + p.experienceLevel + " shards=" + bag.countItem(Items.AMETHYST_SHARD)
                + " petals=" + bag.countItem(Items.PINK_PETALS) + " crystals=" + bag.countItem(item("cherry_crystal"))
                + " ingots=" + bag.countItem(item("rose_gold_ingot")) + " echoes=" + bag.countItem(Items.ECHO_SHARD);
    }

    void beforePay(ServerPlayer p) {
        nextRank = payments + 1;
        int points = REQUIREMENTS[nextRank];
        progress(p, points, nextRank - 1);
        tasks(p, nextRank == 1 ? 3 : nextRank == 2 ? 15 : 47);
        check(p.containerMenu instanceof TemperingMenu m && m.weapon() == blade && m.check(false, 2) == TemperingMenu.State.READY,
                "wrong server preview");
        levelBefore = p.experienceLevel;
        fractionBefore = p.experienceProgress;
        check(levelBefore >= nextRank * 2 && previousWear == blade.getDamageValue(), "unexpected pre-payment state");
        System.out.println("STEPS_READY id=" + identity + " points=" + points + " " + balance(p));
    }

    void paid(ServerPlayer p) {
        int points = REQUIREMENTS[nextRank];
        progress(p, points, nextRank);
        tasks(p, nextRank == 1 ? 7 : nextRank == 2 ? 47 : 111);
        check(p.experienceLevel == levelBefore - nextRank && p.experienceProgress == fractionBefore
                && previousWear == blade.getDamageValue(), "extra level, XP fraction or durability changed");
        System.out.println("STEPS_PAID id=" + identity + " points=" + points + " rank=" + nextRank
                + " art=2 " + balance(p) + " charges=" + payments + " elapsed=" + (p.serverLevel().getGameTime() - start));
    }
}
