package test.local.absfield;

import java.util.function.BiConsumer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Test-only barriers. Combat input, damage, animation and state packets stay in the packaged mod. */
@Mod("absfield")
public final class BladeField {
    static final String DUELIST = "PetalBlade", VIEWER = "PetalView";
    static final int PORT = Integer.getInteger("absfield.port", -1);
    static final String RUN = System.getProperty("absfield.session", "");
    static final boolean PAIR = Boolean.getBoolean("absfield.pair");
    static final boolean LEGACY = Boolean.getBoolean("absfield.legacy");
    static final boolean WINDUP_CHECK = Boolean.getBoolean("absfield.windupCheck");
    static final boolean SWEEP_CHECK = Boolean.getBoolean("absfield.sweepCheck");
    static final boolean SWAP_TEST = Boolean.getBoolean("absmod.swapTest");
    static final boolean FRESH_TEST = SWAP_TEST && Boolean.getBoolean("absmod.freshSwap");
    static final boolean WINDUP_EDGE = Boolean.getBoolean("absmod.windupEdge");
    static final boolean RELEASE_CHECK = Boolean.getBoolean("absfield.releaseCheck");
    static final int JOIN = -1;
    static final int ENTER_WINDUP = -100, EXIT_WINDUP = -200;
    static BiConsumer<Player, Integer> receive;

    public BladeField(IEventBus bus) {
        check(PORT > 0 && RUN.matches("[0-9]{13}"), "isolated launcher only");
        check(!SWAP_TEST || PAIR && !LEGACY, "swap probes require both clients and weapon history");
        check(!WINDUP_EDGE || PAIR && WINDUP_CHECK && !SWAP_TEST && !LEGACY,
                "windup edge requires two clients and the interruption scene");
        bus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playBidirectional(Cue.TYPE, Cue.CODEC, (value, context) -> receive.accept(context.player(), value.code)));
    }

    record Cue(int code) implements CustomPacketPayload {
        static final Type<Cue> TYPE = new Type<>(ResourceLocation.parse("absfield:stage"));
        static final StreamCodec<RegistryFriendlyByteBuf, Cue> CODEC =
                StreamCodec.composite(ByteBufCodecs.VAR_INT, Cue::code, Cue::new);
        @Override public Type<Cue> type() { return TYPE; }
    }

    enum Scene {
        START("meow_blade", 1, 1, 29),
        POSE("meow_blade_stage_9", 3, 1, 24),
        FLOW("meow_blade_stage_9", 3, 2, 92),
        FAST("meow_blade_stage_9", 3, 3, 25),
        DARK("dark_meow_blade_stage_8", 2, 2, 22),
        HEAVY("dark_meow_blade_stage_8", 3, 3, 36),
        COVER("meow_blade", 0, 0, 16),
        SWAP("meow_blade_stage_9", 0, 0, 30),
        INTERRUPT("dark_meow_blade_stage_8", 3, 3, 36),
        VANILLA("diamond_sword", 0, 0, 20),
        STAGE_SWAP("meow_blade", 1, 1, 52),
        HISTORY_SWAP("meow_blade", 1, 1, 52),
        FRESH_SWAP("meow_blade", 0, 0, 52);

        final String blade;
        final int rank, art, hold;
        Scene(String blade, int rank, int art, int hold) {
            this.blade = blade;
            this.rank = rank;
            this.art = art;
            this.hold = hold;
        }
        boolean glass() { return this == START || this == FAST; }
        boolean heavy() { return this == HEAVY || this == INTERRUPT; }
        boolean target() { return this == START || this == FLOW || heavy() || this == COVER || this == VANILLA; }
        boolean sweepTarget() { return SWEEP_CHECK && (this == START || this == HEAVY || this == VANILLA); }
        boolean swapProbe() { return this == STAGE_SWAP || this == HISTORY_SWAP || this == FRESH_SWAP; }
        boolean left() { return !swapProbe() && ordinal() >= FAST.ordinal(); }
        int setup() { return ordinal() * 2; }
        int begin() { return setup() + 1; }

        void verifyMastery(ItemStack weapon) throws ReflectiveOperationException {
            if (LEGACY || this == VANILLA) return;
            var mastery = Class.forName("com.abyssredemption.absmod.growth.WeaponMastery");
            var progress = mastery.getMethod("read", ItemStack.class).invoke(null, weapon);
            check((int) progress.getClass().getMethod("rank").invoke(progress) == rank
                    && (int) progress.getClass().getMethod("art").invoke(progress) == art, "wrong mastery " + this);
        }
    }

    static void check(boolean ok, String info) {
        if (!ok) throw new IllegalStateException("Blade field " + info);
    }
}
