package test.local.absfield;

import java.nio.file.Files;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Reopen a private copy of a completed survival hunt. Never create a replacement world or player. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class FirstCampField {
    private final String world = System.getProperty("absmod.firstCamp.world", "");
    private final UUID owner = UUID.fromString(System.getProperty("absmod.firstCamp.player"));
    private final long seed = Long.parseLong(System.getProperty("absmod.firstCamp.seed"));
    private final BlockPos camp = new BlockPos(Integer.getInteger("absmod.firstCamp.x"),
            Integer.getInteger("absmod.firstCamp.y"), Integer.getInteger("absmod.firstCamp.z"));
    private boolean opened, confirmed, closed;
    private ForageRoute route;
    private int ending;

    public FirstCampField() {
        if (!world.matches("absmod-supply-[0-9]{13}")) throw new IllegalStateException("Not a supply world");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        if (closed) return;
        var mc = Minecraft.getInstance();
        try {
            if (!opened && mc.screen instanceof TitleScreen) {
                var base = mc.gameDirectory.toPath().toRealPath();
                var copy = base.resolve("saves").resolve(world);
                if (!base.getParent().endsWith("season46/first-camp/forge18/forage")
                        || !base.getFileName().toString().matches("[0-9]{13}")
                        || !Files.isRegularFile(base.resolve("origin.json")) || !copy.toRealPath().equals(copy)
                        || !Files.isRegularFile(copy.resolve("playerdata").resolve(owner + ".dat")))
                    throw new IllegalStateException("An isolated copy with the expected owner is required");
                opened = true;
                mc.options.pauseOnLostFocus = false;
                mc.getWindow().setWindowed(1320, 816);
                mc.createWorldOpenFlows().openWorld(world, () -> { throw new IllegalStateException("Open failed"); });
                return;
            }
            if (opened && !confirmed && mc.screen instanceof BackupConfirmScreen prompt) {
                String text = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                var button = prompt.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> text.equals(b.getMessage().getString())).findFirst().orElseThrow();
                confirmed = true;
                button.onPress();
                return;
            }
            var server = mc.getSingleplayerServer();
            if (!opened || server == null || mc.player == null || mc.level == null || mc.player.tickCount < 40) return;
            if (server.isPublished() || server.getPlayerCount() != 1 || !owner.equals(mc.player.getUUID())
                    || !world.equals(server.getWorldData().getLevelName())) throw new IllegalStateException("Unexpected session");
            if (route == null && mc.screen != null) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (ending > 0) {
                if (!mc.player.isAlive()) throw new IllegalStateException("Died while waiting for final quest updates");
                if (--ending == 0) {
                    closed = true;
                    System.out.println("FIELD_PASS forage seed=" + seed + " player=" + owner);
                    mc.stop();
                }
                return;
            }
            String photo = server.submit(() -> {
                if (route == null) {
                    var p = server.getPlayerList().getPlayer(owner);
                    if (p == null || p.serverLevel().getSeed() != seed) throw new IllegalStateException("Unexpected seed");
                    route = new ForageRoute(p, camp);
                }
                return route.tick();
            }).join();
            if ("end".equals(photo)) ending = 45;
            else if (photo != null) Screenshot.grab(mc.gameDirectory, photo + ".png", mc.getMainRenderTarget(), ignored -> {});
        } catch (Throwable problem) {
            closed = true;
            System.out.println("FIELD_FAIL forage " + problem);
            problem.printStackTrace();
            mc.stop();
        }
    }
}
