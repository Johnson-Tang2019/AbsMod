package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianDamage;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.GuardianRoleReviews;
import com.abyssredemption.absmod.boss.GuardianZone;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Combat listeners only observe. Preparing the next arena requires the preceding fight to have ended. */
final class DuelRound {
    enum Plan {
        HARE_FAR, HARE_SWITCH, HARE_SHORT, HARE_LATE, HARE_EARLY, HARE_LEAVE, HARE_FAST, HARE_SLOW, HARE_TWICE,
        HARE_DARK, HARE_AWAKE, CRANE_DARK, CRANE_AWAKE, CRANE_WHEEL,
        CRANE_STILL, CRANE_SWITCH, CRANE_EXIT, CRANE_ABORT, CRANE_LEAVE, CRANE_FAST, CRANE_SLOW, CRANE_TWICE;
        boolean bow() { return name().startsWith("HARE"); }
        boolean leave() { return name().endsWith("LEAVE"); }
        int attempts() { return name().endsWith("TWICE") ? 2 : 1; }
        boolean swap() { return this == HARE_SWITCH || this == CRANE_SWITCH; }
        boolean dark() { return this == HARE_DARK || this == CRANE_DARK; }
        boolean secondPhase() { return this == HARE_AWAKE || this == CRANE_AWAKE || this == CRANE_WHEEL; }
    }

    static final BlockPos ALTAR = new BlockPos(0, 99, 0);
    static final Vec3 CENTER = Vec3.atBottomCenterOf(ALTAR.above());
    static final Vec3 START = CENTER.add(0, 0, 2.8);
    static final boolean BASELINE = Boolean.getBoolean("absmod.rangedBaseline");
    final Plan[] plans = java.util.Arrays.stream(System.getProperty("absmod.rangedCases", "").split(","))
            .map(Plan::valueOf).toArray(Plan[]::new);
    private final Set<UUID> shots = new HashSet<>();
    private ServerPlayer player;
    private GuardianEncounter boss;
    private ItemStack original, twin;
    private int round, gestures, hits, losses, awake, bows, staves, killedAt;
    private Vec3 last;
    private float health;
    private double longest;
    private String initial;
    private long start;
    GuardianKind kind;
    Plan plan;
    volatile int entityId = -1;
    volatile boolean finished;
    volatile Throwable failure;

