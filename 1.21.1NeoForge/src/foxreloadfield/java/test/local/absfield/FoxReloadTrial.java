package test.local.absfield;

import com.abyssredemption.absmod.boss.BlossomGuardian;
import com.abyssredemption.absmod.boss.DuelRecords;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.GuardianRoleReviews;
import com.abyssredemption.absmod.boss.GuardianDamage;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFinishReloadEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.DefaultGunAttachments;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.AdvancementTask;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Server-side oracle using only real shot, reload and damage events plus player and fox state. */
final class FoxReloadTrial {
    enum Plan { EMPTY, SKIP, LATE_START, LATE_FINISH, INTERRUPT, SWAP_BACK, EARLY, EXPIRED, RETREAT, DELAYED, QUICK, DARK }
    static final boolean BOUNDARIES = Boolean.getBoolean("absmod.foxBoundaries");
    static final Plan[] PLANS = BOUNDARIES ? new Plan[] {Plan.LATE_FINISH, Plan.EARLY, Plan.DELAYED, Plan.EXPIRED}
            : Plan.values();
    static final GuardianKind KIND = GuardianKind.SPRING_FOX;
    static final BlockPos ALTAR = new BlockPos(0, 99, 0);
    static final Vec3 CENTER = Vec3.atBottomCenterOf(ALTAR.above());
    static final String GOAL = "progression/duel/fox_reload";
    private static final Vec3 START = CENTER.add(0, 0, 2.8);
    private record Shot(long at, boolean vulnerable) {}
    private final Map<UUID, Shot> fired = new HashMap<>();
    private ServerPlayer player;
    private BlossomGuardian fox;
    private UUID original, spare;
    private ItemStack rifle;
    private Vec3 location;
    private int round, gestures, hits, losses, victories, grants, attempts, last = -1, best = -1;
    private int success, ticks, initial, halfAmmo, reserve, loaded;
    private long half, resumed, start;
    private boolean changed, witnessed, startedAwake, completed;
    private float hp;
    private double walk;
    Plan plan;
    volatile boolean ended, exiting;
    volatile int entityId = -1;

