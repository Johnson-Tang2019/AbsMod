package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.network.BladeCombatStatusPayload;
import com.abyssredemption.absmod.network.BladeOrigin;
import com.abyssredemption.absmod.network.BladeReleasePayload;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.BladeWindupPayload;
import com.abyssredemption.absmod.network.PracticeInputPayload;
import com.abyssredemption.absmod.network.PracticeSessionPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import com.abyssredemption.absmod.network.AttackIntentPayload;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulReference;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.mojang.logging.LogUtils;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;

/** One authoritative attack budget per connected player; optional tracing shares the same pipeline. */
public final class BladeCombatServer {
    private final Map<UUID, State> players = new HashMap<>();
    private long tick;
    private final BiPredicate<ServerPlayer, EntityHitResult> attackAllowed;
    private final BiConsumer<ServerPlayer, BladeSwingPayload> send;
    private final BiConsumer<ServerPlayer, BladeCombatStatusPayload> sendStatus;
    private final BiConsumer<ServerPlayer, BladeReleasePayload> release;
    private final BiConsumer<ServerPlayer, BladeWindupPayload> sendWindup;
    private BiConsumer<ServerPlayer, PracticeSessionPayload> sendPractice = (player, mode) -> {};

    public BladeCombatServer(BiConsumer<ServerPlayer, BladeSwingPayload> send,
            BiConsumer<ServerPlayer, BladeCombatStatusPayload> sendStatus) {
        this(send, sendStatus, (player, hit) -> true);
    }

    public BladeCombatServer(BiConsumer<ServerPlayer, BladeSwingPayload> send,
            BiConsumer<ServerPlayer, BladeCombatStatusPayload> sendStatus,
            BiPredicate<ServerPlayer, EntityHitResult> attackAllowed) {
        this(send, sendStatus, attackAllowed, (player, pose) -> {}, (viewer, end) -> {});
    }

    public BladeCombatServer(BiConsumer<ServerPlayer, BladeSwingPayload> send,
            BiConsumer<ServerPlayer, BladeCombatStatusPayload> sendStatus,
            BiPredicate<ServerPlayer, EntityHitResult> attackAllowed,
            BiConsumer<ServerPlayer, BladeWindupPayload> sendWindup,
            BiConsumer<ServerPlayer, BladeReleasePayload> release) {
        this.release = release;
        this.sendWindup = sendWindup;
        this.send = send;
        this.sendStatus = sendStatus;
        this.attackAllowed = attackAllowed;
    }

    /** Read-only access for actions that conflict with the committed heavy windup. */
    public boolean windingUp(ServerPlayer player) {
        var state = players.get(player.getUUID());
        return state != null && state.heavyPending;
    }

    /** Inspect the bound press without advancing the attack clock or expiring input. */
    public boolean attacking(ServerPlayer player) {
        var state = players.get(player.getUUID());
        return state != null && (state.weapon != null || state.heavyPending);
    }

    public void enable(ServerPlayer player, boolean enabled) {
        State state = players.computeIfAbsent(player.getUUID(), id -> new State());
        state.tracing = enabled;
    }

    public void disconnect(ServerPlayer player) {
        BladePractice.forget(player);
        BladeComboAttributes.update(player, 0);
        players.remove(player.getUUID());
    }
    public void clear() { players.clear(); BladePractice.clear(); BladeStun.clear(); tick = 0; }

    public void practiceSender(BiConsumer<ServerPlayer, PracticeSessionPayload> sender) {
        sendPractice = sender;
    }

    public void togglePractice(ServerPlayer player, BlockPos pos) {
        if (BladePractice.current(player) != null) {
            endPractice(player, "leave");
            return;
        }
        var state = players.computeIfAbsent(player.getUUID(), id -> new State());
        boolean ready = !state.heavyPending && eligible(player);
        var drill = ready ? BladePractice.begin(player, pos, tick) : null;
        if (drill == null) {
            if (!ready) BladePractice.message(player, "sword");
            sendPractice.accept(player, new PracticeSessionPayload(PracticeSessionPayload.REJECTED,
                    pos.immutable(), player.getInventory().selected, false));
            return;
        }
        state.session.stop();
        state.weapon = null;
        sendPractice.accept(player, drill.mode(true));
    }

