package com.abyssredemption.absmod.neoforge;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.client.*;
import com.abyssredemption.absmod.client.boss.GuardianWarnings;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;
@Mod(value="absmod",dist=Dist.CLIENT)
public final class AbsModNeoForgeClient {
    private final Set<GuardianEncounter> guardians = Collections.newSetFromMap(new IdentityHashMap<>());
    private final MeowSlashEffects effects=new MeowSlashEffects();
    private final BladePracticeClient practice = new BladePracticeClient(PacketDistributor::sendToServer);
    private final BladeCombatClient combat = new BladeCombatClient(PacketDistributor::sendToServer, practice);
    public AbsModNeoForgeClient(IEventBus bus) {
        if (net.neoforged.fml.ModList.get().isLoaded("tacz")) {
            com.abyssredemption.absmod.neoforge.arsenal.PetalBenchScreen.register();
            com.abyssredemption.absmod.neoforge.arsenal.PetalPoseRecovery.register(bus);
            com.abyssredemption.absmod.neoforge.arsenal.PetalGlint.register(bus);
        }
        bus.addListener((net.neoforged.fml.event.lifecycle.FMLClientSetupEvent event) -> event.enqueueWork(() -> {
            for (String name : java.util.List.of("pull", "pulling")) {
                var key = net.minecraft.resources.ResourceLocation.withDefaultNamespace(name);
                var predicate = net.minecraft.client.renderer.item.ItemProperties.getProperty(
                        net.minecraft.world.item.Items.BOW.getDefaultInstance(), key);
                com.abyssredemption.absmod.registry.ModItems.BLOSSOM_BOWS.forEach(bow ->
                        net.minecraft.client.renderer.item.ItemProperties.register(bow.get(), key, predicate));
            }
        }));
        bus.addListener((net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) -> {
            event.register(com.abyssredemption.absmod.commission.CommissionMenu.TYPE,
                    com.abyssredemption.absmod.client.CommissionScreen::new);
            event.register(com.abyssredemption.absmod.growth.TemperingMenu.TYPE, TemperingScreen::new);
            event.register(com.abyssredemption.absmod.growth.MineralStepMenu.TYPE,
                    com.abyssredemption.absmod.client.MineralStepScreen::new);
            event.register(com.abyssredemption.absmod.growth.BladeColorMenu.TYPE,
                    com.abyssredemption.absmod.client.BladeColorScreen::new);
            event.register(com.abyssredemption.absmod.growth.SupplyPlanMenu.TYPE,
                    com.abyssredemption.absmod.client.SupplyPlanScreen::new);
            event.register(com.abyssredemption.absmod.spirit.ResonanceMenu.TYPE,
                    com.abyssredemption.absmod.client.ResonanceScreen::new);
            event.register(com.abyssredemption.absmod.cat.CatJournalMenu.TYPE,
                    com.abyssredemption.absmod.client.CatJournalScreen::new);
        });
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerEntityRenderer(com.abyssredemption.absmod.boss.MoonveilHart.type(),
                    com.abyssredemption.absmod.client.boss.MoonveilHartRenderer::new);
            for (var kind : com.abyssredemption.absmod.boss.GuardianKind.values()) {
                if (kind.isHart()) continue;
                var type = com.abyssredemption.absmod.boss.BlossomGuardian.type(kind);
                if (kind.tier() <= 5) {
                    event.registerEntityRenderer(type, com.abyssredemption.absmod.client.boss.WildGuardianRenderer::new);
                } else {
                    event.registerEntityRenderer(type, com.abyssredemption.absmod.client.boss.AstralGuardianRenderer::new);
                }
            }
        });
        bus.addListener((EntityRenderersEvent.RegisterRenderers event) -> event.registerEntityRenderer(
                com.abyssredemption.absmod.registry.CherryInteriors.FRAME.get(), net.minecraft.client.renderer.entity.ItemFrameRenderer::new));
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> e.registerEntityRenderer(
                com.abyssredemption.absmod.entity.MirrorEchoEntity.type(), MirrorEchoRenderer::new));
        bus.addListener((RegisterMenuScreensEvent e) -> e.register(com.abyssredemption.absmod.spirit.SpiritGameMenu.TYPE,
                com.abyssredemption.absmod.client.SpiritGameScreen::new));
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> e.registerBlockEntityRenderer(
                com.abyssredemption.absmod.block.MilkshakeTrayBlockEntity.type(), MilkshakeTrayRenderer::new));
        bus.addListener((RegisterColorHandlersEvent.Item e)->e.register((stack,index)->0x66FFD7EF,
            com.abyssredemption.absmod.registry.ModItems.SPECTRAL_BLADES.stream().map(java.util.function.Supplier::get).toArray(net.minecraft.world.item.Item[]::new)));
        bus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(BladeKeys.HEAVY);
            event.register(BladeKeys.COMBAT_HUD);
            event.register(com.abyssredemption.absmod.client.FieldTemperHud.FOLD);
        });
        bus.addListener((EntityRenderersEvent.RegisterRenderers e)->e.registerEntityRenderer(com.abyssredemption.absmod.entity.SpiritEntityType.get(),com.abyssredemption.absmod.client.spirit.BladeSpiritRenderer::new));
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerEntityRenderer(com.abyssredemption.absmod.garden.GardenGuide.type(),
                    context -> new com.abyssredemption.absmod.client.garden.CourtRenderer<>(context, "garden_guide"));
            e.registerEntityRenderer(com.abyssredemption.absmod.garden.TrialGuard.type(),
                    context -> new com.abyssredemption.absmod.client.garden.CourtRenderer<>(context, "trial_guard"));
        });
        ClientPayloadBridge.finish=com.abyssredemption.absmod.client.animation.FinisherMotion::begin;
        ClientPayloadBridge.practice = p -> practice.accept(Minecraft.getInstance(), p);
        ClientPayloadBridge.practiceClick = practice::click;
        com.abyssredemption.absmod.neoforge.client.MineralStepEvents.register(bus);
        ClientPayloadBridge.guideCompanion = com.abyssredemption.absmod.neoforge.client.GuideIndexEvents::accept;
        com.abyssredemption.absmod.neoforge.client.RangedPracticeEvents.register();
        ClientPayloadBridge.duelHint = com.abyssredemption.absmod.client.DuelHintHud::accept;
        com.abyssredemption.absmod.neoforge.client.BladeCalibrationEvents.register(bus);
        new com.abyssredemption.absmod.neoforge.client.ListeningGuardClient();
        ClientPayloadBridge.fieldTemper = (payload, connection) -> {
            var mc = Minecraft.getInstance();
            var current = mc.getConnection();
            if (current != null && current.getConnection() == connection && connection.isConnected()) {
                com.abyssredemption.absmod.client.FieldTemperHud.accept(mc, payload);
            }
        };
        ClientPayloadBridge.bladeColor = (payload, connection) -> {
            var mc = Minecraft.getInstance();
            var current = mc.getConnection();
            if (current != null && current.getConnection() == connection && connection.isConnected()) {
                com.abyssredemption.absmod.client.BladeColorSelection.accept(mc, payload.color().id());
            }
        };
        ClientPayloadBridge.patrol = payload -> com.abyssredemption.absmod.client.PatrolJournalScreen.open(
                Minecraft.getInstance(), payload);
        ClientPayloadBridge.techniqueJournal = payload -> com.abyssredemption.absmod.client.TechniqueJournalScreen.open(
                Minecraft.getInstance(), payload);
        ClientPayloadBridge.pin = payload -> com.abyssredemption.absmod.client.JourneyPinHud.accept(
                Minecraft.getInstance(), payload);
        // A physical edge can fall between two tick samples. Ignore auto-repeat on a rebound attack key.
        NeoForge.EVENT_BUS.addListener((InputEvent.MouseButton.Post event) -> {
            combat.weaponKey(Minecraft.getInstance(), InputConstants.Type.MOUSE.getOrCreate(event.getButton()), event.getAction());
            if (Minecraft.getInstance().options.keyAttack.matchesMouse(event.getButton())) practice.clearAttackHold();
        });
        NeoForge.EVENT_BUS.addListener((InputEvent.Key event) -> {
            combat.weaponKey(Minecraft.getInstance(), InputConstants.getKey(event.getKey(), event.getScanCode()), event.getAction());
            if (event.getAction() != GLFW.GLFW_REPEAT
                    && Minecraft.getInstance().options.keyAttack.matches(event.getKey(), event.getScanCode()))
                practice.clearAttackHold();
        });
        NeoForge.EVENT_BUS.addListener((InputEvent.InteractionKeyMappingTriggered event) -> {
            if (practice.suppress(Minecraft.getInstance(), event.isUseItem(), event.isAttack())) {
                event.setSwingHand(false);
                event.setCanceled(true);
            }
        });
        ClientPayloadBridge.probe=p->combat.setEnabled(Minecraft.getInstance(),p.enabled());
        ClientPayloadBridge.status = p -> combat.acceptStatus(Minecraft.getInstance(), p);
        ClientPayloadBridge.release = effects::release;
        ClientPayloadBridge.windup = p -> com.abyssredemption.absmod.client.animation.BladeMotionPlayer
                .observeWindup(Minecraft.getInstance(), p);
        ClientPayloadBridge.swing=p->effects.confirm(Minecraft.getInstance(),p);
        var mastery = new MasteryVisuals();
        com.abyssredemption.absmod.neoforge.growth.TemperingEvents.receive = mastery::accept;
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> mastery.tick());
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Post event) -> mastery.render(event.getGuiGraphics()));
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.player.ItemTooltipEvent event) ->
                MasteryVisuals.tooltip(event.getItemStack(), event.getToolTip()));
        NeoForge.EVENT_BUS.addListener(LandmarkTrailClient::onPress);
        // Poll mapping-only clicks before Curios reads its inventory key at the same phase.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST,
                (ClientTickEvent.Post event) -> combat.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener(this::tick);
        // Only track guardians the client actually received. Do not search chunk sections each frame.
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, (EntityJoinLevelEvent event) -> {
            if (event.getEntity() instanceof GuardianEncounter boss && event.getLevel().isClientSide()) guardians.add(boss);
        });
        NeoForge.EVENT_BUS.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getEntity() instanceof GuardianEncounter boss && event.getLevel().isClientSide()) guardians.remove(boss);
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
            if (event.getLevel().isClientSide()) guardians.removeIf(boss -> boss.level() == event.getLevel());
        });
        NeoForge.EVENT_BUS.addListener(this::render);
    }
    private void tick(ClientTickEvent.Post event) {
        effects.tick(Minecraft.getInstance());
    }
    private void render(RenderLevelStageEvent event) {
        if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES)return;
        var mc=Minecraft.getInstance();var camera=event.getCamera();var rotation=camera.rotation();
        if (mc.level != null && !guardians.isEmpty()) {
            GuardianWarnings.render(mc.level, guardians, camera.getPosition(),
                    event.getPartialTick().getGameTimeDeltaPartialTick(false), event.getPoseStack(),
                    mc.renderBuffers().bufferSource());
        }
        MeowSlashRenderer.render(effects.extract(camera.getPosition(),event.getPartialTick().getGameTimeDeltaPartialTick(false)),
            new Vec3(rotation.transform(new Vector3f(1,0,0))),new Vec3(rotation.transform(new Vector3f(0,1,0))),event.getPoseStack(),mc.renderBuffers().bufferSource());
    }
}