    static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(id)).orElseThrow();
    }

    private void log(String event, String text) {
        System.out.println("FOX_" + event + " round=" + round + " tick=" + player.level().getGameTime() + " " + text);
    }

    private static UUID id(ItemStack gun) {
        return gun.get(WeaponMastery.COMPONENT).id();
    }

    private long now() { return player.level().getGameTime(); }
    private int capacity() { return plan == Plan.DARK ? 30 : 28; }
    private String key() { return plan == Plan.DARK ? "dark_blossom_gun_stage_4" : "blossom_gun_stage_3"; }

    private ItemStack gun() {
        var key = Petalweaver.id(key());
        var stack = GunItemBuilder.create().setId(key).setCount(1).setAmmoCount(capacity()).setFireMode(FireMode.AUTO)
                .putAllVirtualAttachment(DefaultGunAttachments.defaults(key)).build(player.registryAccess());
        check(WeaponMastery.imprint(stack, 0, 0), "Untracked rifle");
        return stack;
    }

    private int magazine() {
        var gun = IGun.getIGunOrNull(rifle);
        check(player.getInventory().getItem(1) == rifle && gun != null && gun.getFireMode(rifle) == FireMode.AUTO
                && Petalweaver.id(key()).equals(gun.getGunId(rifle)) && original.equals(id(rifle)), "Changed gun");
        return gun.getCurrentAmmoCount(rifle);
    }

    private int stock() {
        return player.getInventory().items.stream().filter(s -> s.getItem() instanceof IAmmo ammo
                && Petalweaver.AMMO.equals(ammo.getAmmoId(s))).mapToInt(ItemStack::getCount).sum();
    }

    private void archive(int from) {
        var bag = player.getInventory();
        for (int slot = bag.items.size() - 1; slot >= 9; slot--) {
            if (slot >= 16 && slot < 24 || !bag.getItem(slot).isEmpty()) continue;
            bag.setItem(slot, bag.removeItemNoUpdate(from));
            return;
        }
        throw new AssertionError("No free slot to preserve the previous item");
    }

    void prepare(ServerPlayer p, int index) {
        check(fox == null || ended && fox.isRemoved(), "Previous fox still present");
        player = p;
        fox = null;
        entityId = -1;
        ended = exiting = false;
        plan = PLANS[index - 1];
        round = index;
        hits = losses = ticks = halfAmmo = 0;
        resumed = half = start = -1;
        changed = witnessed = startedAwake = completed = false;
        fired.clear();
        success = -1;
        walk = 0;
        var level = p.serverLevel();
        var bag = p.getInventory();
        if (round == 1) {
            bag.clearContent();
            for (int x = -40; x <= 40; x++) for (int z = -40; z <= 40; z++) {
                var floor = x % 5 == 0 && z % 5 == 0 ? Blocks.SEA_LANTERN : Blocks.CHERRY_PLANKS;
                level.setBlock(ALTAR.offset(x, 0, z), floor.defaultBlockState(), 2);
            }
            level.setBlockAndUpdate(ALTAR, KIND.altar().defaultBlockState());
            level.setDayTime(16000);
            bag.setItem(0, new ItemStack(item("cherry_crystal"), PLANS.length + 1));
            bag.setItem(2, gun());
            spare = id(bag.getItem(2));
        } else {
            archive(1);
        }
        p.removeAllEffects();
        p.setHealth(20);
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5);
        p.getFoodData().setExhaustion(0);
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        check(p.getOffhandItem().isEmpty(), "Previous offering retained");
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(KIND.offering()));
        for (int slot = 16; slot < 24; ++slot) {
            var old = bag.getItem(slot);
            if (!old.isEmpty() && (!(old.getItem() instanceof IAmmo ammo)
                    || !Petalweaver.AMMO.equals(ammo.getAmmoId(old)))) archive(slot);
            bag.setItem(slot, AmmoItemBuilder.create().setId(Petalweaver.AMMO).setCount(64).build());
        }
        initial = stock();
        rifle = gun();
        bag.setItem(1, rifle);
        original = id(bag.getItem(1));
        p.teleportTo(level, START.x, START.y + .125, START.z, Set.of(), 180, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.inventoryMenu.broadcastFullState();
        log("PLAN", "case=" + plan + " original=" + original + " spare=" + spare + " key=" + key()
                + " stock=" + initial + " magazine=" + magazine());
    }

    void listen(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, true, PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() == player && event.getHand() == InteractionHand.MAIN_HAND
                    && event.getPos().equals(ALTAR) && event.getFace() == Direction.UP && player.isShiftKeyDown())
                ++gestures;
        });
        bus.addListener(this::spawn);
        bus.addListener(this::motion);
        bus.addListener(EventPriority.LOWEST, GunReloadEvent.class, event -> {
            if (event.getLogicalSide() == LogicalSide.SERVER && event.getEntity() == player && !event.isCanceled())
                begin(event.getGunItemStack());
        });
        bus.addListener((GunFinishReloadEvent event) -> {
            if (event.getLogicalSide() == LogicalSide.SERVER && event.getEntity() == player)
                finish(event.getGunItemStack());
        });
        bus.addListener(this::track);
        bus.addListener(this::damage);
        bus.addListener(this::death);
        bus.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getEntity() != fox || ended) return;
            check(exiting && hp > 0 && player.position().distanceTo(CENTER) > 32, "Unplanned removal");
            log("LEAVE", "distance=" + player.position().distanceTo(CENTER) + " hp=" + hp);
            ended = true;
        });
        bus.addListener((AdvancementProgressEvent event) -> {
            if (event.getEntity() == player && event.getAdvancement().id().equals(Petalweaver.id(GOAL))
                    && event.getProgressType() == AdvancementProgressEvent.ProgressType.GRANT
                    && event.getAdvancementProgress().isDone()) {
                check(ended && hp == 0 && success >= 0 && ++grants == 1, "Early or duplicate grant");
                log("GRANT", "owner=" + player.getUUID());
            }
        });
    }

    private void begin(ItemStack stack) {
        check(stack == rifle && player.getMainHandItem() == rifle, "Foreign reload request");
        start = now();
        loaded = magazine();
        reserve = stock();
        witnessed = false;
        startedAwake = fox.stance() == Stance.ASCEND;
        log("BEGIN", "phase=" + fox.stance() + " magazine=" + loaded + " stock=" + reserve);
    }

    private void finish(ItemStack stack) {
        check(start >= 0 && stack == rifle && now() > start && magazine() == capacity()
                && stock() == reserve - capacity() + loaded, "Invalid reload or reserve");
        boolean eligible = startedAwake && fox.stance() == Stance.ASCEND && witnessed && !changed
                && halfAmmo > 0 && loaded > 0 && magazine() > loaded && player.getMainHandItem() == rifle;
        if (eligible) completed = true;
        log("FINISH", "phase=" + fox.stance() + " magazine=" + magazine() + " stock=" + stock()
                + " tactical=" + witnessed + " eligible=" + eligible);
        start = -1;
    }

    private void spawn(EntityJoinLevelEvent event) {
        if (player == null || event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof EntityKineticBullet bullet && bullet.getOwner() == player) {
            check(fox != null && !event.loadedFromDisk() && player.getMainHandItem() == rifle
                    && Petalweaver.id(key()).equals(bullet.getGunId()) && MasteryCombat.boundProjectile(player, bullet)
                    && original.equals(bullet.getPersistentData().getUUID("absmod:mastery_weapon")), "Foreign projectile");
            boolean vulnerable = fox.awakened() && fox.stance() != Stance.ASCEND;
            check(fired.put(bullet.getUUID(), new Shot(now(), vulnerable)) == null, "Duplicate bullet");
            log("SHOT", "bullet=" + bullet.getUUID() + " gun=" + original + " phase=" + fox.stance()
                    + " vulnerable=" + vulnerable);
            return;
        }
        if (!(event.getEntity() instanceof GuardianEncounter boss)) return;
        check(fox == null && boss instanceof BlossomGuardian && boss.kind() == KIND && boss.getHealth() == KIND.health()
                && boss.getMaxHealth() == KIND.health() && !boss.isNoAi() && !boss.awakened()
                && boss.position().distanceToSqr(CENTER) < .001 && player.position().distanceToSqr(START) < .001
                && player.level().dimension() == Level.OVERWORLD && player.level().getDifficulty() == Difficulty.NORMAL
                && player.level().getDayTime() == 16000 && player.getHealth() == 20 && player.getArmorValue() == 20
                && player.getActiveEffects().isEmpty(), "Unmatched entry");
        location = player.position();
        fox = (BlossomGuardian) boss;
        hp = fox.getHealth();
        entityId = fox.getId();
        log("START", "target=" + fox.getUUID() + " hp=" + hp);
    }

    private void motion(PlayerTickEvent.Post event) {
        if (event.getEntity() != player || fox == null || ended) return;
        check(player.isAlive() && !player.getAbilities().invulnerable && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.level() == fox.level() && fox.isAlive() && !fox.isNoAi(), "Invalid player state");
        double step = location.distanceTo(player.position());
        check(step < 2.5, "Unexpected displacement");
        walk += step;
        location = player.position();
        var state = IGunOperator.fromLivingEntity(player).getDataHolder().reloadStateType;
        boolean tactical = state != null && state.isReloadingTactical();
        if (start >= 0 && tactical) witnessed = true;
        if (half >= 0 && (resumed < 0 || now() - resumed <= 41)) {
            if (player.getMainHandItem() != rifle) changed = true;
            int slot = player.getInventory().selected;
            check(slot == 1 && player.getMainHandItem() == rifle || slot == 2 && spare.equals(id(player.getMainHandItem())),
                    "Wrong spare");
            log("SAMPLE", "phase=" + fox.stance() + " slot=" + slot + " tactical=" + tactical
                    + " magazine=" + magazine() + " stock=" + stock());
        }
    }

    private void track(EntityTickEvent.Post event) {
        if (event.getEntity() != fox || ended || !fox.awakened() || resumed >= 0 || fox.stance() == Stance.ASCEND) return;
        check(half >= 0 && fox.previousStance() == Stance.ASCEND, "Missed awakening transition");
        resumed = now();
        log("RESUME", "phase=" + fox.stance() + " magazine=" + magazine());
    }

    private void damage(LivingDamageEvent.Post event) {
        if (fox == null || ended) return;
        if (event.getEntity() == player && event.getNewDamage() > 0) {
            check(event.getSource().getDirectEntity() == fox, "Unrelated incoming damage");
            log("LOSS", "n=" + ++losses + " amount=" + event.getNewDamage());
        }
        if (event.getEntity() != fox || fox.getHealth() == hp) return;
        var source = event.getSource();
        var direct = source.getDirectEntity();
        check(hp > fox.getHealth() && fox.getHealth() >= 0 && fox.stance() != Stance.ASCEND
                && source.getEntity() == player && direct instanceof EntityKineticBullet bullet
                && MasteryCombat.boundProjectile(player, bullet) && fired.containsKey(direct.getUUID())
                && original.equals(bullet.getPersistentData().getUUID("absmod:mastery_weapon")), "Unauthorized damage");
        var shot = fired.get(direct.getUUID());
        log("HIT", "n=" + ++hits + " bullet=" + direct.getUUID() + " before=" + (double) hp
                + " after=" + (double) fox.getHealth() + " magazine=" + magazine());
        hp = fox.getHealth();
        if (hp == KIND.health() / 2) {
            check(half < 0 && player.getMainHandItem() == rifle, "Bad trigger");
            half = now();
            halfAmmo = magazine();
            log("HALF", "bullet=" + direct.getUUID() + " magazine=" + halfAmmo + " stock=" + stock());
        } else if (success < 0 && completed && !changed && resumed >= 0 && shot.vulnerable()
                && shot.at() >= resumed && now() - resumed <= 40 && player.getMainHandItem() == rifle) {
            success = Math.toIntExact(now() - resumed);
            log("FOLLOW", "bullet=" + direct.getUUID() + " delay=" + success);
            if (plan == Plan.RETREAT) exiting = true;
        }
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != fox) return;
        check(!ended && hp == 0 && fox.awakened() && resumed >= 0 && !exiting && event.getSource().getEntity() == player,
                "Invalid death");
        ticks = fox.tickCount;
        log("KILL", "target=" + fox.getUUID() + " ticks=" + ticks);
        ended = true;
    }

    private void progress() {
        var result = DuelRecords.snapshot(player, "fox_reload");
        check(DuelRecords.readable(player, "fox_reload") && result.wins() == attempts
                && result.last() == Math.max(0, last) && result.best() == Math.max(0, best), "Wrong public result");
        var saved = player.getPersistentData().getCompound("PlayerPersisted").getCompound("absmod:duel_techniques");
        if (attempts == 0) check(!saved.contains("fox_reload"), "Premature record");
        else {
            var row = saved.getCompound("fox_reload");
            check(saved.contains("schema", Tag.TAG_INT) && saved.getInt("schema") == 1
                    && row.contains("wins", Tag.TAG_INT) && row.getInt("wins") == attempts
                    && row.contains("best", Tag.TAG_INT) && row.getInt("best") == best
                    && row.contains("last", Tag.TAG_INT) && row.getInt("last") == last, "Wrong follow-up record " + row);
        }
        var goal = player.server.getAdvancements().get(Petalweaver.id(GOAL));
        check(goal != null && player.getAdvancements().getOrStartProgress(goal).isDone() == (attempts > 0)
                && grants == Math.min(1, attempts), "Wrong personal advancement");
        var file = ServerQuestFile.INSTANCE;
        var quest = file.getQuest(0x56D0715C110000D0L);
        check(quest != null && quest.getTasks().size() == 1 && quest.getRewards().isEmpty(), "Invalid optional quest");
        var task = quest.getTasks().iterator().next();
        var data = new CompoundTag();
        task.writeData(data, player.registryAccess());
        check(task instanceof AdvancementTask && task.getId() == 0x56D0715C220000D0L
                && data.getString("advancement").equals("absmod:" + GOAL)
                && file.getTeamData(player).orElseThrow().isCompleted(quest) == (attempts > 0), "Wrong FTB state");
    }

    void review(ServerPlayer p) {
        boolean victory = plan != Plan.RETREAT;
        boolean counter = plan == Plan.DELAYED || plan == Plan.QUICK || plan == Plan.DARK;
        check(p == player && ended && fox.isRemoved() && p.isAlive() && gestures == round && p.getOffhandItem().isEmpty()
                && (hp == 0) == victory && (success >= 0) == (counter || !victory), "Unexpected outcome " + plan);
        if (victory) victories++;
        if (counter) {
            attempts++;
            last = success;
            best = best < 0 ? last : Math.min(best, last);
        }
        var stats = GuardianReviews.snapshot(p, KIND);
        var roles = GuardianRoleReviews.snapshot(p, KIND);
        var bag = p.getInventory();
        var stack = bag.getItem(1);
        var mastery = WeaponMastery.read(stack);
        check(bag.countItem(item("cherry_crystal")) == PLANS.length + 1 - round
                && bag.countItem(item(KIND.trophy())) == victories && GuardianRewards.pending(p, KIND) == 0
                && stats.wins() == victories && (!victory || stats.hits() == hits && stats.losses() == losses
                && stats.last() == ticks && roles.amount(GuardianDamage.Source.GUN) == KIND.health())
                && id(stack).equals(original) && stack.getDamageValue() == 0
                && capacity() + initial - magazine() - stock() == fired.size()
                && mastery.kills() == (victory ? 1 : 0) && mastery.points() == (victory ? 5 : 0)
                && spare.equals(id(bag.getItem(2))) && IGun.getIGunOrNull(bag.getItem(2)).getCurrentAmmoCount(bag.getItem(2)) == 28,
                "Unexpected combat rewards");
        progress();
        log("REVIEW", "wins=" + victories + " hits=" + hits + " losses=" + losses + " shots=" + fired.size()
                + " stock=" + stock() + " magazine=" + magazine()
                + " grants=" + grants + " accepted=" + attempts + " last=" + last + " best=" + best + " walk=" + walk);
    }
}
