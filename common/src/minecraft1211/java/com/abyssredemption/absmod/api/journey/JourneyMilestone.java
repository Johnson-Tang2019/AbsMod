package com.abyssredemption.absmod.api.journey;

import java.util.Objects;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;

/** Immutable personal progress at the point of completion. No player, server or team references. */
public record JourneyMilestone(UUID playerId, ResourceLocation dimension, ResourceLocation advancement, long gameTime) {
    public JourneyMilestone {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(advancement, "advancement");
    }
}
