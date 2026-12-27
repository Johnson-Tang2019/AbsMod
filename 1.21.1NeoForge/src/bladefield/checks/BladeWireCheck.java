import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.network.BladeCombatStatusPayload;
import com.abyssredemption.absmod.network.BladeOrigin;
import com.abyssredemption.absmod.network.BladeReleasePayload;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.BladeWindupPayload;
import com.abyssredemption.absmod.network.CombatFeedback.Burst;
import com.abyssredemption.absmod.network.CombatFeedback.Recovery;
import com.abyssredemption.absmod.network.MasteryCue;
import com.abyssredemption.absmod.network.RelayCue;
import io.netty.buffer.Unpooled;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/** Exercise the packaged play codecs without instantiating any client or world. */
public final class BladeWireCheck {
    private static int packets;
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Wire check failed at packet " + packets);
    }

    private static <T> void roundTrip(StreamCodec<RegistryFriendlyByteBuf, T> codec, T packet) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY,
                net.neoforged.neoforge.network.connection.ConnectionType.NEOFORGE);
        try {
            codec.encode(buffer, packet);
            check(packet.equals(codec.decode(buffer)) && buffer.readableBytes() == 0);
            ++packets;
        } finally {
            buffer.release();
        }
    }

    public static void main(String[] args) {
        UUID user = UUID.randomUUID(), swing = UUID.randomUUID();
        var world = ResourceLocation.parse("minecraft:the_nether");
        for (int slot : new int[]{0, 4, 8}) for (int mask = 0; mask < 4; ++mask) {
            Optional<UUID> soul = (mask & 1) == 0 ? Optional.empty() : Optional.of(UUID.randomUUID());
            Optional<UUID> blade = (mask & 2) == 0 ? Optional.empty() : Optional.of(UUID.randomUUID());
            var origin = new BladeOrigin(world, slot, 7, blade.isPresent() ? 3 : 0, soul, blade);
            roundTrip(BladeCombatStatusPayload.CODEC, new BladeCombatStatusPayload(slot, true, 7, 0,
                    false, 11, 8, Optional.of(origin)));
            for (var style : BladeSwingStyle.values()) {
                var hit = new BladeSwingPayload(user, swing, 150L, 2000001000L, 3.4F, style, origin);
                roundTrip(BladeSwingPayload.CODEC, hit);
                roundTrip(BladeSwingPayload.CODEC, hit.forObserver());
                check(hit.origin().slot() == slot && hit.forObserver().origin().slot() == -1);
                check(hit.forObserver().origin().weapon().equals(blade) && hit.forObserver().origin().soul().equals(soul));
            }
            for (int ticks : new int[]{0, 12})
                roundTrip(BladeWindupPayload.CODEC, new BladeWindupPayload(user, origin.forObserver(), 120, ticks));
        }
        roundTrip(BladeCombatStatusPayload.CODEC, BladeCombatStatusPayload.EMPTY);
        roundTrip(BladeReleasePayload.CODEC, new BladeReleasePayload(user, swing));
        for (var aura : Burst.Aura.values()) {
            for (int mask = 0; mask < 4; mask++) {
                roundTrip(Burst.CODEC, new Burst(9, world, 30000, 12, 0, -12,
                        (mask & 1) != 0, (mask & 2) != 0, aura));
            }
        }
        for (var role : Role.values()) {
            roundTrip(MasteryCue.CODEC, new MasteryCue(9, world, role, 3, 2, 5, Integer.MAX_VALUE,
                    200, 30000, true, true));
            roundTrip(RelayCue.CODEC, new RelayCue(9, world, 30000, 23, user, role, false));
            roundTrip(RelayCue.CODEC, new RelayCue(9, world, 30000, 23, user, role, true));
        }
        int samples = 0;
        for (int ticks = 0; ticks <= 200; ++ticks) {
            roundTrip(Recovery.CODEC, new Recovery(9, world, 30000, ticks));
            var cue = new MasteryCue(9, world, Role.STAFF, 2, 1, 1, 19, ticks, 30000, false, false);
            roundTrip(MasteryCue.CODEC, cue);
            for (int age = 0; age <= 205; ++age) for (int skew = -9; skew <= 18; ++skew) {
                int expected = Math.max(0, ticks - age - Math.max(skew, 0));
                check(cue.secondsLeft(30000L + age + skew, age) == (expected + 19) / 20);
                ++samples;
            }
        }
        System.out.println("BLADE_WIRE_OK packets=" + packets + " timerSamples=" + samples);
    }
}
