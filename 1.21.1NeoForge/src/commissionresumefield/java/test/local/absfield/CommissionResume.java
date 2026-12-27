package test.local.absfield;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Observe FTB recovery in a copy. Never use a menu, grant a quest, or submit an order. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class CommissionResume {
    private final String name = System.getProperty("absmod.resumeBoard", "");
    private boolean opened, confirmed, done;
    private volatile int observed;
    private int previous = -1;

    public CommissionResume() {
        if (!name.matches("absmod-commission-[0-9]{13}")) throw new IllegalArgumentException("Unknown source");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::observe);
    }

    private void observe(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount > 90) return;
        var file = ServerQuestFile.INSTANCE;
        if (file == null) return;
        var team = file.getTeamData(player).orElse(null);
        if (team == null) return;
        int bits = 0;
        for (int i = 0; i < 6; ++i) {
            if (team.isCompleted(file.getQuest(0x56D0715C11000058L + i))) bits |= 1 << i;
        }
        if (bits != previous) {
            System.out.println("BOARD_RECOVERY tick=" + player.tickCount + " ftb=" + bits);
            previous = bits;
        }
        observed = bits;
    }

    private static void verify(ServerPlayer p) {
        var ledger = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("absmod_commissions");
        for (String key : new String[]{"hunt", "kitchen", "workshop"}) {
            if (ledger.getInt(key) != 1) throw new AssertionError("Duplicate or missing order " + key);
        }
        var crystal = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", "cherry_crystal")).orElseThrow();
        if (p.getInventory().countItem(crystal) != 1) throw new AssertionError("Unexpected reward");
        p.server.saveEverything(true, true, true);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            var root = mc.gameDirectory.toPath().toRealPath();
            var save = root.resolve("saves").resolve(name);
            if (!opened && mc.screen instanceof TitleScreen) {
                if (!root.getParent().endsWith("season36/commissionresume") || !save.toRealPath().equals(save)
                        || !Files.isRegularFile(root.resolve("source.json"))) throw new AssertionError("Unknown world");
                opened = true;
                mc.options.pauseOnLostFocus = false;
                mc.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("Cannot open copy"); });
                return;
            }
            if (opened && !confirmed && mc.screen instanceof BackupConfirmScreen screen) {
                confirmed = true;
                var label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> label.equals(b.getMessage().getString())).findFirst().orElseThrow().onPress();
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.player == null || mc.player.tickCount < 65) return;
            if (game.isPublished() || game.getPlayerCount() != 1 || !save.equals(game.getWorldPath(LevelResource.ROOT).toRealPath())
                    || observed != 31) throw new AssertionError("FTB recovery failed " + observed);
            var id = mc.player.getUUID();
            game.submit(() -> verify(game.getPlayerList().getPlayer(id))).join();
            System.out.println("BOARD_RECOVERED ftb=31 orders=3 crystals=1");
            done = true;
            mc.stop();
        } catch (Throwable error) {
            done = true;
            error.printStackTrace();
            System.out.println("BOARD_RECOVERY_FAIL " + error);
            mc.stop();
        }
    }
}
