package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Consume a completed solo result only. This route never grants victory or changes a guardian drop. */
final class NetherEchoRoute {
    private NetherEchoRoute() {}

    static void won(ServerPlayer player, GuardianKind kind) {
        String name = switch (kind) {
            case CINDER_LION -> "lion";
            case MAGMA_SCORPION -> "scorpion";
            case EMBER_PHOENIX -> "phoenix";
            default -> null;
        };
        if (name == null || !NetherEchoes.earned(player, kind)) return;
        BladeAdvancements.award(player, "nether_echoes/" + name);
        int count = Integer.bitCount(NetherEchoes.snapshot(player).mask());
        if (count == 3) {
            BladeAdvancements.award(player, "nether_echoes/trio");
            player.displayClientMessage(Component.translatable("nether_echo.absmod.trio"), false);
        } else {
            var guardian = Component.translatable("entity.absmod." + kind.id());
            player.displayClientMessage(Component.translatable("nether_echo.absmod.seal", guardian, count), false);
        }
    }
}
