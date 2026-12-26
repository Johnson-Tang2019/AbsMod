package com.abyssredemption.absmod.neoforge.growth;

import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.neoforge.arsenal.PetalGuns;
import com.abyssredemption.absmod.network.MasteryCue;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class TemperingEvents {
    public static Consumer<MasteryCue> receive = event -> {};

    private TemperingEvents() {}

    public static void register(IEventBus modBus) {
        if (ModList.get().isLoaded("tacz")) Guns.bind();
        MasteryEvents.register(modBus, TemperingEvents::confirmed);
        modBus.addListener((RegisterPayloadHandlersEvent event) ->
                event.registrar("2").playToClient(MasteryCue.TYPE, MasteryCue.CODEC,
                        (payload, context) -> receive.accept(payload)));
    }

    private static void confirmed(ServerPlayer player, LivingEntity victim, ItemStack stack, int gain, boolean triggered) {
        var record = WeaponMastery.read(stack);
        var path = WeaponPaths.identify(stack);
        if (path == null) return;
        BladeAdvancements.award(player, "tempering/first");
        if (gain == 5) BladeAdvancements.award(player, "tempering/champion");
        if (triggered) BladeAdvancements.award(player, "tempering/awaken");
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new MasteryCue(player.getId(),
                victim.getX(), victim.getY(.56), victim.getZ(), record.rank(), record.art(), gain,
                record.points(), MasteryCombat.cooldownTicks(player), player.level().getGameTime(),
                path.route() == BladeRoute.DARK, triggered));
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
