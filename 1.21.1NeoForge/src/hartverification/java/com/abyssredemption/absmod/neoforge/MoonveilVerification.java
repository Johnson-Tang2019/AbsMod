package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.boss.MoonveilHart;
import com.abyssredemption.absmod.network.AttackIntentPayload;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Opt-in integrated-client encounter. Never open a named user save or a network server. */
@Mod(value = "absmod", dist = Dist.CLIENT)
public final class MoonveilVerification {
    private final String world = System.getProperty("absmod.hartWorld", "");
    private final MoonveilTrial trial = new MoonveilTrial();
    private final Set<String> photos = new HashSet<>();
    private final boolean filming = Boolean.getBoolean("absmod.hartFilm");
    private int firstFrame;
    private int lastFrame = Integer.MAX_VALUE;
    private int filmFrames;
    private boolean opened;
    private boolean started;
    private boolean cutting;
    private boolean drawing;
    private int age;
    private int ready;
    private long epoch = 10;
    private long sequence;

    public MoonveilVerification() {
        check(world.matches("absmod-hart-[0-9]+"), "disposable world required");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(trial::recordDamage);
    }

    static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError("Moonveil: " + detail);
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!opened && mc.screen instanceof TitleScreen) {
            opened = true;
            check("zh_cn".equals(mc.getLanguageManager().getSelected()), "use the Simplified Chinese test profile");
            mc.options.pauseOnLostFocus = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(57);
            mc.options.particles().set(net.minecraft.client.ParticleStatus.ALL);
            mc.options.gamma().set(1.0);
            mc.getWindow().setWindowed(1320, 820);
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("Missing disposable world"); });
        }
        check(++age < 3600, "timeout at " + mc.screen + ", photos=" + photos);
        var server = mc.getSingleplayerServer();
        if (!opened || mc.player == null || server == null || mc.level == null || mc.player.tickCount < 25) return;
        if (!started) {
            check(server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString()
                    .equals(world), "unexpected integrated world");
            check(!server.isPublished() && server.getPlayerList().getPlayerCount() == 1, "local solo run only");
            verifyGuide(mc);
            started = true;
            firstFrame = age + 10;
        }
        mc.getToasts().clear();
        mc.gui.getChat().clearMessages(false);
        mc.gui.setOverlayMessage(Component.empty(), false);
        var frame = server.submit(() -> trial.step(server.getPlayerList().getPlayers().getFirst())).join();
        mc.options.hideGui = frame.clean();
        if (filming) film(mc, frame);
        if (frame.finished()) {
            check(photos.containsAll(Set.of("portrait", "charge-warning", "ring-warning", "awaken",
                    "starfall", "reward", "blessing")), "missing in-game captures " + photos);
            if (filming) System.out.println("MOONVEIL_FILM frames=" + filmFrames + " fps=20");
            System.out.println("MOONVEIL_PASS world=" + world + " photos=" + photos);
            mc.stop();
            return;
        }
        if (cutting) {
            bladeIntent(mc, false);
            cutting = false;
        }
        boolean equipped = mc.player.getInventory().selected == frame.tool().ordinal();
        if (drawing) {
            // A warning can begin mid-draw. Keep holding through it, even when changing cameras.
            check(equipped && frame.tool() == MoonveilTrial.Tool.BOW, "switched weapon during draw");
            mc.options.keyUse.setDown(true);
        }
        if (!equipped) {
            mc.player.getInventory().selected = frame.tool().ordinal();
            ready = age + 3;
        }
        var target = mc.level.getEntity(frame.entity());
        if (target instanceof MoonveilHart hart && hart.isAlive()) {
            Vec3 aim = frame.clean() || frame.tool() == MoonveilTrial.Tool.GUN && !frame.attack()
                    ? hart.position().add(0, 1.85, 0) : hart.getBoundingBox().getCenter();
            Vec3 delta = aim.subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
            if (equipped && age >= ready && frame.attack()) attack(mc, frame);
        }
        if (frame.photo() != null && photos.add(frame.photo())) {
            Screenshot.grab(mc.gameDirectory, "moonveil-" + frame.photo() + ".png", mc.getMainRenderTarget(),
                    result -> System.out.println("MOONVEIL_SHOT " + result.getString()));
        }
    }

    private void film(Minecraft mc, MoonveilTrial.Frame frame) {
        if ("blessing".equals(frame.photo())) lastFrame = Math.min(lastFrame, age + 55);
        if (age < firstFrame || age > lastFrame) return;
        var directory = new File(mc.gameDirectory, "hart-film");
        if (filmFrames == 0) check(directory.isDirectory() || directory.mkdirs(), "cannot create capture folder");
        Screenshot.grab(directory, "%04d.png".formatted(filmFrames++), mc.getMainRenderTarget(), ignored -> {});
    }

    private void attack(Minecraft mc, MoonveilTrial.Frame frame) {
        switch (frame.tool()) {
            case BLADE -> {
                epoch++;
                bladeIntent(mc, true);
                cutting = true;
                ready = age + 10;
            }
            case GUN -> {
                var result = IClientPlayerGunOperator.fromLocalPlayer(mc.player).shoot();
                if (result.name().equals("SUCCESS")) {
                    System.out.println("MOONVEIL_FIRE " + result);
                    ready = age + 5;
                }
            }
            case BOW -> {
                if (!drawing) {
                    check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "draw bow");
                    mc.options.keyUse.setDown(true);
                    drawing = true;
                } else if (frame.fullDraw() && mc.player.getTicksUsingItem() >= 22) {
                    release(mc);
                }
            }
            case STAFF -> {
                if (mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction()) ready = age + 10;
            }
            default -> throw new AssertionError("Unexpected attacking hand " + frame.tool());
        }
    }

    private void release(Minecraft mc) {
        mc.options.keyUse.setDown(false);
        mc.gameMode.releaseUsingItem(mc.player);
        drawing = false;
        ready = age + 9;
    }

    private void bladeIntent(Minecraft mc, boolean held) {
        PacketDistributor.sendToServer(new AttackIntentPayload(epoch, ++sequence, held,
                mc.player.getInventory().selected, mc.level.dimension().location()));
    }

    private static void verifyGuide(Minecraft mc) {
        for (int i = 96; i <= 99; ++i) {
            var key = "guide.absmod.page." + i;
            var page = Component.translatable(key);
            int lines = mc.font.split(page, 114).size();
            check(!page.getString().equals(key) && lines <= 14, "missing or clipped guide page " + i);
            System.out.println("MOONVEIL_PAGE " + i + " lines=" + lines);
        }
    }
}