    static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    static Item item(String key) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + key)).orElseThrow();
    }

    private String label() { return plan.bow() ? "hare_draw" : "wing_cast"; }

    private String progress() {
        var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getCompound("absmod:duel_techniques");
        var entry = data.getCompound(label());
        var holder = player.server.getAdvancements().get(ResourceLocation.parse("absmod:progression/duel/" + label()));
        check((holder == null) == BASELINE, "Unexpected personal definition " + label());
        boolean earned = holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
        return "schema=" + data.getInt("schema") + " wins=" + entry.getInt("wins")
                + " best=" + entry.getInt("best") + " last=" + entry.getInt("last") + " personal=" + earned;
    }

    private String feet() {
        return " x=" + player.getX() + " z=" + player.getZ() + " slot=" + player.getInventory().selected
                + " original=" + (player.getMainHandItem() == original);
    }

    private void log(String tag, String detail) {
        System.out.println("DUEL_" + tag + " round=" + round + " tick=" + player.level().getGameTime() + " " + detail);
    }

    void prepare(ServerPlayer p, int index) {
        check(boss == null || finished && boss.isRemoved(), "Encounter still running");
        player = p;
        round = index;
        plan = plans[index - 1];
        kind = plan.bow() ? GuardianKind.BELL_HARE : GuardianKind.DEW_CRANE;
        boss = null;
        shots.clear();
        entityId = -1;
        finished = false;
        hits = losses = awake = killedAt = 0;
        longest = 0;
        var level = p.serverLevel();
        var pack = p.getInventory();
        if (round == 1) {
            pack.clearContent();
            for (int x = -34; x <= 34; x++) for (int z = -34; z <= 34; z++) {
                var block = x % 5 == 0 && z % 5 == 0 ? Blocks.SEA_LANTERN : Blocks.CHERRY_PLANKS;
                level.setBlock(ALTAR.offset(x, 0, z), block.defaultBlockState(), 2);
            }
            level.setDayTime(6000);
            pack.setItem(0, new ItemStack(item("cherry_crystal"), 24));
            pack.setItem(9, new ItemStack(Items.ARROW, 64));
            pack.setItem(10, new ItemStack(Items.ARROW, 64));
        } else {
            check(pack.getItem(37 - index).isEmpty(), "Weapon storage full");
            pack.setItem(37 - index, pack.removeItemNoUpdate(1));
        }
        for (var arrow : level.getEntitiesOfClass(AbstractArrow.class, new AABB(ALTAR).inflate(70)))
            if (arrow.getOwner() == player) arrow.discard();
        level.setBlockAndUpdate(ALTAR, kind.altar().defaultBlockState());
        p.removeAllEffects();
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5);
        p.getFoodData().setExhaustion(0);
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        String key = (plan.dark() ? "dark_" : "") + (plan.bow() ? "blossom_bow" : "blossom_staff");
        original = new ItemStack(item(key));
        check(!original.has(WeaponMastery.COMPONENT) && p.getOffhandItem().isEmpty(), "Pre-existing weapon or offering");
        pack.setItem(1, original);
        twin = new ItemStack(item(key));
        pack.setItem(2, twin);
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(kind.offering()));
        p.teleportTo(level, START.x, START.y + .125, START.z, Set.of(), 180, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
        p.inventoryMenu.broadcastFullState();
        initial = progress();
        log("PLAN", "case=" + plan + " weapon=" + key + " stock=" + pack.countItem(Items.ARROW) + " " + initial);
    }

    private void guard(Runnable observer) {
        if (failure != null) return;
        try { observer.run(); } catch (Throwable problem) { failure = problem; }
    }

    void listen(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, true, PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() == player && event.getHand() == InteractionHand.MAIN_HAND
                    && event.getPos().equals(ALTAR) && event.getFace() == Direction.UP && player.isShiftKeyDown())
                gestures++;
        });
        bus.addListener((EntityJoinLevelEvent event) -> guard(() -> spawn(event)));
        bus.addListener((EntityTickEvent.Post event) -> { if (event.getEntity() == boss && !finished) guard(this::frame); });
        bus.addListener((PlayerTickEvent.Post event) -> { if (event.getEntity() == player && boss != null && !finished) guard(this::track); });
        bus.addListener((LivingDamageEvent.Post event) -> guard(() -> damage(event)));
        bus.addListener((LivingDeathEvent event) -> { if (event.getEntity() == boss) guard(this::death); });
    }

    private void spawn(EntityJoinLevelEvent event) {
        if (player == null || event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof GuardianEncounter guardian) {
            check(boss == null && guardian.kind() == kind && guardian.getHealth() == kind.health()
                    && guardian.getMaxHealth() == kind.health() && !guardian.isNoAi() && !guardian.awakened()
                    && guardian.position().distanceToSqr(CENTER) < .001 && player.position().distanceToSqr(START) < .001
                    && player.level().getDifficulty() == Difficulty.NORMAL && player.getHealth() == 20
                    && player.getArmorValue() == 20 && player.getActiveEffects().isEmpty(), "Unexpected start");
            boss = guardian;
            health = guardian.getHealth();
            last = player.position();
            start = player.level().getGameTime();
            entityId = guardian.getId();
            log("START", "target=" + boss.getUUID() + " hp=" + health);
        } else if (event.getEntity() instanceof AbstractArrow arrow && arrow.getOwner() == player) {
            boolean full = arrow.getPersistentData().getBoolean("absmod:full_draw");
            check(plan.bow() && boss != null && !finished && shots.add(arrow.getUUID())
                    && player.getMainHandItem() == original
                    && arrow.getPersistentData().getBoolean("absmod:dark_full_draw") == (plan.dark() && full)
                    && (!full || MasteryCombat.boundProjectile(player, arrow) && original.get(WeaponMastery.COMPONENT)
                    .id().equals(arrow.getPersistentData().getUUID("absmod:mastery_weapon"))), "Invalid arrow");
            log("SHOT", "id=" + arrow.getUUID() + " full=" + full + " stance=" + boss.stance() + feet());
        }
    }

    private void frame() {
        if (boss.isRemoved()) return;
        if (player.getInventory().selected == 2)
            check(plan.swap() && player.getMainHandItem() == twin && twin != original
                    && ItemStack.isSameItemSameComponents(twin, original), "Unexpected comparison weapon");
        var stance = boss.stance();
        if (stance == Stance.REAR && boss.stanceTicks() == 0) {
            var zone = boss.warnings().getFirst();
            var center = zone.origin();
            String detail;
            if (zone instanceof GuardianZone.Circle circle) {
                check(plan.bow() && circle.outer() == 3.25 && circle.inner() == 0, "Unexpected pulse");
                detail = "move=PULSE radius=" + circle.outer();
            } else {
                var lane = (GuardianZone.Lane) zone;
                check(!plan.bow() && lane.length() == 5 && Math.abs(lane.halfWidth() - 2.9) < .001
                        && boss.warnings().size() == 2, "Unexpected lanes");
                detail = "move=" + (boss.previousStance() == Stance.STOMP ? "WHEEL" : "WINGS")
                        + " dx=" + lane.axis().x + " dz=" + lane.axis().z;
            }
            log("OPEN", detail + " originX=" + center.x + " originZ=" + center.z + " duration=" + boss.stanceDuration() + feet());
        }
        if (stance == Stance.ASCEND) awake++;
        if (stance == Stance.STOMP && boss.previousStance() == Stance.REAR && boss.stanceTicks() == 0)
            log("LAND", "hp=" + boss.getHealth() + feet());
        log("FRAME", "stance=" + stance + " elapsed=" + boss.stanceTicks() + feet());
    }

    private void track() {
        check(player.isAlive() && !player.getAbilities().invulnerable && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.level() == boss.level() && !boss.isNoAi(), "Invalid encounter");
        longest = Math.max(longest, last.distanceTo(player.position()));
        last = player.position();
        if (boss.isRemoved()) {
            check(plan.leave() && player.distanceToSqr(CENTER) > 32 * 32, "Unexpected removal");
            log("LEAVE", "hp=" + health + feet());
            finished = true;
        } else {
            check(boss.isAlive() && initial.equals(progress()), "Credit before solo win");
        }
    }

    private void damage(LivingDamageEvent.Post event) {
        if (boss == null || finished) return;
        if (event.getEntity() == boss && boss.getHealth() != health) {
            var source = event.getSource();
            var direct = source.getDirectEntity();
            check(source.getEntity() == player && boss.getHealth() >= 0 && boss.getHealth() < health
                    && boss.stance() != Stance.ASCEND && player.getMainHandItem() == original, "Foreign attack");
            if (plan.bow()) check(direct instanceof AbstractArrow && shots.contains(direct.getUUID()), "Untracked arrow");
            else check(direct == player && source.is(DamageTypes.INDIRECT_MAGIC)
                    && player.getUUID().equals(BossPressure.rangedOwner(boss, source)), "Indirect spell");
            log("HIT", "id=" + direct.getUUID() + " before=" + (double)health + " after=" + (double)boss.getHealth()
                    + " stance=" + boss.stance() + feet());
            hits++;
            health = boss.getHealth();
        } else if (event.getEntity() == player && event.getNewDamage() > 0) {
            check(event.getSource().getDirectEntity() == boss, "Unexpected retaliation");
            losses++;
            log("LOSS", "count=" + losses + " hp=" + player.getHealth());
        }
    }

    private void death() {
        check(!finished && !plan.leave() && health == 0 && boss.awakened() && awake > 0 && player.isAlive()
                && initial.equals(progress()), "Invalid or premature result");
        killedAt = boss.tickCount;
        log("KILL", "target=" + boss.getUUID() + " ticks=" + killedAt);
        finished = true;
    }

    void review(ServerPlayer p) {
        if (!plan.leave()) {
            if (plan.bow()) bows++; else staves++;
        }
        int wins = plan.bow() ? bows : staves;
        var stats = GuardianReviews.snapshot(p, kind);
        var roles = GuardianRoleReviews.snapshot(p, kind);
        var step = WeaponMastery.read(original);
        int kills = plan.leave() ? 0 : 1;
        check(player == p && gestures == round && p.getInventory().getItem(1) == original
                && p.getOffhandItem().isEmpty() && p.getInventory().countItem(item("cherry_crystal")) == 24 - round
                && p.getInventory().countItem(item(kind.trophy())) == wins && GuardianRewards.pending(p, kind) == 0
                && stats.wins() == wins && step.kills() == kills && step.points() == 5 * kills && step.rank() == 0
                && longest < 2.5 && hits > 0, "Invalid solo result " + stats + " / " + step);
        if (!plan.leave()) check(roles != null && roles.total() == kind.health()
                && roles.amount(plan.bow() ? GuardianDamage.Source.BOW : GuardianDamage.Source.STAFF) == kind.health()
                && stats.hits() == hits && stats.losses() == losses && stats.last() == killedAt, "Wrong role or solo credit");
        var quests = ServerQuestFile.INSTANCE;
        var team = quests.getTeamData(p).orElseThrow();
        long id = plan.bow() ? 0x56D0715C110000D1L : 0x56D0715C110000D2L;
        boolean done = team.getCompletedTime(id).isPresent();
        log("REVIEW", progress() + " ftb=" + done + " solo=" + wins + " hits=" + hits + " losses=" + losses
                + " started=" + start + " shots=" + shots.size() + " wear=" + original.getDamageValue()
                + " stock=" + p.getInventory().countItem(Items.ARROW) + " step=" + longest
                + " weapon=" + (original.has(WeaponMastery.COMPONENT) ? original.get(WeaponMastery.COMPONENT).id() : "none"));
    }
}
