package test.local.absfield;

import static test.local.absfield.NineArena.*;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.combat.BossPressure;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Independent observations of survival, movement, direct casts and damage. Never write counters to the player. */
final class NineAudit {
    final NineLog.Entry[] observed = new NineLog.Entry[9];
    final double[] staffLoss = new double[KINDS.length];
    private GuardianEncounter boss;
    private UUID player;
    private int gestures, hits, losses, telegraphs;
    private Vec3 previous;
    private double traveled, longest;
    private float health, minimum;
    private boolean reopening;
    volatile int rank, entity, wins;
    volatile String problem;

    java.util.List<NineLog.Entry> begin(ServerPlayer p, boolean reopen) {
        player = p.getUUID();
        reopening = reopen;
        return NineLog.validate(p, reopen ? 9 : 0, this, reopen);
    }

    void listen(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, true, PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() instanceof ServerPlayer p && p.getUUID().equals(player)
                    && event.getHand() == InteractionHand.MAIN_HAND && event.getPos().equals(ALTAR)
                    && event.getFace() == Direction.UP && p.isShiftKeyDown()) ++gestures;
        });
        bus.addListener((EntityJoinLevelEvent event) -> {
            if (event.getLevel().isClientSide() || !(event.getEntity() instanceof GuardianEncounter guardian)) return;
            var kind = guardian.kind();
            if (reopening || kind.tier() != rank + 1 || wins != rank || rank > 0 && !boss.isRemoved()
                    || guardian.isNoAi() || guardian.awakened() || guardian.level().dimension() != kind.dimension()
                    || guardian.getHealth() != kind.health() || guardian.getMaxHealth() != kind.health()
                    || guardian.position().distanceToSqr(CENTER) > .01)
                problem = "unexpected summon " + kind;
            boss = guardian;
            health = guardian.getHealth();
            hits = losses = telegraphs = 0;
            minimum = Float.MAX_VALUE;
            previous = null;
            traveled = longest = 0;
            entity = boss.getId();
            System.out.println("NINE_START rank=" + ++rank + " id=" + guardian.getUUID() + " key=" + kind.id()
                    + " world=" + boss.level().dimension().location() + " hp=" + health + " ai=" + !boss.isNoAi());
        });
        bus.addListener(this::track);
        bus.addListener(this::damage);
        bus.addListener((LivingDeathEvent event) -> {
            if (event.getEntity() != boss) return;
            if (rank != wins + 1 || !boss.awakened() || health != 0 || telegraphs != 7
                    || !player.equals(BossPressure.rangedOwner(boss, event.getSource()))
                    || hits < 2 || longest > 2.5 || traveled < 3 || minimum <= 0) problem = "invalid victory " + rank;
            observed[rank - 1] = new NineLog.Entry(boss.tickCount, hits, losses);
            System.out.println("NINE_WIN rank=" + rank + " tick=" + boss.tickCount + " hits=" + hits + " losses=" + losses
                    + " walk=" + traveled + " stride=" + longest + " minHealth=" + minimum + " phases=" + telegraphs);
            ++wins;
        });
        bus.addListener((AdvancementProgressEvent event) -> {
            if (event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                    || !(event.getEntity() instanceof ServerPlayer p) || !event.getAdvancementProgress().isDone()) return;
            var id = event.getAdvancement().id();
            if (id.getNamespace().equals("absmod") && id.getPath().startsWith("progression/")
                    && (id.getPath().endsWith("_victory") || id.getPath().startsWith("progression/review/")
                    || id.getPath().equals("progression/nine_guardians")))
                System.out.println("NINE_AWARD rank=" + rank + " player=" + p.getUUID() + " id=" + id);
        });
    }

    private void track(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.getUUID().equals(player)) return;
        if (!p.isAlive() || p.getAbilities().invulnerable || p.gameMode.getGameModeForPlayer() != GameType.SURVIVAL)
            problem = "not a living survival player";
        if (boss == null || wins == rank) return;
        if (boss.isNoAi() || boss.level() != p.level() || !boss.isAlive() || gestures != rank)
            problem = "fight interrupted " + rank;
        if (previous != null) {
            double step = p.position().subtract(previous).horizontalDistance();
            traveled += step;
            longest = Math.max(longest, step);
        }
        previous = p.position();
        minimum = Math.min(minimum, p.getHealth());
        if (boss.stance() == Stance.ASCEND) telegraphs |= 2;
        if (!boss.warnings().isEmpty()) telegraphs |= boss.awakened() ? 4 : 1;
    }

    private void damage(LivingDamageEvent.Post event) {
        if (boss == null) return;
        if (event.getEntity() == boss && boss.getHealth() < health) {
            if (!(event.getSource().getEntity() instanceof ServerPlayer caster)
                    || event.getSource().getDirectEntity() != caster || !player.equals(caster.getUUID())
                    || !event.getSource().is(DamageTypes.INDIRECT_MAGIC)
                    || !player.equals(BossPressure.rangedOwner(boss, event.getSource()))
                    || !caster.getMainHandItem().is(staff(boss.kind())) || boss.isNoAi()) {
                problem = "unattributed or off-tier damage " + rank;
                return;
            }
            staffLoss[rank - 1] += (double) health - boss.getHealth();
            System.out.println("NINE_HIT rank=" + rank + " tick=" + boss.tickCount + " n=" + ++hits
                    + " from=" + (double) health + " to=" + (double) boss.getHealth() + " awake=" + boss.awakened()
                    + " caster=" + caster.getUUID() + " direct=" + event.getSource().getDirectEntity().getUUID()
                    + " weapon=" + BuiltInRegistries.ITEM.getKey(caster.getMainHandItem().getItem()));
            health = boss.getHealth();
        } else if (event.getEntity() instanceof ServerPlayer p && p.getUUID().equals(player)
                && event.getSource().getDirectEntity() == boss) {
            float absorbed = event.getReduction(DamageContainer.Reduction.ABSORPTION);
            if (event.getNewDamage() > 0 || absorbed > 0)
                System.out.println("NINE_LOSS rank=" + rank + " tick=" + boss.tickCount + " n=" + ++losses
                        + " absorbed=" + absorbed + " health=" + event.getNewDamage());
        }
    }
}
