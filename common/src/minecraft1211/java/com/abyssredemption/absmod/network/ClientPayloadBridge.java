package com.abyssredemption.absmod.network;

/** Client entrypoint installs handlers without loading client classes on a dedicated server. */
public final class ClientPayloadBridge {
    public static java.util.function.Consumer<PracticeSessionPayload> practice = payload -> {};
    public static java.util.function.Consumer<JourneyPinPayload> pin = payload -> {};
    public static java.util.function.Consumer<PatrolJournalPayload> patrol = payload -> {};
    public static java.util.function.Consumer<TechniqueJournalPayload> techniqueJournal = payload -> {};
    public static java.util.function.BiConsumer<GuardPayload, net.minecraft.network.Connection> guard =
            (payload, connection) -> {};
    public static java.util.function.BiConsumer<MineralStepPayload, net.minecraft.network.Connection> mineralStep =
            (payload, connection) -> {};
    public static java.util.function.BiConsumer<FieldTemperPayload, net.minecraft.network.Connection> fieldTemper =
            (payload, connection) -> {};
    public static java.util.function.BiConsumer<BladeColorPayload, net.minecraft.network.Connection> bladeColor =
            (payload, connection) -> {};
    public static java.util.function.Consumer<net.minecraft.core.BlockPos> practiceClick = pos -> {};
    public static java.util.function.Consumer<CombatProbePayload> probe=payload->{};
    public static java.util.function.Consumer<BladeSwingPayload> swing=payload->{};
    public static java.util.function.Consumer<BladeCombatStatusPayload> status = payload -> {};
    public static java.util.function.Consumer<FinisherPayload> finish = payload -> {};
    public static java.util.function.Consumer<BladeReleasePayload> release = payload -> {};
    public static java.util.function.Consumer<BladeWindupPayload> windup = payload -> {};
    public static java.util.function.BiConsumer<RangedPracticePayload, net.minecraft.network.Connection> rangedPractice =
            (payload, connection) -> {};
    public static java.util.function.BiConsumer<GuideCompanionPayload, net.minecraft.network.Connection> guideCompanion =
            (payload, connection) -> {};
    public static java.util.function.BiConsumer<DuelHintPayload, net.minecraft.network.Connection> duelHint =
            (payload, connection) -> {};
    private ClientPayloadBridge() {}
}
