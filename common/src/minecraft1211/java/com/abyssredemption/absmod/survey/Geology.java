package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.survey.GeologyNotes.Family;
import com.abyssredemption.absmod.survey.GeologyNotes.Method;
import com.abyssredemption.absmod.survey.GeologyNotes.Ore;
import com.abyssredemption.absmod.survey.GeologyNotes.Signal;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Server-owned mining notebook. No background ore search, loot changes or advancement checks on login. */
public final class Geology {
    private static final String[] GOALS = {"first", "echo", "layers", "span", "methods", "worlds"};
    private static final Map<ServerPlayer, Signal> ACTIVE = new WeakHashMap<>();

    private Geology() {}

    public record Snapshot(boolean available, @Nullable GeologyNotes notes, int echoTicks) {}

    @Nullable
    public static Family family(Level level) {
        if (level.dimension() == Level.OVERWORLD) return Family.OPAL;
        if (level.dimension() == Level.NETHER) return Family.SILVER;
        if (level.dimension() == Level.END) return Family.TIDE;
        return null;
    }

    private static boolean eligible(ServerPlayer player) {
        return Expedition.eligible(player) && player.server.isSameThread() && !player.isRemoved()
                && !player.isChangingDimension() && player.connection.isAcceptingMessages()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    /** A read neither consumes the current echo nor initializes absent player tags. */
    public static Snapshot snapshot(ServerPlayer player) {
        var notes = GeologyLedger.read(player.getPersistentData());
        if (notes == null) return new Snapshot(false, null, 0);
        var signal = ACTIVE.get(player);
        long now = player.level().getGameTime();
        int left = signal != null && signal.active(family(player.level()), now)
                ? GeologyNotes.ECHO_TICKS - (int) (now - signal.heard()) : 0;
        return new Snapshot(true, notes, left);
    }

    static void heard(ServerPlayer player, VeinSurvey.Signal heard) {
        if (!eligible(player)) return;
        Family source = switch (heard.ore()) {
            case OPAL -> Family.OPAL;
            case EMBER -> Family.SILVER;
            case TIDE -> Family.TIDE;
            default -> null;
        };
        if (source == null || source != family(player.level())) return;
        var pos = heard.position();
        ACTIVE.put(player, new Signal(source, player.level().getGameTime(), pos.getX(), pos.getY(), pos.getZ()));
    }

    @Nullable
    private static Method method(ServerPlayer player, ItemStack tool) {
        var registry = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        var silk = registry.getHolder(Enchantments.SILK_TOUCH).orElse(null);
        var fortune = registry.getHolder(Enchantments.FORTUNE).orElse(null);
        return silk == null || fortune == null ? null
                : Method.of(tool.getEnchantmentLevel(silk), tool.getEnchantmentLevel(fortune));
    }

    /** Called only by VeinOreBlock.playerDestroy, using the block state and the pre-wear tool. */
    static void mined(ServerPlayer player, BlockPos pos, BlockState state, ItemStack tool) {
        if (!eligible(player) || !(state.getBlock() instanceof VeinOreBlock)
                || !state.getValue(VeinOreBlock.NATURAL) || !tool.isCorrectToolForDrops(state)) return;
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        for (var ore : Ore.values()) {
            if (ore.family() == family(player.level()) && key.equals(Petalweaver.id(ore.block()))) {
                record(player, pos, ore, tool);
                return;
            }
        }
    }

    private static void record(ServerPlayer player, BlockPos pos, Ore ore, ItemStack tool) {
        var level = player.serverLevel();
        if (level.isOutsideBuildHeight(pos) || level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null)
            return;
        Homecoming.mined(player, ore);
        var root = player.getPersistentData();
        var previous = GeologyLedger.read(root);
        if (previous == null) return;
        long now = level.getGameTime();
        var signal = ACTIVE.get(player);
        boolean heard = signal != null && signal.matches(ore.family(), now, pos.getX(), pos.getY(), pos.getZ());
        var method = method(player, tool);
        var biome = level.getBiome(pos).unwrapKey().map(ResourceKey::location).orElse(null);
        if (method == null || biome == null) return;
        var next = previous.mine(ore, pos.getY(), biome.toString(), method, heard);
        if (next == previous || !GeologyLedger.save(root, previous, next)) return;
        if (signal != null && (heard || !signal.active(ore.family(), now))) ACTIVE.remove(player);
        // Only actions of the relevant kind can retry a missing definition after a pack reload.
        int eligible = GeologyNotes.FIRST | GeologyNotes.WORLDS;
        if (heard) eligible |= GeologyNotes.ECHO;
        if (ore.family() == Family.OPAL) eligible |= GeologyNotes.LAYERS | GeologyNotes.DEPTH;
        if (method != Method.PLAIN && next.hasSilk(ore.family()) && next.hasFortune(ore.family()))
            eligible |= GeologyNotes.METHODS;
        int marks = next.marks() & eligible;
        for (int i = 0; i < GOALS.length; i++) {
            if ((marks & (1 << i)) == 0) continue;
            var entry = player.server.getAdvancements().get(Petalweaver.id("progression/geology/" + GOALS[i]));
            if (entry != null && entry.value().criteria().size() == 1 && entry.value().criteria().containsKey("complete")
                    && !player.getAdvancements().getOrStartProgress(entry).isDone()) {
                player.getAdvancements().award(entry, "complete");
            }
        }
    }

    public static void forget(ServerPlayer player) { ACTIVE.remove(player); }
    public static void clear() { ACTIVE.clear(); }
}
