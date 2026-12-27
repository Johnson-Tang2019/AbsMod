package com.abyssredemption.absmod.neoforge.growth;

import com.abyssredemption.absmod.combat.BlossomRelay;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.neoforge.arsenal.PetalGuns;
import com.abyssredemption.absmod.network.CombatFeedback;
import com.abyssredemption.absmod.network.CombatFeedback.Burst;
import com.abyssredemption.absmod.network.CombatFeedback.Recovery;
import com.abyssredemption.absmod.network.MasteryCue;
import com.abyssredemption.absmod.network.RelayCue;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class TemperingEvents {
    public static Consumer<CombatFeedback> receive = event -> {};
    private static final Map<ServerPlayer, Long> RECOVERING = new WeakHashMap<>();

    private TemperingEvents() {}

    public static void register(IEventBus modBus) {
        if (ModList.get().isLoaded("tacz")) Guns.bind();
        MasteryEvents.register(modBus, (WeaponMastery.ArtFeedback) TemperingEvents::confirmed);
        BlossomRelay.bindFeedback((player, cue) -> PacketDistributor.sendToPlayer(player, cue));
        modBus.addListener((RegisterPayloadHandlersEvent event) ->
                event.registrar("3").playToClient(MasteryCue.TYPE, MasteryCue.CODEC,
                        (payload, context) -> receive.accept(payload))
                        .playToClient(Burst.TYPE, Burst.CODEC, (payload, context) -> receive.accept(payload))
                        .playToClient(Recovery.TYPE, Recovery.CODEC, (payload, context) -> receive.accept(payload))
                        .playToClient(RelayCue.TYPE, RelayCue.CODEC, (payload, context) -> receive.accept(payload)));
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> synchronize(event));
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> synchronize(event));
        bus.addListener((PlayerEvent.PlayerRespawnEvent event) -> synchronize(event));
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) RECOVERING.remove(player);
        });
        bus.addListener((PlayerTickEvent.Post event) -> {
            if (!(event.getEntity() instanceof ServerPlayer player)) return;
            Long next = RECOVERING.get(player);
            if (next != null && player.server.overworld().getGameTime() >= next) publishRecovery(player);
        });
    }

    private static void synchronize(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            publishRecovery(player);
        }
    }

    private static void publishRecovery(ServerPlayer player) {
        int ticks = MasteryCombat.cooldownTicks(player);
        schedule(player, ticks);
        PacketDistributor.sendToPlayer(player, new Recovery(player.getId(), player.level().dimension().location(),
                player.level().getGameTime(), ticks));
    }

    // Resample only players on cooldown. The server sends the final ready signal, including at low TPS.
    private static void schedule(ServerPlayer player, int ticks) {
        if (ticks <= 0) RECOVERING.remove(player);
        else RECOVERING.put(player, player.server.overworld().getGameTime() + Math.min(ticks, 20));
    }

    private static void confirmed(ServerPlayer player, LivingEntity victim, ItemStack stack, int gain, int activatedArt) {
        var record = WeaponMastery.read(stack);
        boolean triggered = activatedArt != 0;
        var path = WeaponPaths.identify(stack);
        if (path == null) return;
        BladeAdvancements.award(player, "tempering/first");
        if (gain == 5) BladeAdvancements.award(player, "tempering/champion");
        if (triggered) BladeAdvancements.award(player, "tempering/awaken");
        var dimension = player.level().dimension().location();
        long now = player.level().getGameTime();
        int ticks = MasteryCombat.cooldownTicks(player);
        boolean dark = path.route() == BladeRoute.DARK;
        schedule(player, ticks);
        PacketDistributor.sendToPlayer(player, new MasteryCue(player.getId(), dimension, path.role(), record.rank(),
                triggered ? activatedArt : record.art(), gain, record.points(), ticks, now, dark, triggered));
        var aura = !triggered ? Burst.Aura.NONE : switch (activatedArt) {
            case 1 -> Burst.Aura.RISE;
            case 2 -> Burst.Aura.TRAIL;
            default -> Burst.Aura.HALO;
        };
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new Burst(player.getId(), dimension, now,
                victim.getX(), victim.getY(.56), victim.getZ(), dark, gain == 5 || record.rank() >= 2, aura));
    }

    /** Isolate optional types so servers without TaCZ can load every shared class. */
    private static final class Guns {
        static void bind() {
            WeaponPaths.bindGuns(PetalGuns::source, player ->
                    com.tacz.guns.api.entity.IGunOperator.fromLivingEntity(player)
                            .getSynReloadState().getStateType()
                            != com.tacz.guns.api.entity.ReloadState.StateType.NOT_RELOADING);
        }
    }
}
