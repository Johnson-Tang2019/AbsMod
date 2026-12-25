package com.abyssredemption.absmod.enchantment;

import com.abyssredemption.absmod.landmark.Landmark;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;

/** Exploration enchantments read the live registry and the effective, not stored, level. */
public final class TrailEnchantments {
    public static final ResourceKey<Enchantment> CHEST_WHISPER = enchantment("chest_whisper");
    public static final ResourceKey<Enchantment> LANTERN_FEATHER = enchantment("lantern_feather");
    private static final ResourceLocation LANTERN = id("cherry_blossom_lantern");
    private static final Map<ResourceKey<LootTable>, Landmark> TABLES = new HashMap<>();
    private static final Set<ResourceLocation> KEEPSAKES = new HashSet<>();
    private static final String[] DIRECTIONS = {
            "south", "southeast", "east", "northeast", "north", "northwest", "west", "southwest"
    };
    private static final String MESSAGE = "harmony.absmod.";

    static {
        for (Landmark site : Landmark.values()) {
            TABLES.put(ResourceKey.create(Registries.LOOT_TABLE, id("chests/landmarks/" + site.getSerializedName())), site);
            KEEPSAKES.add(id(site.keepsake()));
        }
    }

    private TrailEnchantments() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("absmod", path);
    }

    private static ResourceKey<Enchantment> enchantment(String name) {
        return ResourceKey.create(Registries.ENCHANTMENT, id(name));
    }

    private static int level(Player player, ResourceKey<Enchantment> key, EquipmentSlot slot) {
        var stack = player.getItemBySlot(slot);
        if (stack.isEmpty()) return 0;
        return player.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolder(key)
                .filter(holder -> holder.value().matchingSlot(slot) && stack.supportsEnchantment(holder))
                .map(holder -> Math.min(2, stack.getEnchantmentLevel(holder)))
                .orElse(0);
    }

    public static int range(Player player) {
        return switch (level(player, CHEST_WHISPER, EquipmentSlot.HEAD)) {
            case 1 -> 12;
            case 2 -> 16;
            default -> 0;
        };
    }

    private record Echo(Landmark site, BlockPos pos, double distanceSquared) {}

    /** Never request new chunks, open an inventory, or materialize a loot table. */
    private static Echo nearest(ServerPlayer player, int radius) {
        var world = player.serverLevel();
        if (world.dimension() != Level.OVERWORLD) return null;
        var origin = player.blockPosition();
        Echo best = null;
        for (int x = SectionPos.blockToSectionCoord(origin.getX() - radius);
             x <= SectionPos.blockToSectionCoord(origin.getX() + radius); x++) {
            for (int z = SectionPos.blockToSectionCoord(origin.getZ() - radius);
                 z <= SectionPos.blockToSectionCoord(origin.getZ() + radius); z++) {
                var chunk = world.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                for (var entity : chunk.getBlockEntities().values()) {
                    if (!(entity instanceof ChestBlockEntity chest) || chest.isRemoved()) continue;
                    Landmark site = TABLES.get(chest.getLootTable());
                    if (site == null) continue;
                    var pos = chest.getBlockPos();
                    double distance = player.position().distanceToSqr(Vec3.atCenterOf(pos));
                    if (distance > radius * radius || best != null && distance >= best.distanceSquared()) continue;
                    best = new Echo(site, pos, distance);
                }
            }
        }
        return best;
    }

    public static void listen(ServerPlayer player, int radius) {
        Echo echo = nearest(player, radius);
        if (echo == null) {
            player.displayClientMessage(Component.translatable(MESSAGE + "quiet", radius), true);
            return;
        }
        Vec3 delta = Vec3.atCenterOf(echo.pos()).subtract(player.position());
        int octant = Math.floorMod((int) Math.round(Math.atan2(delta.x, delta.z) * 4 / Math.PI), 8);
        String heading = delta.horizontalDistanceSqr() < 1 ? "here" : DIRECTIONS[octant];
        int dy = echo.pos().getY() - player.getBlockY();
        Component vertical = dy == 0 ? Component.translatable(MESSAGE + "level")
                : Component.translatable(MESSAGE + (dy > 0 ? "above" : "below"), Math.abs(dy));
        player.displayClientMessage(Component.translatable(MESSAGE + "echo", Component.translatable(echo.site().title()),
                Component.translatable(MESSAGE + heading), Math.round(Math.sqrt(echo.distanceSquared())), vertical), true);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .6F, 1.1F);
        award(player, "chest_chime");
    }

    public static float cushion(ServerPlayer player, float distance) {
        if (!LANTERN.equals(BuiltInRegistries.ITEM.getKey(player.getOffhandItem().getItem()))) return distance;
        int power = level(player, LANTERN_FEATHER, EquipmentSlot.FEET);
        if (power <= 0) return distance;
        double safe = player.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
        if (distance <= safe) return distance;
        boolean carrying = KEEPSAKES.contains(BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()));
        float remaining = Math.max(0, distance - (1 + power + (carrying ? 1 : 0)));
        if (remaining <= safe) {
            player.serverLevel().sendParticles(ParticleTypes.CHERRY_LEAVES, player.getX(), player.getY() + .2,
                    player.getZ(), 5, .3, .08, .3, .02);
            award(player, "light_landing");
            if (carrying && distance > 5) award(player, "precious_cargo");
        }
        return remaining;
    }

    private static void award(ServerPlayer player, String name) {
        if (player.connection == null) return;
        var advancement = player.server.getAdvancements().get(id("harmony/" + name));
        if (advancement != null) player.getAdvancements().award(advancement, "complete");
    }
}
