package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.neoforge.arsenal.PetalGuns;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.client.input.AimKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Two isolated clients with separate TaCZ operators. Connect only to a loopback fixture. */
@Mod(value = "absmod", dist = Dist.CLIENT)
public final class ArsenalPeerClient {
    private int wait, age, court;
    private boolean photograph;
    private boolean rejoined;

    public ArsenalPeerClient() {
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void capture(Minecraft mc, String label) {
        Screenshot.grab(mc.gameDirectory, "peer-" + label + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof DisconnectedScreen) {
            var reason = mc.screen.getNarrationMessage().getString();
            if (!rejoined && reason.contains("PETAL_REJOIN")) {
                rejoined = true;
                mc.options.hideGui = false;
                wait = 0;
                mc.setScreen(new TitleScreen());
                System.out.println("PETAL_REJOIN_REQUEST");
                return;
            }
            System.out.println("PETAL_DISCONNECT " + reason);
            mc.stop();
            return;
        }
        if (mc.screen instanceof TitleScreen && ++wait == 30) {
            mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(3);
            var address = "127.0.0.1:25589";
            ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                    new ServerData("Arsenal test", address, ServerData.Type.OTHER), false, null);
        }
        if (mc.player == null || mc.level == null) return;
        mc.getToasts().clear();
        mc.gui.getChat().clearMessages(false);
        boolean owner = mc.player.getGameProfile().getName().equals("PetalOwner");
        if (mc.level.dimension() == CherryArena.DIMENSION && owner && ++court == 40) {
            var op = IClientPlayerGunOperator.fromLocalPlayer(mc.player);
            System.out.println("PETAL_COURT_INPUT " + op.shoot());
            return;
        }
        Player shooter = mc.level.players().stream()
                .filter(p -> p.getGameProfile().getName().equals("PetalOwner")).findFirst().orElse(null);
        if (shooter != null && !owner && !photograph
                && mc.player.getMainHandItem().is(net.minecraft.core.registries.BuiltInRegistries.ITEM
                .get(Petalweaver.id("dark_blossom_staff_stage_8")))) {
            var harts = mc.level.getEntitiesOfClass(com.abyssredemption.absmod.boss.MoonveilHart.class,
                    mc.player.getBoundingBox().inflate(24), hart -> hart.isAlive() && hart.awakened());
            if (!harts.isEmpty()) {
                mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                        harts.getFirst().position().add(0, 1.6, 0));
                if (harts.getFirst().stanceTicks() > 7) {
                    capture(mc, "moonveil");
                    photograph = true;
                }
            }
        }
        if (shooter == null || !Petalweaver.owns(PetalGuns.source(shooter.getMainHandItem()))) return;
        age++;
        if (!owner) {
            mc.options.hideGui = true;
            if (age == 34 || age == 78 || age == 105 || age == 146) capture(mc, "observer-" + age);
            return;
        }
        var op = IClientPlayerGunOperator.fromLocalPlayer(mc.player);
        if (age == 42 || age == 96) {
            AimKey.setControllerAimDown(age == 42);
            op.aim(age == 42);
        }
        if (age == 58) capture(mc, "aim");
        if (age >= 65 && age <= 90) {
            mc.player.setYRot(0);
            mc.player.setXRot(4);
            var result = op.shoot();
            if (result.name().equals("SUCCESS")) System.out.println("PETAL_PEER_INPUT " + age);
        }
        if (age == 100) op.reload();
        if (age == 111) capture(mc, "reload");
        if (age == 150) {
            var stack = mc.player.getMainHandItem();
            System.out.println("PETAL_PEER_AMMO " + IGun.getIGunOrNull(stack).getCurrentAmmoCount(stack));
        }
    }
}