    public void endPractice(ServerPlayer player, String reason) {
        var drill = BladePractice.current(player);
        if (drill == null) return;
        BladePractice.forget(player);
        var state = players.get(player.getUUID());
        if (state != null) {
            state.session.stop();
            state.weapon = null;
            if (state.presentation != null && state.presentation.practice) {
                if (state.presentation.level == player.level()) {
                    release.accept(player, new BladeReleasePayload(player.getUUID(), state.presentation.attackId));
                }
                state.presentation = null;
            }
        }
        sendPractice.accept(player, drill.mode(false));
        BladePractice.message(player, reason);
    }

    public void receivePractice(ServerPlayer player, PracticeInputPayload sample) {
        var drill = BladePractice.current(player);
        if (drill == null || !drill.matches(sample.session())) return;
        if (sample.intent().isEmpty()) {
            endPractice(player, "leave");
            return;
        }
        receive(player, sample.intent().get(), drill, sample.interrupted());
    }

    public void receiveHeavy(ServerPlayer player,com.abyssredemption.absmod.network.HeavyIntentPayload payload) {
        var state=players.computeIfAbsent(player.getUUID(),id->new State());
        if(payload.sequence()<=state.heavySequence)return;
        state.heavySequence=payload.sequence();
        if (!payload.active()) {
            cancelHeavy(player, state, "interrupted");
            return;
        }
        if(state.heavyPending || tick<state.nextHeavy || !eligible(player)
            || payload.slot()!=player.getInventory().selected
            || !payload.dimension().equals(player.level().dimension().location())
            || !(player.getMainHandItem().getItem() instanceof MeowBladeItem blade)
            || blade.stage().route()!=com.abyssredemption.absmod.item.BladeRoute.DARK)return;
        endPractice(player, "leave");
        com.abyssredemption.absmod.growth.ListeningGuard.cancel(player);
        state.heavyPending = true;
        state.heavyAt = tick + BladeTiming.WINDUP_TICKS;
        state.nextHeavy = tick + BladeTiming.COOLDOWN_TICKS;
        state.heavyWeapon=player.getMainHandItem();state.heavySoul=state.heavyWeapon.get(BladeSoulComponents.REFERENCE);
        state.heavyLevel=player.level();state.heavySlot=payload.slot();

    }

    public void receive(ServerPlayer player, AttackIntentPayload payload) {
        if (BladePractice.current(player) == null) receive(player, payload, null, false);
    }

    private void receive(ServerPlayer player, AttackIntentPayload payload, BladePractice drill, boolean interrupted) {
        State state = players.computeIfAbsent(player.getUUID(), id -> new State());
        boolean wasActive = state.session.active(tick);
        if (payload.slot() < 0 || payload.slot() > 8) { return; }
        boolean newEpoch = payload.epoch() > state.session.epoch();
        if (!state.session.accept(payload.epoch(), payload.sequence(), payload.held(), tick)) { return; }
        if (!payload.held()) {
            if (drill != null) drill.release(player, tick, interrupted || !wasActive || newEpoch
                    || !sameWeapon(player, state) || payload.slot() != state.slot
                    || !payload.dimension().equals(player.level().dimension().location()));
            state.weapon = null;
            return;
        }
        if (drill == null && payload.dimension().equals(player.level().dimension().location())
                && payload.slot() == player.getInventory().selected
                && player.isAlive() && !player.isSpectator() && !player.isSleeping() && !player.isUsingItem()
                && !player.isChangingDimension()
                && player.containerMenu == player.inventoryMenu
                && player.getMainHandItem().getItem() instanceof com.abyssredemption.absmod.item.SpectralBladeItem) {
            if (!com.abyssredemption.absmod.spirit.SpiritTransformationService.recallForAttack(player)) {
                state.session.stop(); return;
            }
        }
        if (!payload.dimension().equals(player.level().dimension().location())
                || !eligible(player) || payload.slot() != player.getInventory().selected) {
            state.session.stop();
            return;
        }
        if (newEpoch) {
            if (drill != null && (wasActive || !drill.press(tick))) {
                BladePractice.message(player, "settle");
                state.session.stop();
                return;
            }
            state.weapon = player.getMainHandItem();
            state.soul = state.weapon.get(BladeSoulComponents.REFERENCE);
            state.level = player.level();
            state.slot = payload.slot();
        }
        if (!sameWeapon(player, state)) { state.session.stop(); }
        else if (newEpoch) com.abyssredemption.absmod.growth.ListeningGuard.cancel(player);
    }

