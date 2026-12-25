package com.abyssredemption.absmod.expedition;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;

/** External fights share no registry entries, items, or progression gates with the nine guardians. */
public enum Expedition {
    NAGA("twilightforest:naga", 2),
    LICH("twilightforest:lich", 3),
    MINOSHROOM("twilightforest:minoshroom", 4),
    HYDRA("twilightforest:hydra", 5),
    NETHERITE_MONSTROSITY("cataclysm:netherite_monstrosity", 6),
    IGNIS("cataclysm:ignis", 7),
    THE_LEVIATHAN("cataclysm:the_leviathan", 8),
    ENDER_GUARDIAN("cataclysm:ender_guardian", 9),
    WILDEN_BOSS("ars_nouveau:wilden_boss", 5),
    POSSESSED_WARDEN("occultism:possessed_warden", 8);

    private static final Map<ResourceLocation, Expedition> TARGETS = new HashMap<>();

    static {
        for (Expedition expedition : values()) {
            TARGETS.put(expedition.target, expedition);
        }
    }

    private final ResourceLocation target;
    private final ResourceLocation advancement;
    private final int suggestedTier;

    Expedition(String entity, int suggestedTier) {
        this.target = ResourceLocation.parse(entity);
        this.advancement = ResourceLocation.fromNamespaceAndPath("absmod", "expeditions/" + target.getPath());
        this.suggestedTier = suggestedTier;
    }

    public ResourceLocation target() {
        return target;
    }

    public ResourceLocation advancement() {
        return advancement;
    }

    public int suggestedTier() {
        return suggestedTier;
    }

    public static boolean isTarget(LivingEntity victim) {
        return TARGETS.containsKey(BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()));
    }

    public boolean available() {
        return BuiltInRegistries.ENTITY_TYPE.containsKey(target);
    }

    public boolean completed(ServerPlayer player) {
        var entry = player.serverLevel().getServer().getAdvancements().get(advancement);
        return entry != null && player.getAdvancements().getOrStartProgress(entry).isDone();
    }

    public static boolean eligible(ServerPlayer player) {
        GameType mode = player.gameMode.getGameModeForPlayer();
        return player.connection != null && player.isAlive()
                && (mode == GameType.SURVIVAL || mode == GameType.ADVENTURE);
    }

    /** Lich doubles share their master's entity type. Only the doubles persist a MasterLich UUID. */
    public static Expedition identify(LivingEntity victim) {
        Expedition match = TARGETS.get(BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()));
        if (match == LICH && victim.saveWithoutId(new CompoundTag()).contains("MasterLich")) {
            return null;
        }
        return match;
    }

    /** Check the final entity state after the death event has finished dispatching. */
    public void finish(ServerPlayer player, LivingEntity victim) {
        if (!victim.isDeadOrDying() || !target.equals(BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()))) {
            return;
        }
        var entry = player.serverLevel().getServer().getAdvancements().get(advancement);
        if (entry != null && player.getAdvancements().award(entry, "complete")) {
            player.sendSystemMessage(Component.translatable("message.absmod.expedition.victory",
                    victim.getType().getDescription()));
        }
    }
}
