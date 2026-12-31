package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.IdentityHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** An optional copper-and-stick survey for the first geode, before a vein lens can be crafted. */
public final class CrystalSounding {
    private static final ResourceLocation CLUSTER = ResourceLocation.parse("absmod:progression/sounding/cluster");
    private static final Map<ServerPlayer, Session> SESSIONS = new IdentityHashMap<>();
    private static final int NIGHT_TICKS = 90 * 20;

    private static final class Session {
        long nextTap;
        long nextScan;
        @Nullable GeodeReading signal;
        @Nullable GeodeReading.Chord chord;
    }

    private CrystalSounding() {}

    public static void forget(ServerPlayer player) { SESSIONS.remove(player); }
    public static void clear() { SESSIONS.clear(); }

    private static boolean rock(BlockState state) {
        return state.is(Blocks.STONE) || state.is(Blocks.DEEPSLATE) || state.is(Blocks.TUFF)
                || state.is(Blocks.GRANITE) || state.is(Blocks.DIORITE) || state.is(Blocks.ANDESITE);
    }

    private static int tone(BlockState state) {
        if (state.is(Blocks.SMOOTH_BASALT)) return 1;
        if (state.is(Blocks.CALCITE)) return 2;
        if (state.is(Blocks.AMETHYST_BLOCK)) return 4;
        return 0;
    }

    private static boolean bud(BlockState state) {
        return state.is(Blocks.AMETHYST_CLUSTER) || state.is(Blocks.LARGE_AMETHYST_BUD)
                || state.is(Blocks.MEDIUM_AMETHYST_BUD) || state.is(Blocks.SMALL_AMETHYST_BUD);
    }

    public static boolean matches(Player player, BlockState state) {
        return player.level().dimension() == Level.OVERWORLD && !player.isCreative() && !player.isSpectator()
                && player.isShiftKeyDown() && player.mayBuild() && player.getMainHandItem().is(Items.COPPER_INGOT)
                && player.getOffhandItem().is(Items.STICK) && (rock(state) || tone(state) != 0
                || state.is(Blocks.BUDDING_AMETHYST) || bud(state));
    }

    private static boolean visible(ServerPlayer player, BlockHitResult hit) {
        var level = player.serverLevel();
        var point = hit.getLocation();
        var eyes = player.getEyePosition();
        double distance = point.distanceTo(eyes);
        if (!(distance > 0 && distance <= Math.min(8, player.blockInteractionRange()) + .05)) return false;
        var pos = hit.getBlockPos();
        var end = point.add(point.subtract(eyes).scale(.04 / distance));
        // Test the clicked shape, not a second look direction that can change in transit.
        return BlockGetter.traverseBlocks(eyes, end, level, (world, cell) -> {
            var state = GeodeSearch.read(world, cell);
            if (state == null) return Boolean.FALSE;
            if (state.isAir() || state.is(Blocks.WATER)) return null;
            var shape = state.getShape(world, cell);
            var intersection = shape.clip(eyes, end, cell);
            if (intersection == null) return null;
            return cell.equals(pos) && point.distanceToSqr(intersection.getLocation()) <= .01;
        }, world -> Boolean.FALSE);
    }

    public static void tap(ServerPlayer player, BlockHitResult hit) {
        if (!player.server.isSameThread() || player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL
                || player.connection == null || !player.connection.isAcceptingMessages() || !player.isAlive()
                || player.isRemoved() || player.isChangingDimension() || player.getAbilities().instabuild
                || player.server.getPlayerList().getPlayer(player.getUUID()) != player
                || hit.getType() != HitResult.Type.BLOCK) return;
        var level = player.serverLevel();
        var pos = hit.getBlockPos();
        var state = GeodeSearch.read(level, pos);
        if (state == null || !matches(player, state) || !level.mayInteract(player, pos)
                || !player.canInteractWithBlock(pos, 0)) return;
        var session = SESSIONS.computeIfAbsent(player, key -> new Session());
        long now = level.getGameTime();
        if (now < session.nextTap || rock(state) && now < session.nextScan || !visible(player, hit)) return;
        session.nextTap = now + 6;
        if (rock(state)) {
            session.nextScan = now + 40;
            locate(player, session, now);
        } else if (state.is(Blocks.BUDDING_AMETHYST)) inspect(player, pos);
        else if (bud(state)) examine(player, pos, state);
        else play(player, session, now, pos, tone(state));
    }

