package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.landmark.LandmarkJournal;
import com.abyssredemption.absmod.registry.ModItems;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Runs only against a disposable copy of the normal world recorded by LandmarkVerification. */
@Mod(value = "absmod", dist = Dist.CLIENT)
public final class LandmarkClient {
    private static final long BASE = 0x56D0715C11000026L;
    private final String world = System.getProperty("absmod.landmarkWorld", "");
    private final TrailChecks trails = Boolean.getBoolean("absmod.trailTest") ? new TrailChecks() : null;
    private List<String> lines;
    private int time, step, site, xp;
    private dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen quests;

    public LandmarkClient() {
        check(world.matches("absmod-landmarks-[0-9]+"), "disposable survey only");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new IllegalStateException("Landmark client: " + message);
    }

    private static BlockPos parse(String field) {
        var parts = field.split(", ");
        return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }

    private void teleport(ServerPlayer p, Vec3 position, Vec3 look) {
        var delta = look.subtract(position.add(0, p.getEyeHeight(), 0));
        p.teleportTo(p.serverLevel(), position.x, position.y, position.z,
                (float) Math.toDegrees(Math.atan2(-delta.x, delta.z)),
                (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
    }

    private void visit(ServerPlayer p, int t) {
        var fields = lines.get(site).split("\t");
        var center = parse(fields[1]);
        var chest = parse(fields[3]);
        if (t == 1 || t == 47) {
            var rotation = Rotation.valueOf(fields[2]);
            p.setGameMode(GameType.SPECTATOR);
            p.serverLevel().setDayTime(2600);
            p.serverLevel().setWeatherParameters(6000, 0, false, false);
            var relative = switch (site) {
                case 0 -> new BlockPos(3, 10, 14);
                case 1 -> new BlockPos(-15, 10, 23);
                case 2 -> new BlockPos(-16, 15, 25);
                case 3 -> new BlockPos(12, 12, 29);
                case 4 -> new BlockPos(12, 18, 24);
                default -> new BlockPos(7, 16, 19);
            };
            if (t == 47) {
                relative = switch (site) {
                    case 0 -> new BlockPos(-5, 19, 17);
                    case 5 -> new BlockPos(-10, 22, 18);
                    default -> new BlockPos(-relative.getX(), relative.getY() + 6, relative.getZ() - 3);
                };
            }
            teleport(p, center.getCenter().add(Vec3.atLowerCornerOf(relative.rotate(rotation))),
                    center.getCenter().add(0, site == 4 ? 2 : 5, 0));
            System.out.println("LANDMARK_CAMERA " + fields[0] + " " + center);
        }
        if (t == 84) {
            var facing = p.level().getBlockState(chest).getValue(ChestBlock.FACING);
            p.setGameMode(GameType.CREATIVE);
            var at = chest.relative(facing);
            teleport(p, Vec3.atBottomCenterOf(at), chest.getCenter());
        }
        if (t == 118) {
            var file = ServerQuestFile.INSTANCE;
            check(file.getTeamData(p).orElseThrow().isCompleted(file.getQuest(BASE + site + 1)),
                    "missing arrival: " + fields[0]);
            p.gameMode.useItemOn(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(chest.getCenter().add(0, .5, 0), Direction.UP, chest, false));
        }
    }

    private void collect(ServerPlayer p, int t) {
        if (t == 1) {
            check(p.totalExperience == 0, "fresh survey only");
            xp = p.totalExperience;
            p.setItemInHand(InteractionHand.MAIN_HAND, ModItems.FIELD_GUIDE.get().getDefaultInstance());
            p.setItemInHand(InteractionHand.OFF_HAND, Items.COMPASS.getDefaultInstance());
        }
        if (t >= 5 && t <= 30 && t % 5 == 0) {
            var name = Landmark.values()[t / 5 - 1].keepsake();
            var token = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("absmod", name));
            check(token != Items.AIR, name);
            if (t > 5) p.getInventory().setItem(t / 5 - 1, net.minecraft.world.item.ItemStack.EMPTY);
            p.getInventory().setItem(t / 5, token.getDefaultInstance());
            p.inventoryMenu.broadcastChanges();
        }
        if (t == 55) {
            var file = ServerQuestFile.INSTANCE;
            var team = file.getTeamData(p).orElseThrow();
            for (int i = 1; i <= 13; i++) check(team.isCompleted(file.getQuest(BASE + i)), "quest " + i);
            check(p.totalExperience - xp == 250, "XP " + p.totalExperience);
            check(LandmarkJournal.pages(p).getFirst().raw().getString().chars().filter(c -> c == '+').count() == 12,
                    "progress marks");
            System.out.println("LANDMARK_PROGRESS 6 visits, 6 sequential supplied tokens, 13 quests, 250 XP");
            for (var entry : Landmark.values()) {
                var icon = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("absmod", entry.keepsake()));
                p.getInventory().setItem(entry.ordinal() + 1, icon.getDefaultInstance());
            }
            p.inventoryMenu.broadcastChanges();
            check(p.totalExperience - xp == 250, "repeat reward");
            p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        }
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (lines == null && mc.screen instanceof TitleScreen) {
            try {
                lines = Files.readAllLines(Path.of("saves", world, "landmarks.tsv"));
            } catch (java.io.IOException error) {
                throw new IllegalStateException(error);
            }
            check(lines.size() == 6 && "zh_cn".equals(mc.getLanguageManager().getSelected()), "test profile");
            mc.options.pauseOnLostFocus = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(58);
            mc.options.renderDistance().set(5);
            mc.options.gamma().set(1.0);
            mc.getWindow().setWindowed(1320, 820);
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("missing copy"); });
        }
        if (lines != null && mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen warning
                && warning.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))) {
            var proceed = Component.translatable("selectWorld.backupJoinSkipButton").getString();
            for (var widget : List.copyOf(warning.children())) {
                if (widget instanceof net.minecraft.client.gui.components.Button button
                        && button.getMessage().getString().equals(proceed)) {
                    button.onPress();
                    return;
                }
            }
        }
        check(++time < 5000, "timeout " + mc.screen);
        var server = mc.getSingleplayerServer();
        if (lines == null || mc.player == null || mc.level == null || server == null || mc.player.tickCount < 30) return;
        if (site == 0 && step == 0) {
            check(world.equals(server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString())
                    && !server.isPublished() && server.getPlayerList().getPlayerCount() == 1, "save guard");
            checkPages(mc);
        }
        mc.getToasts().clear();
        mc.gui.getChat().clearMessages(false);
        if (trails != null) {
            step++;
            trails.tick(mc, parse(lines.get(1).split("\t")[1]));
            return;
        }
        int t = ++step;
        if (site < 6) {
            // Keep a full loading interval before the first view of each distant site.
            if (step > 1 && step < 81) return;
            if (step >= 81) t -= 79;
            String name = Landmark.values()[site].getSerializedName();
            mc.options.hideGui = t < 115;
            if (t == 1 || t == 47 || t == 84 || t == 118) {
                int moment = t;
                server.submit(() -> visit(server.getPlayerList().getPlayers().getFirst(), moment)).join();
            }
            if (t == 45) photo(mc, name);
            if (t == 80) photo(mc, name + "-reverse");
            if (t == 112) photo(mc, name + "-inside");
            if (t == 131) {
                check(mc.screen instanceof ContainerScreen, "open chest " + name + " " + mc.screen);
                photo(mc, name + "-chest");
            }
            if (t == 136) mc.screen.onClose();
            if (t == 142) {
                step = 0;
                site++;
            }
            return;
        }
        if (t <= 55) server.submit(() -> collect(server.getPlayerList().getPlayers().getFirst(), step)).join();
        if (t == 66) {
            check(mc.screen instanceof BookViewScreen, "journal " + mc.screen);
            photo(mc, "journal");
        }
        if (t == 70) {
            var book = (BookViewScreen) mc.screen;
            check(book.mouseClicked((book.width - 192) / 2 + 59, 32 + 2 * 9 + 4, 0), "first link");
        }
        if (t == 79) photo(mc, "journal-page");
        if (t == 81) mc.screen.onClose();
        if (t == 89) quests = ClientQuestFile.openGui();
        if (t == 93) {
            var chapter = ClientQuestFile.getInstance().getChapter(0x1C4E810187B7DDC2L);
            check(chapter.getQuests().size() == 191, "chapter size");
            quests.selectChapter(chapter);
        }
        if (t == 96) quests.addZoom((16 - quests.getZoom()) / 4.0);
        if (t == 99) quests.questPanel.scrollTo(8, 65);
        if (t == 110) photo(mc, "quests");
        if (t == 114) quests.viewQuest(ClientQuestFile.getInstance().getQuest(BASE + 6));
        if (t == 126) photo(mc, "quest-page");
        if (t == 131) {
            System.out.println("LANDMARK_CLIENT_PASS sites=6 FTB=191");
            mc.stop();
        }
    }

    static void photo(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "landmark-" + name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static String english(Component text, com.google.gson.JsonObject translations) {
        var contents = text.getContents();
        String line;
        if (contents instanceof net.minecraft.network.chat.contents.TranslatableContents value) {
            var match = translations.get(value.getKey());
            check(match != null, "missing English translation " + value.getKey());
            line = match.getAsString();
        } else {
            line = text.plainCopy().getString();
        }
        var result = new StringBuilder(line);
        for (var sibling : text.getSiblings()) result.append(english(sibling, translations));
        return result.toString();
    }

    private static void checkEnglish(Minecraft mc) {
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("absmod", "lang/en_us.json");
        try (var reader = mc.getResourceManager().getResourceOrThrow(id).openAsReader()) {
            var translations = com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
            int i = 0;
            var overflows = new java.util.ArrayList<String>();
            var library = new java.util.ArrayList<>(LandmarkJournal.pages(mc.player));
            library.addAll(com.abyssredemption.absmod.expedition.ExpeditionJournal.pages(mc.player));
            for (var page : library) {
                String value = english(page.raw(), translations);
                int lines = mc.font.split(Component.literal(value), 114).size();
                if (lines > 14) overflows.add("journal-" + (i + 1) + "=" + lines);
                i++;
            }
            for (int page = 62; page <= 106; ++page) {
                if (page > 66 && page < 89) continue;
                String value = translations.get("guide.absmod.page." + page).getAsString();
                int lines = mc.font.split(Component.literal(value), 114).size();
                if (lines > 14) overflows.add("manual-" + page + "=" + lines);
            }
            check(overflows.isEmpty(), "English page overflows " + overflows);
            System.out.println("LANDMARK_ENGLISH confirmed 19+23 text heights with the active game font");
        } catch (java.io.IOException failure) {
            throw new AssertionError("English language file unavailable", failure);
        }
    }

    private static void checkPages(Minecraft mc) {
        checkEnglish(mc);
        int page = 0;
        var library = new java.util.ArrayList<>(LandmarkJournal.pages(mc.player));
        library.addAll(com.abyssredemption.absmod.expedition.ExpeditionJournal.pages(mc.player));
        for (var entry : library) {
            var text = entry.raw();
            int height = mc.font.split(text, 114).size();
            System.out.println("LANDMARK_PAGE " + (++page) + " lines=" + height);
            check(!text.getString().startsWith("guide.") && height <= 14, "guide " + page + " " + text.getString());
        }
        for (int i = 100; i <= 106; i++) {
            var tip = Component.translatable("guide.absmod.page." + i);
            check(!tip.getString().startsWith("guide.") && mc.font.split(tip, 114).size() <= 14, "guide page " + i);
        }
    }
}
