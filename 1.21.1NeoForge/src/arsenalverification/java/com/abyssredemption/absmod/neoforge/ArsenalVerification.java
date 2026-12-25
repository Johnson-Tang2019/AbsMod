package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.neoforge.arsenal.ArsenalChecks;
import com.abyssredemption.absmod.neoforge.arsenal.ArsenalTrials;
import com.abyssredemption.absmod.network.AttackIntentPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.*;
import com.tacz.guns.api.item.gun.FireMode;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value="absmod", dist=Dist.CLIENT)
public final class ArsenalVerification {
    private final String world = System.getProperty("absmod.arsenalWorld");
    private final ArsenalTrials trials = new ArsenalTrials();
    private boolean opened;
    private int age;
    private int ticks;
    private java.util.concurrent.CompletableFuture<Void> resources;
    private int afterReload;
    private static net.minecraft.world.entity.monster.Husk dummy;

    public ArsenalVerification() {
        check(world.matches("absmod-arsenal-[0-9]+"), "disposable world required");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("Arsenal: " + label);
    }

    private static ResourceLocation id(String key) {
        return ResourceLocation.fromNamespaceAndPath("absmod", key);
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!opened && mc.screen instanceof TitleScreen) {
            opened = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.hideGui = false;
            mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF);
            mc.getWindow().setWindowed(1120,730);
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("Missing copy"); });
        }
        if (opened && mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen warning
                && warning.getTitle().equals(net.minecraft.network.chat.Component.translatable("selectWorld.backupQuestion.experimental"))) {
            var proceed = net.minecraft.network.chat.Component.translatable("selectWorld.backupJoinSkipButton").getString();
            for (var widget : java.util.List.copyOf(warning.children())) {
                if (widget instanceof net.minecraft.client.gui.components.Button button
                        && button.getMessage().getString().equals(proceed)) {
                    button.onPress();
                    return;
                }
            }
        }
        check(++age < 2980, "timeout " + ticks + " " + mc.screen);
        var server = mc.getSingleplayerServer();
        if (!opened || mc.player == null || server == null || mc.level == null || mc.player.tickCount < 25) return;
        ticks++;
        mc.getToasts().clear();
        mc.gui.getChat().clearMessages(false);
        var p = server.getPlayerList().getPlayers().getFirst();
        var op = IClientPlayerGunOperator.fromLocalPlayer(mc.player);
        if (Boolean.getBoolean("absmod.arsenalReopen")) {
            if (ticks == 38) {
                server.submit(() -> {
                    ArsenalChecks.verifyGear(p);
                    ArsenalChecks.quests(p);
                    var dark = p.getInventory().getItem(1);
                    check(IGun.getIGunOrNull(dark).getCurrentAmmoCount(dark) == 37, "dark rounds on disk");
                }).join();
                verifyGuide(mc);
                System.out.println("PETAL_REOPEN_PASS");
                mc.stop();
            }
            return;
        }
        if (ticks == 1) {
            verifyGuide(mc);
            server.submit(() -> setUp(server.getPlayerList().getPlayers().getFirst())).join();
            check(TimelessAPI.getClientGunIndex(id("blossom_gun_stage_9")).isPresent(), "client gun index");
        }

        if (ticks >= 12 && ticks <= 166) film(mc, "range", ticks - 12);
        if (ticks == 28) {
            System.out.println("PETAL_ITEM " + mc.player.getMainHandItem().getHoverName().getString()
                    + " display " + TimelessAPI.getGunDisplay(mc.player.getMainHandItem()).isPresent());
            photo(mc, "hold");
        }
        if (ticks == 31) { com.tacz.guns.client.input.AimKey.setControllerAimDown(true); op.aim(true); }
        if (ticks == 40) {
            var stack = mc.player.getMainHandItem();
            var gun = IGun.getIGunOrNull(stack);
            System.out.println("PETAL_AIM " + gun.getAimingZoom(stack) + " " + gun.getAttachmentId(stack,com.tacz.guns.api.item.attachment.AttachmentType.SCOPE));
            photo(mc, "aim");
        }
        if (ticks == 42) System.out.println("PETAL_SWITCH " + com.tacz.guns.client.input.ZoomKey.onZoomPress());
        if (ticks == 48) {
            var stack = mc.player.getMainHandItem();
            System.out.println("PETAL_ZOOM " + IGun.getIGunOrNull(stack).getAimingZoom(stack));
            var eye = TimelessAPI.getClientAttachmentIndex(id("snowfall")).orElseThrow().getAttachmentModel();
            System.out.println("PETAL_OPTICS " + eye.isScope() + " " + eye.isSight() + " " + eye.getNode("absmod_opal_loft").children.size() + " " + op.getClientAimingProgress(1f));
            photo(mc, "zoom");
        }
        if (ticks == 49) { com.tacz.guns.client.input.AimKey.setControllerAimDown(false); op.aim(false); }
        if (ticks == 59) op.inspect();
        if (ticks == 75) photo(mc, "inspect");
        if (ticks == 82 || ticks == 91 || ticks == 98) photo(mc, "roll" + ticks);
        if (ticks >= 113 && ticks <= 128) {
            mc.player.setYRot(0);
            mc.player.setXRot(4);
            var result = op.shoot();
            if (result.name().equals("SUCCESS")) System.out.println("PETAL_FIRE " + ticks + " " + result);
        }
        if (ticks >= 117 && ticks <= 122) photo(mc, "shoot"+ticks);
        if (ticks == 134) op.reload();
        if (ticks == 144) photo(mc, "reload");
        if (ticks == 149) photo(mc, "reload2");
        if (ticks == 139 || ticks == 142 || ticks == 147 || ticks == 151) photo(mc, "slide" + ticks);
        if (ticks == 166) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        if (ticks == 181) photo(mc,"front");
        if (ticks == 185) {
            mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            server.submit(() -> {
                System.out.println("PETAL_DAMAGE " + (dummy.getMaxHealth() - dummy.getHealth()) + " gun " + p.getMainHandItem().getComponents());
                dummy.discard();
                ArsenalChecks.prepare(p);
                var pos = new BlockPos(0,215,3);
                var stack = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse("tacz:gun_smith_table")).getDefaultInstance();
                var block = ((net.minecraft.world.item.BlockItem) stack.getItem()).getBlock();
                var state = block.defaultBlockState();
                p.serverLevel().setBlockAndUpdate(pos, state);
                block.setPlacedBy(p.serverLevel(), pos, state, p, stack);
                var table = (com.tacz.guns.block.entity.GunSmithTableBlockEntity)p.serverLevel().getBlockEntity(pos);
                table.setId(ResourceLocation.parse("tacz:gun_smith_table"));
                System.out.println("PETAL_TABLE " + block + " " + table.getId());
            }).join();
            mc.player.getInventory().selected = 7;
        }
        if (ticks == 195) {
            var pos = new BlockPos(0,215,3);
            System.out.println("PETAL_OPEN " + mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(pos.getCenter(), net.minecraft.core.Direction.NORTH, pos, false)));
        }
        if (ticks == 205) {
            System.out.println("PETAL_SCREEN " + mc.screen);
            photo(mc, "bench");
        }
        if (ticks == 207) server.submit(() -> ArsenalChecks.craft(p)).join();
        if(ticks == 213) { if(mc.screen != null) NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.client.event.ScreenEvent.KeyPressed.Pre(mc.screen,80,0,0)); }
        if(ticks == 223) photo(mc,"panel");
        if (ticks == 224) click(mc, 147, 192);
        if (ticks == 238) server.submit(() -> ArsenalChecks.checkPanel(p)).join();
        if (ticks == 243) click(mc, 275, 41);
        if (ticks == 246) click(mc, 54, 192);
        if (ticks == 250) photo(mc, "convert");
        if (ticks == 252) click(mc, 150, 192);
        if (ticks == 267) server.submit(() -> ArsenalChecks.stages(p)).join();
        if (ticks == 273) {
            if (mc.screen != null) mc.screen.onClose();
            mc.player.closeContainer();
        }
        int trial = ticks - 290;
        if (trial >= 0) server.submit(() -> trials.tick(p, trial)).join();
        // Keep press and release apart across slower shader frames and integrated-server scheduling.
        if (trial == 165 || trial == 283) {
            mc.player.setYRot(0);
            mc.player.setXRot(4);
        }
        if (trial == 169 || trial == 173 || trial == 287 || trial == 291) {
            PacketDistributor.sendToServer(new AttackIntentPayload(trial < 200 ? 2 : 3, trial,
                    trial == 169 || trial == 287, mc.player.getInventory().selected, mc.level.dimension().location()));
        }
        if (trial == 411) mc.player.getInventory().selected = 1;
        if (trial == 424) op.reload();
        if (trial == 440) photo(mc, "empty-reload");
        if (trial == 471) {
            mc.player.setYRot(0);
            mc.player.setXRot(4);
            System.out.println("PETAL_RELAY_FIRE " + op.shoot());
        }
        if (trial == 494) {
            server.submit(() -> ArsenalChecks.quests(p)).join();
            resources = mc.reloadResourcePacks();
        }
        if (resources == null || !resources.isDone() || mc.getOverlay() != null) return;
        resources.join();
        ++afterReload;
        if (afterReload == 6) photo(mc, "recovery");
        if (afterReload == 18) {
            for (var key : com.abyssredemption.absmod.item.Petalweaver.all()) {
                var model = TimelessAPI.getClientGunIndex(key).orElseThrow().getDefaultDisplay().getGunModel();
                check(model.getNode("absmod_pearl_loft").children.size() == 2, "stale or duplicate mesh " + key);
            }
            check(TimelessAPI.getGunDisplay(mc.player.getMainHandItem()).orElseThrow()
                    .getAnimationStateMachine().isInitialized(), "held animation not restored after reload");
            System.out.println("PETAL_RELOAD_PASS 17");
            photo(mc,"after-reload");
        }
        if (afterReload == 26) op.inspect();
        if (afterReload >= 15 && afterReload < 150) film(mc, "inspect", afterReload - 15);
        if (afterReload == 43) photo(mc, "moonlight");
        if (afterReload == 80) mc.player.getInventory().selected = 0;
        if (afterReload == 107) op.inspect();
        if (afterReload == 124) photo(mc, "daydream");
        if (afterReload == 164) {
            server.submit(() -> {
                ArsenalChecks.verifyGear(p);
                ArsenalChecks.quests(p);
            }).join();
            System.out.println("PETAL_DONE");
            mc.stop();
        }
    }

    private static void checkChallenges(Minecraft mc) {
        var context = net.minecraft.world.item.Item.TooltipContext.of(mc.level);
        var flags = net.minecraft.world.item.TooltipFlag.NORMAL;
        int weapons = 0;
        for (var route : com.abyssredemption.absmod.item.BladeRoute.values()) {
            for (int rank = 1; route.accepts(rank); ++rank) {
                var stage = new com.abyssredemption.absmod.item.BlossomWeaponStage(route, rank);
                var hint = com.abyssredemption.absmod.boss.GuardianJournal.challenge(rank).getString();
                var blade = com.abyssredemption.absmod.item.BladeStage.of(route, rank).itemId();
                for (String name : new String[]{blade, stage.itemId("bow"), stage.itemId("staff"), stage.itemId("gun")}) {
                    var key = id(name);
                    var stack = name.equals(stage.itemId("gun"))
                            ? GunItemBuilder.create().setCount(1).setId(key).setFireMode(FireMode.AUTO)
                                    .putAllVirtualAttachment(com.tacz.guns.util.DefaultGunAttachments.defaults(key))
                                    .build(mc.level.registryAccess())
                            : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(key)
                                    .orElseThrow().getDefaultInstance();
                    var lines = stack.getTooltipLines(context, mc.player, flags);
                    long count = lines.stream().filter(line -> line.getString().equals(hint)).count();
                    check(count == (stage.dark() ? 0 : 1), "guardian tier on " + key + " count=" + count);
                    ++weapons;
                }
            }
        }
        System.out.println("PETAL_HINTS weapons=" + weapons);
    }

    private static void verifyGuide(Minecraft mc) {
        checkChallenges(mc);
        for (int i : new int[]{62,63,64,65,66,89,90,91,92,93,94,95,96,97,98,99,100}) {
            var key = "guide.absmod.page." + i;
            var page = net.minecraft.network.chat.Component.translatable(key);
            int lines = mc.font.split(page, 114).size();
            System.out.println("PETAL_PAGE " + i + " lines=" + lines);
            check(!page.getString().equals(key) && lines <= 14, "missing or clipped guide page " + i);
        }
    }

    private static void click(Minecraft mc, int x, int y) {
        var s = mc.screen;
        check(s != null && s.mouseClicked((s.width - 296) / 2 + x, (s.height - 211) / 2 + y, 0),
                "click " + x + ", " + y + " on " + s);
    }

    private static void film(Minecraft mc, String take, int frame) {
        if (!Boolean.getBoolean("absmod.arsenalFilm")) return;
        var directory = new java.io.File(mc.gameDirectory, "arsenal-film/" + take);
        directory.mkdirs();
        Screenshot.grab(directory, "%04d.png".formatted(frame), mc.getMainRenderTarget(), ignored -> {});
    }

    private void photo(Minecraft mc, String key) {
        mc.getToasts().clear();
        Screenshot.grab(mc.gameDirectory,"arsenal-"+key+".png",mc.getMainRenderTarget(),ignored->{});
    }

    private static void setUp(ServerPlayer player) {
        var level = player.server.overworld();
        level.setDayTime(5200);
        level.setWeatherParameters(6000,0,false,false);
        player.setGameMode(GameType.SURVIVAL);
        player.setHealth(player.getMaxHealth());
        ArsenalGarden.build(level);
        player.teleportTo(level, .5, 215, .5, Set.of(), 0, 4);
        dummy = ArsenalTrials.target(player, .5, 9.5);
        player.getInventory().clearContent();
        var key = id("blossom_gun_stage_9");
        System.out.println("PETAL_RECIPE " + level.getRecipeManager().byKey(id("arsenal/blossom_gun")).isPresent());
        check(TimelessAPI.getCommonGunIndex(key).isPresent(), "common gun index");
        var gun = GunItemBuilder.create().setCount(1).setId(key).putAllVirtualAttachment(com.tacz.guns.util.DefaultGunAttachments.defaults(key)).setFireMode(FireMode.AUTO).setAmmoCount(40).build(level.registryAccess());
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        player.getInventory().add(AmmoItemBuilder.create().setId(id("petal_charge")).setCount(64).build());
    }
}
