package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.landmark.LandmarkPiece;
import com.abyssredemption.absmod.landmark.LandmarkSearch;
import com.abyssredemption.absmod.registry.ModItems;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;

final class TrailChecks {
    private static final long BASE = 0x56D0715C11000034L;
    private static final String ROOT = "absmod:landmark_trail";
    private static final boolean HARMONY = Boolean.getBoolean("absmod.harmonyTest");
    private static final boolean EXPEDITIONS = Boolean.getBoolean("absmod.expeditionTest");
    private int time;
    private BlockPos entrance;
    private dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen quests;

    private static void check(boolean value, String why) {
        if (!value) throw new IllegalStateException("Trail: " + why);
    }

    private static void runCase(ServerPlayer p, String name) {
        try {
            Class.forName("com.abyssredemption.absmod.neoforge." + name)
                    .getMethod("run", ServerPlayer.class).invoke(null, p);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Missing or failed " + name, e);
        }
    }

    private static void open(ServerPlayer p, boolean map) {
        p.setItemInHand(InteractionHand.MAIN_HAND, ModItems.FIELD_GUIDE.get().getDefaultInstance());
        p.setItemInHand(InteractionHand.OFF_HAND, (map ? Items.MAP : Items.COMPASS).getDefaultInstance());
        p.inventoryMenu.broadcastChanges();
        p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    private static void click(Minecraft mc, String value) {
        check(mc.screen instanceof BookViewScreen, "expected open guide for " + value + ", got " + mc.screen);
        var book = (BookViewScreen) mc.screen;
        int left = (book.width - 192) / 2 + 36;
        for (int y = 35; y < 160; y += 9) {
            for (int x = left; x < left + 114; x += 2) {
                var style = book.getClickedComponentStyleAt(x, y);
                if (style != null && style.getClickEvent() != null
                        && value.equals(style.getClickEvent().getValue())) {
                    boolean intercepted = net.neoforged.neoforge.client.ClientHooks.onScreenMouseClickedPre(book, x, y, 0);
                    if (value.startsWith("/")) check(intercepted, "guide button did not use packet");
                    check(intercepted || book.mouseClicked(x, y, 0), "cannot click " + value);
                    return;
                }
            }
        }
        throw new IllegalStateException("Link missing " + value);
    }

    private static net.minecraft.nbt.CompoundTag saved(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(ROOT);
    }

    private static void place(ServerPlayer p, BlockPos at) {
        p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY(), at.getZ() + .5, 90.0F, -3F);
    }

