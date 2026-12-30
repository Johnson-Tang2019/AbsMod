package test.local.absfield;

import com.abyssredemption.absmod.boss.DuelRecords;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.GuardianRoleReviews;
import com.abyssredemption.absmod.boss.GuardianZone;
import com.abyssredemption.absmod.boss.GuardianDamage;
import com.abyssredemption.absmod.boss.MoonveilHart;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.AdvancementTask;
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
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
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
import net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Observes the regular ritual, player motion, real starfall and authorized damage independently of the challenge. */
final class HartCounterTrial {
    enum Plan { HEALTH, ABSORPTION, CONTINUE, STAY, SWAP_WARNING, SWAP_REST, MISSED, DARK, RETREAT, DELAYED, RETRY, QUICK, TWICE }
    static final GuardianKind KIND = GuardianKind.MOONVEIL_HART;
    static final BlockPos ALTAR = new BlockPos(0, 99, 0);
    static final Vec3 CENTER = Vec3.atBottomCenterOf(ALTAR.above());
    static final String GOAL = "progression/duel/hart_return";
    private static final Vec3 START = CENTER.add(0, 0, 2.8);
    private ServerPlayer player;
    private MoonveilHart hart;
    private UUID original, spare;
    private Vec3 location, feet;
    private int round, gestures, hits, losses, victories, grants, windows, attempts, last = -1, best = -1;
    private int success, ticks;
    private float hp;
    private double walk;
    private Window window;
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
        System.out.println("HART_" + event + " round=" + round + " tick=" + player.level().getGameTime() + " " + text);
    }

    private static UUID id(ItemStack blade) {
        return blade.get(WeaponMastery.COMPONENT).id();
    }

    private ItemStack blade(boolean dark) {
        var blade = new ItemStack(item((dark ? "dark_" : "") + "meow_blade_stage_4"));
        BladeSoulService.initialize(BladeSoulStore.forInitialization(player.server), blade, player.getUUID());
        check(WeaponMastery.imprint(blade, 0, 0), "Untracked sword");
        return blade;
    }

    void prepare(ServerPlayer p, int index) {
        check(hart == null || ended && hart.isRemoved(), "Previous hart still present");
        player = p;
        hart = null;
        entityId = -1;
        ended = exiting = false;
        plan = Plan.values()[index - 1];
        round = index;
        hits = losses = windows = ticks = 0;
        success = -1;
        window = null;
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
            bag.setItem(0, new ItemStack(item("cherry_crystal"), Plan.values().length + 1));
            bag.setItem(2, blade(false));
            spare = id(bag.getItem(2));
        } else {
            // Third-party drops and non-stackable trophies can occupy any earlier free slot.
            int slot = bag.items.size() - 1;
            while (slot >= 9 && !bag.getItem(slot).isEmpty()) slot--;
            check(slot >= 9, "No free slot for the previous sword");
            bag.setItem(slot, bag.removeItemNoUpdate(1));
        }
        p.removeAllEffects();
        p.setHealth(20);
        if (plan == Plan.ABSORPTION) p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 1200, 1));
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5);
        p.getFoodData().setExhaustion(0);
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        check(p.getOffhandItem().isEmpty(), "Previous offering retained");
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(KIND.offering()));
        bag.setItem(1, blade(plan == Plan.DARK));
        original = id(bag.getItem(1));
        p.teleportTo(level, START.x, START.y + .125, START.z, Set.of(), 180, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.inventoryMenu.broadcastFullState();
        log("PLAN", "case=" + plan + " original=" + original + " spare=" + spare);
    }

    void listen(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, true, PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() == player && event.getHand() == InteractionHand.MAIN_HAND
                    && event.getPos().equals(ALTAR) && event.getFace() == Direction.UP && player.isShiftKeyDown())
                ++gestures;
        });
        bus.addListener(this::spawn);
        bus.addListener(this::motion);
        bus.addListener((EntityTickEvent.Pre event) -> {
            if (event.getEntity() == hart && !ended) feet = player.position();
        });
        bus.addListener(this::track);
        bus.addListener(this::damage);
        bus.addListener(this::death);
        bus.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getEntity() != hart || ended) return;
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

    private void spawn(EntityJoinLevelEvent event) {
        if (player == null || event.getLevel().isClientSide() || !(event.getEntity() instanceof GuardianEncounter boss))
            return;
        check(hart == null && boss instanceof MoonveilHart && boss.kind() == KIND && boss.getHealth() == KIND.health()
                && boss.getMaxHealth() == KIND.health() && !boss.isNoAi() && !boss.awakened()
                && boss.position().distanceToSqr(CENTER) < .001 && player.position().distanceToSqr(START) < .001
                && player.level().dimension() == Level.OVERWORLD && player.level().getDifficulty() == Difficulty.NORMAL
                && player.level().getDayTime() == 16000 && player.getHealth() == 20 && player.getArmorValue() == 20
                && (plan == Plan.ABSORPTION ? player.getActiveEffects().size() == 1
                && player.hasEffect(MobEffects.ABSORPTION) && player.getAbsorptionAmount() > 0
                : player.getActiveEffects().isEmpty() && player.getAbsorptionAmount() == 0), "Unmatched entry");
        location = player.position();
        hart = (MoonveilHart) boss;
        hp = hart.getHealth();
        entityId = hart.getId();
        log("START", "target=" + hart.getUUID() + " hp=" + hp);
    }

    private void motion(PlayerTickEvent.Post event) {
        if (event.getEntity() != player || hart == null || ended) return;
        check(player.isAlive() && !player.getAbilities().invulnerable && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.level() == hart.level() && hart.isAlive() && !hart.isNoAi(), "Invalid player state");
        double step = location.distanceTo(player.position());
        check(step < 2.5, "Unexpected displacement");
        walk += step;
        location = player.position();
    }

    private final class Window {
        final GuardianZone.Circle zone;
        boolean changed, hit, outside, returned, injured;
        float health = player.getHealth(), shield = player.getAbsorptionAmount();
        BlockPos hotFloor;
        long landed = -1;

        Window(GuardianZone.Circle circle) {
            zone = circle;
            check(circle.inner() == 0 && circle.outer() > 0 && circle.contains(player.position()), "Wrong warning");
            log("OPEN", "index=" + ++windows + " x=" + circle.origin().x + " z=" + circle.origin().z
                    + " radius=" + circle.outer() + " duration=" + hart.stanceDuration()
                    + " health=" + health + " shield=" + shield);
            if (windows == 1 && (plan == Plan.HEALTH || plan == Plan.ABSORPTION)) {
                // Let vanilla step damage resolve. Restore the test floor immediately after the first loss.
                hotFloor = player.blockPosition().below();
                check(player.level().getBlockState(hotFloor).is(Blocks.CHERRY_PLANKS), "Wrong test floor");
                player.level().setBlockAndUpdate(hotFloor, Blocks.MAGMA_BLOCK.defaultBlockState());
            }
        }

        void observeHealth() {
            if (player.getHealth() < health || player.getAbsorptionAmount() < shield) injured = true;
            health = player.getHealth();
            shield = player.getAbsorptionAmount();
            if (hotFloor != null && (injured || landed >= 0)) {
                player.level().setBlockAndUpdate(hotFloor, Blocks.CHERRY_PLANKS.defaultBlockState());
                hotFloor = null;
            }
        }

        void sample() {
            if (landed < 0) observeHealth();
            int slot = player.getInventory().selected;
            UUID current = id(player.getMainHandItem());
            check(slot == 1 && current.equals(original) || slot == 2 && current.equals(spare), "Unexpected held sword");
            if (slot != 1 && !returned) changed = true;
            log("SAMPLE", "index=" + windows + " stance=" + hart.stance() + " slot=" + slot + " blade=" + current
                    + " x=" + player.getX() + " z=" + player.getZ() + " health=" + player.getHealth()
                    + " shield=" + player.getAbsorptionAmount());
        }

        void land() {
            landed = player.level().getGameTime();
            observeHealth();
            outside = !zone.contains(feet);
            log("LAND", "index=" + windows + " x=" + feet.x + " z=" + feet.z + " outside=" + outside
                    + " duration=" + hart.stanceDuration() + " injured=" + injured);
        }

        void contact() {
            if (hart.stance() == Stance.STARFALL) hit = true;
            if (hart.stance() != Stance.REST || hart.previousStance() != Stance.STARFALL || returned) return;
            check(landed >= 0, "Unobserved landing");
            returned = true;
            int delay = Math.toIntExact(player.level().getGameTime() - landed);
            boolean valid = plan != Plan.DARK && outside && !hit && !changed && !injured;
            log("RETURN", "index=" + windows + " delay=" + delay + " valid=" + valid);
            if (valid && success < 0) {
                success = delay;
                if (plan == Plan.RETREAT) exiting = true;
            }
        }
    }

    private void track(EntityTickEvent.Post event) {
        if (event.getEntity() != hart || ended) return;
        if (hart.stance() == Stance.STARFALL) {
            if (window == null) {
                check(hart.awakened() && hart.warnings().size() == 1, "Unexpected starfall");
                window = new Window((GuardianZone.Circle) hart.warnings().getFirst());
            }
        } else if (hart.stance() == Stance.REST && hart.previousStance() == Stance.STARFALL) {
            check(window != null, "Missing warning");
            if (window.landed < 0) window.land();
        } else window = null;
        if (window != null) window.sample();
    }

    private void damage(LivingDamageEvent.Post event) {
        if (hart == null || ended) return;
        if (event.getEntity() == player) {
            float amount = event.getNewDamage() + event.getReduction(Reduction.ABSORPTION);
            if (amount <= 0) return;
            if (window != null && window.landed < 0) window.injured = true;
            if (event.getSource().is(DamageTypes.HOT_FLOOR)) {
                check(window != null && window.hotFloor != null && hart.stance() == Stance.STARFALL, "Unexpected heat");
                log("HEAT", "index=" + windows + " health=" + event.getNewDamage()
                        + " shield=" + event.getReduction(Reduction.ABSORPTION));
            } else {
                check(event.getSource().getDirectEntity() == hart, "Unrelated incoming damage");
                log("LOSS", "n=" + ++losses + " stance=" + hart.stance() + " amount=" + amount);
            }
            return;
        }
        if (event.getEntity() != hart || hart.getHealth() == hp) return;
        var source = event.getSource();
        var held = player.getMainHandItem();
        check(hp > hart.getHealth() && hart.getHealth() >= 0 && hart.stance() != Stance.ASCEND
                && source.getEntity() == player && source.getDirectEntity() == player && source.is(DamageTypes.PLAYER_ATTACK)
                && BladeAttackScope.primaryHit(player, hart, source) && BladeAttackScope.authorizedWeapon(player, source) == held
                && player.getInventory().selected == 1 && original.equals(id(held)), "Unexpected damage source");
        log("HIT", "n=" + ++hits + " stance=" + hart.stance() + " previous=" + hart.previousStance()
                + " index=" + windows + " weapon=" + id(held) + " before=" + (double) hp + " after=" + (double) hart.getHealth());
        hp = hart.getHealth();
        if (window != null) window.contact();
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != hart) return;
        check(!ended && hp == 0 && hart.awakened() && windows > 0 && !exiting && event.getSource().getEntity() == player,
                "Invalid death");
        ticks = hart.tickCount;
        log("KILL", "target=" + hart.getUUID() + " ticks=" + ticks);
        ended = true;
    }

    private void progress() {
        var result = DuelRecords.snapshot(player, "hart_return");
        check(DuelRecords.readable(player, "hart_return") && result.wins() == attempts
                && result.last() == Math.max(0, last) && result.best() == Math.max(0, best), "Wrong public result");
        var saved = player.getPersistentData().getCompound("PlayerPersisted").getCompound("absmod:duel_techniques");
        if (attempts == 0) check(!saved.contains("hart_return"), "Premature record");
        else {
            var row = saved.getCompound("hart_return");
            check(saved.contains("schema", Tag.TAG_INT) && saved.getInt("schema") == 1
                    && row.contains("wins", Tag.TAG_INT) && row.getInt("wins") == attempts
                    && row.contains("best", Tag.TAG_INT) && row.getInt("best") == best
                    && row.contains("last", Tag.TAG_INT) && row.getInt("last") == last, "Wrong return record " + row);
        }
        var goal = player.server.getAdvancements().get(Petalweaver.id(GOAL));
        check(goal != null && player.getAdvancements().getOrStartProgress(goal).isDone() == (attempts > 0)
                && grants == Math.min(1, attempts), "Wrong personal advancement");
        var file = ServerQuestFile.INSTANCE;
        var quest = file.getQuest(0x56D0715C110000CFL);
        check(quest != null && quest.getTasks().size() == 1 && quest.getRewards().isEmpty(), "Invalid optional quest");
        var task = quest.getTasks().iterator().next();
        var data = new CompoundTag();
        task.writeData(data, player.registryAccess());
        check(task instanceof AdvancementTask && task.getId() == 0x56D0715C220000CFL
                && data.getString("advancement").equals("absmod:" + GOAL)
                && file.getTeamData(player).orElseThrow().isCompleted(quest) == (attempts > 0), "Wrong FTB state");
    }

    void review(ServerPlayer p) {
        boolean victory = plan != Plan.RETREAT;
        boolean counter = plan == Plan.DELAYED || plan == Plan.RETRY || plan == Plan.QUICK || plan == Plan.TWICE;
        check(p == player && ended && hart.isRemoved() && p.isAlive() && gestures == round && p.getOffhandItem().isEmpty()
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
        check(bag.countItem(item("cherry_crystal")) == Plan.values().length + 1 - round
                && bag.countItem(item(KIND.trophy())) == victories && GuardianRewards.pending(p, KIND) == 0
                && stats.wins() == victories && (!victory || stats.hits() == hits && stats.losses() == losses
                && stats.last() == ticks && roles.amount(GuardianDamage.Source.BLADE) == KIND.health())
                && id(stack).equals(original) && stack.getDamageValue() == hits
                && mastery.kills() == (victory ? 1 : 0) && mastery.points() == (victory ? 5 : 0)
                && spare.equals(id(bag.getItem(2))) && bag.getItem(2).getDamageValue() == 0, "Unexpected combat rewards");
        progress();
        log("REVIEW", "wins=" + victories + " hits=" + hits + " losses=" + losses + " wear=" + stack.getDamageValue()
                + " grants=" + grants + " accepted=" + attempts + " last=" + last + " best=" + best + " walk=" + walk);
    }
}
