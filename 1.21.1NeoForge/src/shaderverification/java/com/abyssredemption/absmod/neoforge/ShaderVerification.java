package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.MoonveilRitual;
import com.abyssredemption.absmod.client.EffectBuffers;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.network.BladeOrigin;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.abyssredemption.absmod.spirit.SpiritTransformationService;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Presentation confirmations for blades, regular bow and staff actions in a new flat world. */
@Mod(value = "absmod", dist = Dist.CLIENT)
public final class ShaderVerification {
    private final String world = System.getProperty("absmod.shaderWorld", "");
    private final boolean requireShader = Boolean.getBoolean("absmod.verifyShader");
    private boolean opening;
    private int tick, frames, sequence, warning;
    private CompletableFuture<Void> reload;

    public ShaderVerification() {
        check(world.matches("absmod-shaders-[0-9]+"), "fresh absmod-shaders-<digits> world required");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("Shader fixture: " + message);
    }

    private void frame(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ++frames != 1) return;
        var source = Minecraft.getInstance().renderBuffers().bufferSource();
        var effects = EffectBuffers.immediate(source);
        check(effects.getClass() == MultiBufferSource.BufferSource.class, "deferred overlay source");
        System.out.println("SHADER_BUFFERS world=" + source.getClass().getName() + " isolated=" + (source != effects));
    }

    private void checkPipeline() {
        check(frames > 0 && BladeMotionPlayer.isReady(), "missing render pass or blade preset");
        if (!requireShader) return;
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var instance = api.getMethod("getInstance").invoke(null);
            check(Boolean.TRUE.equals(api.getMethod("isShaderPackInUse").invoke(instance)), "Iris shader pack disabled");
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Iris API unavailable", failure);
        }
    }

    private void equip(Minecraft mc, String blade, boolean glass) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.submit(() -> {
            var player = server.getPlayerList().getPlayer(id);
            var level = player.serverLevel();
            if (sequence == 0) {
                level.setDayTime(1000L);
                for (int x = -9; x <= 9; ++x) for (int z = -9; z <= 9; ++z) {
                    var block = Math.abs(x) == 9 || Math.abs(z) == 9 ? Blocks.CHERRY_PLANKS : Blocks.BIRCH_PLANKS;
                    level.setBlockAndUpdate(new BlockPos(x, 90, z), block.defaultBlockState());
                }
                player.teleportTo(level, .5, 91, .5, 0, 7);
            }
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("absmod", blade));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
            player.setItemInHand(InteractionHand.OFF_HAND, glass ? new ItemStack(Items.GLASS) : ItemStack.EMPTY);
        }).join();
    }

    private void swing(Minecraft mc, BladeSwingStyle style) {
        checkPipeline();
        var confirm = new BladeSwingPayload(mc.player.getUUID(), UUID.randomUUID(), ++sequence,
                mc.level.getGameTime(), 7, style, BladeOrigin.capture(mc.player));
        ClientPayloadBridge.swing.accept(confirm);
        check(BladeMotionPlayer.pose(mc.player, .5F) != null, "unaccepted pose " + style);
        check(!BladeMotionPlayer.confirm(mc, confirm), "duplicate presentation");
    }

    private void shot(Minecraft mc, String name) {
        if (mc.options.getCameraType().isFirstPerson()) {
            check(!mc.options.hideGui, "first-person hands suppressed by F1");
            if (warning == 0 || tick - warning < 16) {
                check(mc.player.getMainHandItem().getItem() instanceof MeowBladeItem, "missing blade " + name);
            }
            if (name.startsWith("glass")) check(mc.player.getOffhandItem().is(Items.GLASS), "glass off hand " + name);
        }
        Screenshot.grab(mc.gameDirectory, world + "-" + name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void server(Minecraft mc, Consumer<ServerPlayer> task) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.submit(() -> task.accept(server.getPlayerList().getPlayer(id))).join();
    }

    private void use(Minecraft mc) {
        check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "client item use");
    }

    private void roles(Minecraft mc, int phase) {
        var source = new BlockPos(0, 92, -4);
        switch (phase) {
            case 16 -> {
                checkPipeline();
                System.out.println("SHADER_BLADE_PASS irisRequired=" + requireShader + " frames=" + frames
                        + " confirmations=" + sequence + " world=" + world);
                mc.options.particles().set(ParticleStatus.ALL);
                server(mc, player -> {
                    var level = player.serverLevel();
                    for (var boss : level.getEntitiesOfClass(GuardianEncounter.class, player.getBoundingBox().inflate(25))) {
                        boss.endEncounter();
                        boss.discard();
                    }
                    player.teleportTo(level, .5, 91, -3.5, 0, 7);
                    player.getInventory().setItem(8, new ItemStack(Items.ARROW, 6));
                    player.inventoryMenu.broadcastFullState();
                });
                equip(mc, "blossom_bow_stage_9", false);
            }
            case 38 -> {
                mc.options.keyUse.setDown(true);
                use(mc);
            }
            case 48 -> shot(mc, "bow-draw");
            case 66 -> {
                check(mc.player.isUsingItem() && mc.player.getTicksUsingItem() >= 20, "full bow draw");
                shot(mc, "bow-full");
                mc.options.keyUse.setDown(false);
                mc.gameMode.releaseUsingItem(mc.player);
            }
            case 79 -> {
                check(!mc.player.isUsingItem() && mc.player.getInventory().countItem(Items.ARROW) == 5, "one arrow");
                shot(mc, "bow-released");
                equip(mc, "blossom_staff_stage_9", false);
            }
            case 95, 135 -> use(mc);
            case 99, 103, 139, 143 -> shot(mc, "staff-" + phase);
            case 113, 153 -> {
                check(mc.player.getMainHandItem().getDamageValue() == 1, "one cast " + phase);
                if (phase == 113) equip(mc, "dark_blossom_staff_stage_8", false);
                else equip(mc, "meow_blade", false);
            }
            case 165 -> server(mc, player -> {
                var level = player.serverLevel();
                BladeSoulService.initialize(BladeSoulStore.forInitialization(level.getServer()),
                        player.getMainHandItem(), player.getUUID());
                var spirit = SpiritTransformationService.manifest(player);
                check(spirit != null, "manifest");
                // Hold the portrait four blocks away without triggering the follow goal.
                spirit.setNoAi(true);
                spirit.moveTo(.5, 91, .5, 180, 0);
                spirit.setYHeadRot(180);
                spirit.setYBodyRot(180);
            });
            case 255 -> {
                var spirits = mc.level.getEntitiesOfClass(BladeSpiritEntity.class, mc.player.getBoundingBox().inflate(10));
                check(spirits.size() == 1, "one nearby spirit");
                check(Math.abs(spirits.getFirst().distanceTo(mc.player) - 4.0F) < .2F, "spirit portrait distance");
                shot(mc, "spirit-day");
                server(mc, p -> p.teleportTo(p.serverLevel(), .5, 91, -1.2, 0, 7));
            }
            case 277 -> {
                // Reproduce the original close-up without changing the model or shader settings.
                var spirits = mc.level.getEntitiesOfClass(BladeSpiritEntity.class, mc.player.getBoundingBox().inflate(10));
                check(spirits.size() == 1 && Math.abs(spirits.getFirst().distanceTo(mc.player) - 1.7F) < .2F,
                        "spirit close-up distance");
                shot(mc, "spirit-close");
                server(mc, p -> {
                    p.teleportTo(p.serverLevel(), .5, 91, -3.5, 0, 7);
                    p.serverLevel().setDayTime(18000L);
                });
            }
            case 322 -> {
                check(mc.level.getBrightness(LightLayer.BLOCK, source) == 0, "initial darkness");
                shot(mc, "spirit-night");
                server(mc, p -> p.setItemInHand(InteractionHand.OFF_HAND, CherryLantern.LANTERN.toStack()));
            }
            case 361 -> {
                check(mc.level.getBrightness(LightLayer.BLOCK, source) == 14, "client lantern");
                check(mc.level.getBrightness(LightLayer.BLOCK, source.south(3)) == 11, "lantern radius");
                server(mc, p -> check(p.serverLevel().getBrightness(LightLayer.BLOCK, source) == 0,
                        "server light unchanged"));
                shot(mc, "spirit-lit");
                server(mc, p -> p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY));
            }
            case 388 -> {
                check(mc.level.getBrightness(LightLayer.BLOCK, source) == 0, "lantern removed");
                shot(mc, "spirit-off");
                checkPipeline();
                System.out.println("SHADER_ROLES_PASS bow=1 staff=2 spirit=1 clientLight=14/11/0 serverLight=0 "
                        + "irisRequired=" + requireShader + " world=" + world);
            }
            case 398 -> mc.stop();
            default -> {}
        }
    }

    private void callCrane(Minecraft mc) {
        mc.options.particles().set(ParticleStatus.MINIMAL);
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.submit(() -> {
            var player = server.getPlayerList().getPlayer(id);
            var level = player.serverLevel();
            var altar = new BlockPos(0, 90, 3);
            var main = player.getMainHandItem().copy();
            level.setBlockAndUpdate(altar, GuardianKind.DEW_CRANE.altar().defaultBlockState());
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BuiltInRegistries.ITEM.get(
                    ResourceLocation.parse("absmod:cherry_crystal"))));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.FEATHER));
            player.setShiftKeyDown(true);
            try {
                MoonveilRitual.invoke(player, altar);
                check(player.getOffhandItem().isEmpty(), "crane ritual rejected");
            } finally {
                player.setShiftKeyDown(false);
                player.setItemInHand(InteractionHand.MAIN_HAND, main);
            }
            player.teleportTo(level, .5, 91, -4.5, 0, 9);
        }).join();
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!opening && mc.screen instanceof TitleScreen) {
            opening = true;
            check(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "world already exists");
            mc.options.pauseOnLostFocus = false;
            mc.options.chatVisibility().set(ChatVisiblity.HIDDEN);
            mc.options.hideGui = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.getWindow().setWindowed(960, 600);
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.createWorldOpenFlows().createFreshLevel(world,
                    new LevelSettings("光影回归", GameType.SURVIVAL, false, Difficulty.EASY, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(42, false, false),
                    lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), new TitleScreen());
        }
        if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
        if (reload != null) {
            if (!reload.isDone()) return;
            reload.join();
            reload = null;
        }
        if (mc.screen != null || mc.getOverlay() != null) return;
        mc.getToasts().clear();
        switch (++tick) {
            case 25 -> equip(mc, "meow_blade", true);
            case 80 -> {
                check(mc.player.getOffhandItem().is(Items.GLASS), "glass off hand");
                shot(mc, "glass-ready");
                swing(mc, BladeSwingStyle.NORMAL);
            }
            case 82, 84, 86, 89, 93 -> shot(mc, "glass-swing-" + tick);
            case 102 -> shot(mc, "glass-recovered");
            case 105 -> {
                mc.options.hideGui = true;
                mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            }
            case 116 -> swing(mc, BladeSwingStyle.NORMAL);
            case 119, 122 -> shot(mc, "front-" + tick);
            case 141 -> {
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                equip(mc, "dark_meow_blade_stage_8", false);
            }
            case 161 -> swing(mc, BladeSwingStyle.HEAVY_IMPACT);
            case 165, 169 -> shot(mc, "heavy-" + tick);
            case 190 -> {
                mc.options.hideGui = false;
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                reload = mc.reloadResourcePacks();
            }
            case 210 -> shot(mc, "dark-ready");
            case 214 -> swing(mc, BladeSwingStyle.DARK);
            case 217, 219 -> shot(mc, "reloaded-" + tick);
            case 240 -> callCrane(mc);
            default -> {}
        }
        if (tick <= 240) return;
        if (warning == 0) {
            check(tick < 350, "no warning on the client");
            var nearby = mc.level.getEntitiesOfClass(GuardianEncounter.class, mc.player.getBoundingBox().inflate(18),
                    entity -> entity.kind() == GuardianKind.DEW_CRANE && !entity.warnings().isEmpty()
                            && entity.progress(0) >= .25F);
            if (nearby.isEmpty()) return;
            warning = tick;
            System.out.println("SHADER_CRANE_WARNING " + nearby.getFirst().warnings());
        }
        switch (tick - warning) {
            case 2 -> {
                shot(mc, "crane-warning");
                swing(mc, BladeSwingStyle.DARK);
            }
            case 4, 5, 7, 8, 9 -> shot(mc, "crane-overlap-" + (tick - warning));
            case 6 -> shot(mc, "crane-and-blade");
            default -> roles(mc, tick - warning);
        }
    }
}