    public void tick(MinecraftServer server) {
        tick++;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            State state = players.get(player.getUUID());
            if (state == null) {
                if (!(player.getMainHandItem().getItem() instanceof MeowBladeItem)) { continue; }
                state = new State();
                players.put(player.getUUID(), state);
            }
            checkPresentation(player, state);
            if (state.cuts != null && !state.cuts.valid(player, tick)) state.cuts = null;
            updateCombo(player, state);
            if(state.heavyPending && (!eligible(player) || state.heavyWeapon!=player.getMainHandItem()
                || state.heavyLevel!=player.level() || state.heavySlot!=player.getInventory().selected
                || !Objects.equals(state.heavySoul,player.getMainHandItem().get(BladeSoulComponents.REFERENCE)))) {
                cancelHeavy(player, state, "interrupted");
            }
            var drill = BladePractice.current(player);
            if (drill != null) {
                String reason = eligible(player) ? drill.update(player, tick, state.session.active(tick)) : "leave";
                if (reason != null) {
                    endPractice(player, reason);
                    drill = null;
                }
            }
            boolean heavy=state.heavyPending && tick>=state.heavyAt;
            boolean active = state.session.active(tick) && eligible(player) && sameWeapon(player, state);
            if (!active) { state.session.stop(); state.weapon = null; }
            // Keep the original press alive for its real release, without spending another action.
            if (drill != null && !drill.wantsCut()) active = false;
            if(state.heavyPending)active=heavy;
            // The authoritative effective attribute already includes any external modifier once.
            double speed = player.getAttributeValue(Attributes.ATTACK_SPEED);
            if (!Double.isFinite(speed) || speed <= 0) { state.session.stop(); active = false; }
            if (active && speed > CombatProbeSettings.MAX_ACTIONS_PER_SECOND && !state.capReported) {
                LogUtils.getLogger().info("AbsMod combat probe caps action budget at {} actions/s for {}; actual attribute={}",
                        CombatProbeSettings.MAX_ACTIONS_PER_SECOND, player.getUUID(), speed);
                state.capReported = true;
            }
            net.minecraft.world.phys.HitResult hit = active ? BladeAttackExecutor.pick(player) : null;
            if (drill != null && hit != null && !drill.aimed(player, hit, tick)) {
                state.session.stop();
                active = false;
            }
            if (hit != null && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                active = false;
                cancelHeavy(player, state, "blocked");
                state.session.stop();
            }
            if (state.cadence.tick(tick, active, speed, player.getMainHandItem())) {
                state.authorized++;
                state.lastAttackId = UUID.randomUUID();
                var blade = (MeowBladeItem) player.getMainHandItem().getItem();
                var origin = BladeOrigin.capture(player);
                state.presentation = new Presentation(player.getMainHandItem(), origin.slot(), player.level(),
                        state.lastAttackId, tick, drill != null);
                int stacksBefore = state.combo.stacks();
                boolean confirmedHit;
                var damage=player.getAttribute(Attributes.ATTACK_DAMAGE);
                var heavyId=net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("absmod","heavy_damage");
                try {
                    if(heavy)damage.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                        heavyId,blade.stage().attackDamage()*.8,net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
                    confirmedHit = drill == null && (!(hit instanceof EntityHitResult entityHit)
                            || attackAllowed.test(player, entityHit)) && BladeAttackExecutor.attack(player, hit);
                } finally { if(heavy){damage.removeModifier(heavyId);state.heavyPending=false;} }
                var victim = confirmedHit && hit instanceof EntityHitResult entityHit
                        ? BossPressure.ownerOfHit(entityHit.getEntity()) : null;
                if (heavy && victim != null) {
                    BladeStun.apply(victim);
                    com.abyssredemption.absmod.spirit.BladeAdvancements.award(player,"dark_heavy");
                }
                // The final point of durability can be spent during the authorized attack.
                if (victim instanceof net.minecraft.world.entity.monster.Enemy) {
                    BlossomRelay.hit(player, victim, BlossomRelay.Role.BLADE);
                    com.abyssredemption.absmod.spirit.BladeAdvancements.award(player, "blossom_cut");
                }
                state.cuts = !heavy && victim != null && sameWeapon(player, state)
                        ? TechniqueTrials.cut(player, victim, state.cuts, state.authorized, tick) : null;
                updateCombo(player, state);
                if (confirmedHit && eligible(player) && (heavy || sameWeapon(player, state))) {
                    state.combo.recordHit(tick, state.authorized, blade.stage().maxComboStacks());
                    if (victim != null) com.abyssredemption.absmod.spirit.BladeAffection.hit(player, victim);
                }
                if (state.tracing) {
                    LogUtils.getLogger().info("AbsMod blade attack player={} tick={} attackId={} epoch={} stage={} speed={} primaryHit={} stacksBefore={} stacksAfter={}",
                            player.getUUID(), tick, state.lastAttackId, state.session.epoch(), blade.stage().number(), speed, confirmedHit, stacksBefore, state.combo.stacks());
                }
                if(heavy)LogUtils.getLogger().info("AbsMod heavy attack player={} attackId={} hit={}",player.getUUID(),state.lastAttackId,confirmedHit);
                BladeSwingStyle style = BladeSwingStyle.regular(blade.stage().route());
                if (heavy) {
                    style = confirmedHit && hit instanceof EntityHitResult
                            ? BladeSwingStyle.HEAVY_IMPACT : BladeSwingStyle.HEAVY;
                }
                var swing = new BladeSwingPayload(player.getUUID(), state.lastAttackId,
                        state.authorized, player.level().getGameTime(), (float) (20.0 / speed), style, origin);
                var observer = swing.forObserver();
                for (var viewer : server.getPlayerList().getPlayers()) {
                    if (viewer.level() == player.level() && viewer.distanceToSqr(player) <= 32 * 32)
                        send.accept(viewer, viewer == player ? swing : observer);
                }
                if (drill != null) drill.cut(player, tick);
                if (heavy) {
                    // Queue the impact pose before ending anticipation, and clear the HUD before the result text.
                    syncStatus(player, state);
                    player.sendSystemMessage(Component.translatable(style == BladeSwingStyle.HEAVY_IMPACT
                            ? "combat.absmod.heavy_hit" : "combat.absmod.heavy_miss"), true);
                    continue;
                }
            }
            syncStatus(player, state);
        }
    }

    private record Presentation(ItemStack weapon, int slot, Object level, UUID attackId, long tick, boolean practice) {}

    private void checkPresentation(ServerPlayer player, State state) {
        var shown = state.presentation;
        if (shown == null) return;
        if (tick - shown.tick > 50 || player.level() != shown.level) {
            state.presentation = null;
        } else if (player.getInventory().selected != shown.slot || player.getMainHandItem() != shown.weapon) {
            // Use the attack UUID even for two indistinguishable, unbound swords in adjacent slots.
            state.presentation = null;
            // The original audience may have walked past the 32-block start radius.
            release.accept(player, new BladeReleasePayload(player.getUUID(), shown.attackId));
        }
    }

    private void cancelHeavy(ServerPlayer player, State state, String reason) {
        if (state.heavyPending) {
            state.heavyPending = false;
            syncStatus(player, state);
            player.sendSystemMessage(Component.translatable("combat.absmod.heavy_cancelled." + reason), true);
        }
    }

    private void syncStatus(ServerPlayer player, State state) {
        BladeCombatStatusPayload status = BladeCombatStatusPayload.EMPTY;
        if (player.isAlive() && !player.isSpectator() && !player.isChangingDimension()
                && player.getMainHandItem().getItem() instanceof MeowBladeItem blade) {
            boolean dark = blade.stage().route() == BladeRoute.DARK;
            int windup = state.heavyPending ? (int) Math.max(1, state.heavyAt - tick) : 0;
            int cooldown = (int) ((Math.max(0, state.nextHeavy - tick) + 19) / 20);
            status = new BladeCombatStatusPayload(player.getInventory().selected, dark, blade.stage().number(),
                    dark ? 0 : state.combo.stacks(), !dark && state.combo.decaying(tick),
                    dark ? windup : 0, dark ? cooldown : 0,
                    dark && windup > 0 ? Optional.of(BladeOrigin.capture(player)) : Optional.empty());
        }
        // Force a refresh on a dimension change even when slot and blade stage match.
        if (!status.equals(state.lastStatus) || state.lastStatusLevel != player.level()) {
            // Notify each observer once, including anyone who comes into range during anticipation.
            if (status.windupTicks() > 0) {
                var origin = status.windupOrigin().orElseThrow().forObserver();
                var start = new BladeWindupPayload(player.getUUID(), origin, player.level().getGameTime(), status.windupTicks());
                for (var viewer : player.serverLevel().players()) {
                    if (viewer != player && viewer.distanceToSqr(player) <= 32 * 32 && state.windupViewers.add(viewer.getUUID()))
                        sendWindup.accept(viewer, start);
                }
            } else if (state.lastStatus.windupTicks() > 0) {
                var origin = state.lastStatus.windupOrigin().orElseThrow().forObserver();
                var stop = new BladeWindupPayload(player.getUUID(), origin, player.level().getGameTime(), 0);
                for (var id : state.windupViewers) {
                    var viewer = player.server.getPlayerList().getPlayer(id);
                    if (viewer != null && viewer.level() == state.lastStatusLevel) sendWindup.accept(viewer, stop);
                }
                state.windupViewers.clear();
            }
            state.lastStatus = status;
            state.lastStatusLevel = player.level();
            sendStatus.accept(player, status);
        }
    }

    public String inspect(ServerPlayer player) {
        State state = players.get(player.getUUID());
        return state == null ? "idle" : "tracing=" + state.tracing + ", held=" + state.session.active(tick)
                + ", epoch=" + state.session.epoch() + ", sequence=" + state.session.sequence()
                + ", comboStacks=" + state.combo.stacks() + ", comboBonusesApplied=true"
                + ", authorized=" + state.authorized + ", lastAttackId=" + state.lastAttackId + ", automaticDamage=true";
    }

    private void updateCombo(ServerPlayer player, State state) {
        var stack = player.getMainHandItem();
        boolean bound = player.isAlive() && !player.isSpectator() && !player.isChangingDimension()
                && stack.getCount() == 1 && stack.getItem() instanceof MeowBladeItem;
        state.combo.bind(bound ? stack : null, stack.get(BladeSoulComponents.REFERENCE),
                player.level(), player.getInventory().selected);
        state.combo.advance(tick);
        BladeComboAttributes.update(player,state.combo.stacks());
    }

    private static boolean sameWeapon(ServerPlayer player, State state) {
        return state.weapon == player.getMainHandItem() && state.level == player.level()
                && state.slot == player.getInventory().selected && state.weapon != null
                && Objects.equals(state.soul, state.weapon.get(BladeSoulComponents.REFERENCE));
    }

    private static boolean eligible(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || player.isSleeping() || player.isUsingItem() || (player.getMainHandItem().getDamageValue() >= player.getMainHandItem().getMaxDamage())
                || player.getCooldowns().isOnCooldown(player.getMainHandItem().getItem())
                || !player.getMainHandItem().isItemEnabled(player.level().enabledFeatures())
                || player.isChangingDimension()
                || player.containerMenu != player.inventoryMenu
                || player.getMainHandItem().getCount() != 1 || !(player.getMainHandItem().getItem() instanceof MeowBladeItem)) {
            return false;
        }
        // Existing soul references must remain valid; probing a new blade never initializes it.
        if (player.getMainHandItem().has(BladeSoulComponents.REFERENCE)) {
            try {
                var store = BladeSoulStore.find(player.level().getServer());
                if (store.isEmpty()) { return false; }
                BladeSoulService.requireRecord(store.get(), player.getMainHandItem());
            } catch (IllegalStateException exception) { return false; }
        }
        return true;
    }

    private static final class State {
        final Set<UUID> windupViewers = new HashSet<>();
        final AttackInputSession session = new AttackInputSession();
        final BladeComboState combo = new BladeComboState();
        TechniqueTrials.Cuts cuts;
        final AttackCadence cadence = new AttackCadence();
        boolean tracing;
        boolean capReported;
        ItemStack weapon;
        BladeSoulReference soul;
        Object level;
        int slot;
        long authorized;
        UUID lastAttackId;
        long heavySequence=-1,heavyAt,nextHeavy;
        boolean heavyPending;
        ItemStack heavyWeapon;
        BladeSoulReference heavySoul;
        Object heavyLevel;
        int heavySlot;
        Presentation presentation;
        Object lastStatusLevel;
        BladeCombatStatusPayload lastStatus = BladeCombatStatusPayload.EMPTY;
    }
}