    private static void locate(ServerPlayer player, Session session, long now) {
        var level = player.serverLevel();
        var at = player.blockPosition();
        var last = session.signal;
        boolean valid = last != null && GeodeReading.recent(now, last.sampled())
                && GeodeReading.within(at, last.anchor(), GeodeSearch.RADIUS) && GeodeSearch.budding(level, last.anchor());
        // Keep the same mother rock for the approach. Nearest-neighbour switching would fake a successful move.
        var anchor = valid ? last.anchor() : GeodeSearch.nearest(level, at, GeodeSearch.RADIUS);
        if (anchor == null) {
            session.signal = null;
            sound(player, SoundEvents.BASALT_HIT, .7F);
            say(player, "silent");
            return;
        }
        boolean closer = valid && last.closer(at);
        if (!valid || closer || at.distSqr(anchor) > last.start().distSqr(anchor))
            session.signal = new GeodeReading(anchor, at, now);
        var reading = session.signal;
        var strength = reading.strength(at);
        sound(player, SoundEvents.AMETHYST_BLOCK_CHIME,
                switch (strength) { case "strong" -> 1.55F; case "medium" -> 1.05F; default -> .65F; });
        say(player, closer ? "closer" : "signal", VeinSurvey.text(reading.bearing(at)),
                VeinSurvey.text(reading.elevation(at)), text(strength));
        award(player, "signal");
        if (closer) award(player, "closer");
    }

    private static void play(ServerPlayer player, Session session, long now, BlockPos pos, int tone) {
        var level = player.serverLevel();
        var current = session.chord;
        if (current == null || !current.accepts(pos, now) || !GeodeSearch.budding(level, current.anchor())) {
            var anchor = GeodeSearch.nearest(level, pos, GeodeSearch.CHAMBER);
            if (anchor == null) {
                say(player, "away");
                return;
            }
            current = new GeodeReading.Chord(anchor, 0, now);
        }
        var chord = current.add(tone);
        session.chord = chord.complete() ? null : chord;
        sound(player, SoundEvents.AMETHYST_BLOCK_RESONATE, tone == 1 ? .65F : tone == 2 ? 1F : 1.55F);
        if (!chord.complete()) {
            say(player, "part", chord.count(), text(chord.missing()));
            return;
        }
        // The performance, not acceptance of a potion by another mod, completes the journal entry.
        if (player.hasEffect(MobEffects.NIGHT_VISION)) say(player, "lit");
        else {
            var vision = new MobEffectInstance(MobEffects.NIGHT_VISION, NIGHT_TICKS, 0, false, false, true);
            boolean added = player.addEffect(vision) && player.getEffect(MobEffects.NIGHT_VISION) == vision;
            say(player, added ? "night" : "muted");
        }
        award(player, "chord");
    }

    private static void inspect(ServerPlayer player, BlockPos pos) {
        int space = 0, shoots = 0, mature = 0;
        for (var face : Direction.values()) {
            var next = GeodeSearch.read(player.serverLevel(), pos.relative(face));
            if (next == null) {
                say(player, "edge");
                return;
            }
            if (BuddingAmethystBlock.canClusterGrowAtState(next)) space++;
            else if (bud(next) && next.getValue(AmethystClusterBlock.FACING) == face) {
                if (next.is(Blocks.AMETHYST_CLUSTER)) mature++;
                else shoots++;
            }
        }
        sound(player, SoundEvents.AMETHYST_BLOCK_HIT, 1F);
        say(player, "bed", space, shoots, mature);
        if (space > 0) award(player, "cradle");
    }

    private static void examine(ServerPlayer player, BlockPos pos, BlockState state) {
        var behind = pos.relative(state.getValue(AmethystClusterBlock.FACING).getOpposite());
        if (!GeodeSearch.budding(player.serverLevel(), behind)) {
            say(player, "detached");
            return;
        }
        if (!state.is(Blocks.AMETHYST_CLUSTER)) {
            say(player, "growing", state.is(Blocks.SMALL_AMETHYST_BUD) ? 1 : state.is(Blocks.MEDIUM_AMETHYST_BUD) ? 2 : 3);
            return;
        }
        sound(player, SoundEvents.AMETHYST_BLOCK_CHIME, 1.8F);
        say(player, "ripe");
        award(player, "cluster");
    }

    /** A personal observation followed by a real sowing. Shards remain interchangeable. */
    public static void onSeed(ServerPlayer player) {
        var observed = player.server.getAdvancements().get(CLUSTER);
        if (observed != null && player.getAdvancements().getOrStartProgress(observed).isDone())
            award(player, "sow");
    }

    public static int tones(ServerPlayer player) {
        var session = SESSIONS.get(player);
        if (session == null || session.chord == null
                || !GeodeReading.recent(player.serverLevel().getGameTime(), session.chord.started())) return 0;
        return session.chord.heard();
    }

    private static void award(ServerPlayer player, String id) {
        BladeAdvancements.award(player, "sounding/" + id);
    }

    private static Component text(String id, Object... args) {
        return Component.translatable("sounding.absmod." + id, args);
    }

    private static void say(ServerPlayer player, String id, Object... args) {
        player.displayClientMessage(text(id, args), true);
    }

    private static void sound(ServerPlayer player, SoundEvent sound, float pitch) {
        player.playNotifySound(sound, SoundSource.BLOCKS, .8F, pitch);
    }
}
