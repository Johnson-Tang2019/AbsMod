package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianJournal;
import com.abyssredemption.absmod.boss.GuardianKind;
import java.io.File;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = "absmod", dist = Dist.CLIENT)
public final class GuardianVerification {
    private final String world = System.getProperty("absmod.guardianWorld", "");
    private final boolean filming = Boolean.getBoolean("absmod.guardianFilm");
    private final boolean reopen = Boolean.getBoolean("absmod.guardianReopen");
    private final GuardianTrial trial = new GuardianTrial();
    private final GuardianFootwork walker = new GuardianFootwork();
    private final Set<String> saved = new HashSet<>();
    private boolean opening;
    private boolean checked;
    private int age, frames, reading, books;

    public GuardianVerification() {
        check(world.matches("absmod-guardians-[0-9]+"), "disposable copy required");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError("Guardians: " + message);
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
            for (var page : GuardianJournal.pages(mc.player)) {
                String value = english(page.raw(), translations);
                int lines = mc.font.split(Component.literal(value), 114).size();
                if (lines > 14) overflows.add("journal-" + (i + 1) + "=" + lines);
                i++;
            }
            for (int page = 62; page <= 100; ++page) {
                if (page > 66 && page < 89) continue;
                String value = translations.get("guide.absmod.page." + page).getAsString();
                int lines = mc.font.split(Component.literal(value), 114).size();
                if (lines > 14) overflows.add("manual-" + page + "=" + lines);
            }
            check(overflows.isEmpty(), "English page overflows " + overflows);
            System.out.println("GUARDIAN_ENGLISH confirmed 13+17 text heights with the active game font");
        } catch (java.io.IOException failure) {
            throw new AssertionError("English language file unavailable", failure);
        }
    }

    private static void checkPages(Minecraft mc) {
        checkEnglish(mc);
        int page = 0;
        for (var entry : GuardianJournal.pages(mc.player)) {
            var text = entry.raw();
            int height = mc.font.split(text, 114).size();
            System.out.println("GUARDIAN_PAGE " + (++page) + " lines=" + height);
            check(!text.getString().startsWith("guide.") && height <= 14, "guide " + page + " " + text.getString());
        }
        var tip = Component.translatable("guide.absmod.page.100");
        check(!tip.getString().startsWith("guide.") && mc.font.split(tip, 114).size() <= 14, "guide page 100");
    }

    private dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen quests;
    private int readingQuests;

    private void questMap(Minecraft mc) {
        int tick = ++readingQuests;
        var file = dev.ftb.mods.ftbquests.client.ClientQuestFile.getInstance();
        var chapter = file.getChapter(0x1C4E810187B7DDC2L);
        check(chapter != null && chapter.getQuests().size() == 175, "missing client quest chapter");
        var middle = file.getQuest(GuardianTrial.QUEST + 33);
        var dragon = file.getQuest(GuardianTrial.QUEST + 37);
        var victory = file.getQuest(GuardianTrial.QUEST + 38);
        if (tick == 2) quests.selectChapter(chapter);
        if (tick == 5) quests.addZoom((16 - quests.getZoom()) / 4.0);
        if (tick == 8) quests.questPanel.scrollTo(middle.getX(), middle.getY() - .75);
        if (tick == 18) capture(mc, "quest-map");
        if (tick == 20) quests.viewQuest(dragon);
        if (tick == 32) capture(mc, "quest-drake");
        if (tick == 35) quests.viewQuest(victory);
        if (tick == 46) capture(mc, "quest-finale");
        if (tick == 50) {
            System.out.println("GUARDIAN_FTB_SCREEN chapter=" + chapter.getQuests().size() + " zoom=" + quests.getZoom());
            mc.stop();
        }
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!opening && mc.screen instanceof TitleScreen) {
            check("zh_cn".equals(mc.getLanguageManager().getSelected()), "use the Simplified Chinese profile");
            opening = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.cloudStatus().set(CloudStatus.OFF);
            mc.options.fov().set(GuardianTrial.WALK ? 70 : 54);
            mc.options.particles().set(ParticleStatus.MINIMAL);
            mc.options.gamma().set(1.0);
            mc.getWindow().setWindowed(1320, 820);
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("Missing guardian test copy"); });
        }
        check(++age < 18000, "timeout at " + mc.screen + " " + saved);
        var server = mc.getSingleplayerServer();
        if (!opening || mc.player == null || mc.level == null || server == null || mc.player.tickCount < 25) return;
        if (!checked) {
            check(world.equals(server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString()),
                    "unexpected save");
            check(!server.isPublished() && server.getPlayerList().getPlayerCount() == 1, "local test only");
            mc.player.getInventory().selected = 0;
            boolean guns = net.neoforged.fml.ModList.get().isLoaded("tacz");
            if (Boolean.getBoolean("absmod.requireNoGuns")) check(!guns, "unexpected TaCZ in isolated test");
            System.out.println("GUARDIAN_PROFILE tacz=" + guns);
            checkPages(mc);
            checked = true;
        }
        mc.getToasts().clear();
        mc.gui.getChat().clearMessages(false);
        if (quests != null) {
            questMap(mc);
            return;
        }
        if (mc.screen instanceof BookViewScreen screen) {
            reading++;
            if (reading == 7 && books == 0) capture(mc, "journal");
            if (reading == 10) {
                if (books == 0) {
                    int x = (screen.width - 192) / 2 + 39;
                    check(screen.mouseClicked(x, 32 + 10 * 9 + 4, 0), "click the last boss");
                } else screen.setPage(99);
            }
            if (reading == 18) capture(mc, books == 0 ? "journal-drake" : "manual-100");
            if (reading == 21 && books == 0) {
                int x = (screen.width - 192) / 2 + 39;
                boolean returned = false;
                for (int i = 2; i < 14 && !returned; i++)
                    returned = screen.mouseClicked(x, 32 + 9 * i + 4, 0);
                check(returned, "return to the guardian index");
            }
            if (reading == 25) {
                screen.onClose();
                reading = 0;
                books++;
            }
            return;
        }
        if (mc.screen != null) return;
        var frame = server.submit(() -> trial.step(server.getPlayerList().getPlayers().getFirst(), reopen)).join();
        if (frame.done()) {
            if (!reopen) {
                for (var kind : GuardianKind.values()) {
                    for (var key : new String[]{"portrait", "awakened", "warning", "counter", "reward"})
                        check(saved.contains(kind.id() + "-" + key), "missing shot " + kind + " " + key);
                }
                check(saved.contains("bell_hare-offhand") && saved.contains("dew_crane-offhand"), "offhand emblems");
                check(saved.contains("countdown") && saved.contains("timeout"), "expiry probe");
                check(books == 2 && saved.contains("journal") && saved.contains("manual-100"), "missing book screens");
            }
            System.out.println("GUARDIAN_PASS world=" + world + " photos=" + saved.size() + " film=" + frames);
            if (reopen) {
                quests = dev.ftb.mods.ftbquests.client.ClientQuestFile.openGui();
                check(quests != null, "cannot open FTB Quests");
            } else mc.stop();
            return;
        }
        if (GuardianTrial.WALK && frame.entity() < 0) walker.release(mc);
        if (frame.entity() < 0 && frame.shot() == null) return;
        mc.options.hideGui = frame.clean();
        if (frame.entity() >= 0) {
            if (!(mc.level.getEntity(frame.entity()) instanceof GuardianEncounter boss)) return;
            double height = switch (boss.kind()) {
                case MAGMA_SCORPION -> .95;
                case EMBER_PHOENIX -> 1.55;
                case ASTRAL_RAY -> 1.2;
                case ECLIPSE_DRAKE -> 1.85;
                case MOONVEIL_HART -> 1.85;
                default -> boss.getBbHeight() * .57;
            };
            if (frame.shot() != null && !saved.contains(frame.shot())
                    && (frame.shot().endsWith("-warning") || frame.shot().endsWith("-counter"))) {
                check(!boss.warnings().isEmpty(), "missing client warning for " + frame.shot());
                check(mc.options.particles().get() == ParticleStatus.MINIMAL, "particle setting");
                System.out.println("GUARDIAN_WARNING " + frame.shot() + " minimal " + boss.warnings());
            }
            if (!boss.warnings().isEmpty()) height *= .42;
            var delta = boss.position().add(0, height, 0).subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
            if (GuardianTrial.WALK && !"countdown".equals(frame.shot()) && frame.shot() != null) {
                // The server may cross the four-tick portrait window before the spawn packet renders.
                // Keep the same required image, captured locally while the normal phase is visible.
                if (!boss.awakened() && boss.tickCount >= 10 && boss.warnings().isEmpty()) {
                    capture(mc, boss.kind().id() + "-portrait");
                }
                walker.walk(mc, boss);
            }
        }
        if (frame.shot() != null && !frame.shot().endsWith("-")) capture(mc, frame.shot());
        if (filming && frame.recording()) {
            var folder = new File(mc.gameDirectory, "guardian-film/" + world);
            if (frames == 0) check(folder.isDirectory() || folder.mkdirs(), "cannot create capture folder");
            Screenshot.grab(folder, "%04d.png".formatted(frames++), mc.getMainRenderTarget(), ignored -> {});
        }
    }

    private void capture(Minecraft mc, String key) {
        if (!saved.add(key)) return;
        var prefix = GuardianTrial.WALK ? "footwork-" : "guardian-";
        Screenshot.grab(mc.gameDirectory, prefix + key + ".png", mc.getMainRenderTarget(), ignored -> {});
    }
}