    private void verify(ServerPlayer p, int t, BlockPos mill) {
        var level = p.serverLevel();
        if (t == 1) {
            var type = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE)
                    .getOrThrow(LandmarkSearch.key(Landmark.BROOK_WHEEL));
            var start = level.getChunkAt(mill).getStartForStructure(type);
            entrance = ((LandmarkPiece)start.getPieces().getFirst()).entrance(Landmark.BROOK_WHEEL);
            level.setDayTime(2500);
            level.setWeatherParameters(6000, 0, false, false);
            p.setGameMode(GameType.SURVIVAL);
            level.getChunkAt(entrance.east(39));
            var top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    entrance.east(39));
            check(top.getY() > level.getMinBuildHeight(), "approach height");
            place(p, top);
            var source = p.createCommandSourceStack().withPermission(0);
            var dispatcher = p.server.getCommands().getDispatcher();
            try {
                check(dispatcher.execute("absmod-trail brook_wheel", source) == 0, "bare hand accepted");
                check(dispatcher.execute("absmod-trail stop", source) == 1, "stop without OP");
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        } else if (t == 38) {
            open(p, false);
        } else if (t == 100) {
            check(saved(p).contains("Entrance"), "no entrance after GUI click");
            check(BlockPos.of(saved(p).getLong("Entrance")).equals(entrance), "expected surveyed mill " + entrance);
            place(p, entrance);
        } else if (t == 127) {
            check(!saved(p).contains("Entrance"), "arrival failed");
            check(saved(p).getLongArray("brook_wheel").length == 1, "arrival history");
            var file = ServerQuestFile.INSTANCE;
            var team = file.getTeamData(p).orElseThrow();
            for (int i = 0; i < 2; i++) check(team.isCompleted(file.getQuest(BASE + i)), "trail quest " + i);
            System.out.println("TRAIL_UI_PASS hands=1 stop=1 click=1 entrance=" + entrance + " ftb=2");
            open(p, false);
        } else if (t == 195) {
            check(saved(p).contains("Entrance") && saved(p).getLong("Entrance") != entrance.asLong(), "repeat");
            check(saved(p).getLongArray("brook_wheel").length == 2, "reroll history");
            open(p, false);
        } else if (t == 218) {
            check(!saved(p).contains("Entrance"), "stop failed");
            System.out.println("TRAIL_REROLL_PASS");
            if (Boolean.getBoolean("absmod.pressureTest")) runCase(p, "PressureVerification");
            if (HARMONY) runCase(p, "enchantment.HarmonyVerification");
            if (EXPEDITIONS) runCase(p, "expedition.ExpeditionVerification");
        } else if (t == 244) {
            var file = ServerQuestFile.INSTANCE;
            var team = file.getTeamData(p).orElseThrow();
            int available = 0;
            if (HARMONY) for (int i = 2; i < 6; i++) {
                check(team.isCompleted(file.getQuest(BASE + i)), "harmony quest " + i);
            }
            for (var target : Expedition.values()) {
                var quest = file.getQuest(BASE + 6 + target.ordinal());
                check(quest != null && quest.isOptional(), "optional " + target);
                if (target.available()) available++;
                if (EXPEDITIONS) {
                    check(team.isCompleted(quest) == target.available(), "expedition quest " + target);
                    check(target.completed(p) == target.available(), "personal " + target);
                }
            }
            System.out.println("TRAIL_EXTRAS_PASS harmony=" + HARMONY + " optional=10 available=" + available);
            open(p, true);
        }
    }

    void tick(Minecraft mc, BlockPos mill) {
        int t = ++time;
        if (t == 1) mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN);
        var server = mc.getSingleplayerServer();
        if (t == 1 || t == 38 || t == 100 || t == 127 || t == 195 || t == 218 || t == 244)
            server.submit(() -> verify(server.getPlayerList().getPlayers().getFirst(), t, mill)).join();
        if (t == 50 || t == 137) click(mc, "3");
        if (t == 58) LandmarkClient.photo(mc, "track-book");
        if (t == 63 || t == 145) click(mc, "/absmod-trail brook_wheel");
        if (t == 94) LandmarkClient.photo(mc, "track-compass");
        if (t == 122) LandmarkClient.photo(mc, "track-arrival");
        if (t == 207) click(mc, "/absmod-trail stop");
        if (t == 253) LandmarkClient.photo(mc, "expedition-index");
        if (t == 258) click(mc, "2");
        if (t == 267) LandmarkClient.photo(mc, "expedition-page");
        if (t == 274) mc.screen.onClose();
        if (t == 281) quests = ClientQuestFile.openGui();
        if (t == 285) {
            var chapter = ClientQuestFile.getInstance().getChapter(0x1C4E810187B7DDC2L);
            check(chapter.getQuests().size() == 191, "chapter size");
            // FTB may load every row while discarding links to IDs outside the signed range.
            long links = chapter.getQuests().stream().flatMap(row -> row.streamDependencies()).count();
            check(links == 158, "loaded FTB dependency count " + links);
            for (var row : chapter.getQuests()) {
                check(!row.getTitle().getString().isBlank() &&
                        row.getDescription().stream().anyMatch(line -> !line.getString().isBlank()),
                        "missing FTB text " + row.getCodeString());
            }
            System.out.println("TRAIL_FTB_PASS titles=191 descriptions=191 dependencies=" + links);
            quests.selectChapter(chapter);
        }
        if (t == 289) quests.addZoom((16 - quests.getZoom()) / 4.0);
        if (t == 293) quests.questPanel.scrollTo(8, 75);
        if (t == 303) LandmarkClient.photo(mc, "trails-ftb");
        if (t == 309) quests.viewQuest(ClientQuestFile.getInstance().getQuest(BASE + 6));
        if (t == 322) LandmarkClient.photo(mc, "expedition-ftb");
        if (t == 330) {
            System.out.println("TRAIL_CLIENT_PASS FTB=191");
            mc.stop();
        }
    }
}
