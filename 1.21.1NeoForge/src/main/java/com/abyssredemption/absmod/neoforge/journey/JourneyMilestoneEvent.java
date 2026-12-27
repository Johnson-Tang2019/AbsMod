package com.abyssredemption.absmod.neoforge.journey;

import com.abyssredemption.absmod.api.journey.JourneyMilestone;
import net.neoforged.bus.api.Event;

/**
 * A personal Journey Log entry just became complete on the logical server.
 * This notification is synchronous, has no result, and cannot be cancelled.
 * It does not indicate that any other player completed an entry or earned a reward.
 */
public final class JourneyMilestoneEvent extends Event {
    private final JourneyMilestone milestone;

    JourneyMilestoneEvent(JourneyMilestone milestone) {
        this.milestone = milestone;
    }

    public JourneyMilestone milestone() {
        return milestone;
    }
}
