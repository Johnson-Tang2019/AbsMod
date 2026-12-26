package test.local.absfield;

import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.client.ResonanceScreen;
import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Drives actual container buttons, with assisted enemies and materials in an isolated local save. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class TemperingField {
    private static final long OPEN = 0x56D0715C11000044L;
    private static final String[] TASKS = {"open", "first", "rank_1", "awaken", "change", "rank_2", "rank_3", "champion"};
    private final String world = System.getProperty("absmod.temperingField", "");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private boolean launched, done;
    private int age;
    private QuestScreen quests;
    private ItemStack staff;

    public TemperingField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-tempering-[0-9]+"), "invalid world");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done) return;
        try {
            if (!launched && mc.screen instanceof TitleScreen) {
                check(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "must create a fresh save");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.testLocale")), "wrong locale");
                launched = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                mc.getWindow().setWindowed(compact ? 960 : 1320, compact ? 720 : 816);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBLOOT).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                        false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(18227L, false, false),
                        lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
            }
            if (!launched || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.player.tickCount < 40 || age == 0 && mc.screen != null) return;
            var game = mc.getSingleplayerServer();
            check(!game.isPublished() && game.getWorldData().getLevelName().equals(world)
                    && game.getPlayerCount() == 1, "wrong world");
            // Exclude unrelated recipe toasts from the workshop photographs. Advancement data is checked below.
            mc.getToasts().clear();
            run(mc, ++age);
        } catch (Throwable error) {
            done = true;
            System.out.println("FIELD_FAIL tick=" + age + " screen=" + mc.screen + " error=" + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> job) {
        var game = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        game.submit(() -> job.accept(game.getPlayerList().getPlayer(uuid))).join();
    }

    private static ItemStack item(String path, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(
                "absmod", path)).orElseThrow(), count);
    }

    private void setup(ServerPlayer p) {
        var level = p.serverLevel();
        for (var pos : BlockPos.betweenClosed(-12, 89, -6, 12, 89, 22))
            level.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        p.teleportTo(level, .5, 90, .5, Set.of(), 0, 8);
        var bag = p.getInventory();
        bag.clearContent();
        bag.selected = 0;
        bag.setItem(0, item("resonance_heart", 1));
        bag.setItem(1, item("meow_blade_stage_8", 1));
        bag.setItem(2, item("blossom_bow", 1));
        bag.setItem(3, item("dark_blossom_staff_stage_8", 1));
        bag.setItem(4, item("dark_meow_blade", 1));
        bag.setItem(9, new ItemStack(Items.PINK_PETALS, 3));
        bag.setItem(10, new ItemStack(Items.AMETHYST_SHARD, 4));
        bag.setItem(11, item("cherry_crystal", 6));
        bag.setItem(12, item("rose_gold_ingot", 3));
        bag.setItem(13, new ItemStack(Items.ECHO_SHARD));
        bag.setItem(14, new ItemStack(Items.ARROW, 8));
        staff = item("blossom_staff", 1);
        p.setItemInHand(InteractionHand.OFF_HAND, staff);
        p.setExperienceLevels(12);
        p.inventoryMenu.broadcastChanges();
    }

    private static void open(ServerPlayer p, boolean sneak) {
        check(p.containerMenu == p.inventoryMenu, "container still open");
        p.setShiftKeyDown(sneak);
        p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        p.setShiftKeyDown(false);
    }

    private void cast(ServerPlayer p, boolean boss) {
        check(staff == p.getOffhandItem() && !p.getCooldowns().isOnCooldown(staff.getItem()), "wrong staff or early cast");
        var mob = boss ? EntityType.WITHER.create(p.serverLevel()) : EntityType.HUSK.create(p.serverLevel());
        mob.moveTo(.5, 90, 4.5, 180, 0);
        mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        mob.setPersistenceRequired();
        mob.setHealth(1);
        check(!mob.isNoAi() && p.serverLevel().addFreshEntity(mob), "target missing");
        p.setYRot(0);
        p.setXRot(8);
        int wear = staff.getDamageValue();
        p.gameMode.useItem(p, p.level(), staff, InteractionHand.OFF_HAND);
        check(staff.getDamageValue() == wear + 1 && mob.isDeadOrDying(), "direct spell missed");
        p.inventoryMenu.broadcastChanges();
    }

    private static void click(Minecraft mc, int x, int y) {
        var screen = (AbstractContainerScreen<?>) mc.screen;
        int absoluteX = screen.getGuiLeft() + x;
        int absoluteY = screen.getGuiTop() + y;
        check(absoluteX >= 0 && absoluteX < screen.width && absoluteY >= 0 && absoluteY < screen.height,
                "offscreen button " + x + "," + y);
        check(screen.mouseClicked(absoluteX, absoluteY, 0), "not clickable " + x + "," + y);
    }

    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static TemperingMenu menu(Minecraft mc) {
        return ((TemperingScreen) mc.screen).getMenu();
    }

    private void expect(ServerPlayer p, int kills, int points, int rank, int art, int xp) {
        var progress = WeaponMastery.read(staff);
        check(staff == p.getOffhandItem() && staff.getDamageValue() == kills && p.experienceLevel == xp,
                "item, wear or cost changed " + p.experienceLevel + " " + staff.getDamageValue());
        check(progress.equals(new WeaponMastery.Progress(kills, points, rank, art)), "wrong mastery " + progress);
        System.out.println("FIELD_RESULT " + progress + " xp=" + xp);
    }

    private static void tasks(ServerPlayer p, int mask) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        int actual = 0, vanilla = 0;
        for (int i = 0; i < TASKS.length; i++) {
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/tempering/" + TASKS[i]);
            var advancement = p.server.getAdvancements().get(id);
            if (p.getAdvancements().getOrStartProgress(advancement).isDone()) vanilla |= 1 << i;
            if (team.isCompleted(file.getQuest(OPEN + i))) actual |= 1 << i;
        }
        System.out.println("FIELD_RESULT vanilla=" + vanilla + " ftb=" + actual + " expected=" + mask);
        check(vanilla == mask && actual == mask, "unlock timing");
    }

    private void reject(ServerPlayer p) {
        var menu = (TemperingMenu) p.containerMenu;
        int key = menu.action(false, 2);
        check(!menu.clickMenuButton(p, menu.action(true, 2)), "change before rank one");
        check(!menu.clickMenuButton(p, menu.action(false, 0)), "invalid art");
        check(menu.weapon() == staff, "offhand not selected");
        p.setExperienceLevels(0);
        check(!menu.clickMenuButton(p, key) && menu.check(false, 2) == TemperingMenu.State.LEVELS, "XP check");
        p.setExperienceLevels(12);
        var petals = p.getInventory().removeItemNoUpdate(9);
        check(!menu.clickMenuButton(p, key) && menu.check(false, 2) == TemperingMenu.State.MATERIAL, "materials check");
        p.getInventory().setItem(9, petals);
        p.setItemInHand(InteractionHand.OFF_HAND, staff.copy());
        check(!menu.clickMenuButton(p, key) && menu.check(false, 2) == TemperingMenu.State.CHANGED, "substitution");
        p.setItemInHand(InteractionHand.OFF_HAND, staff);
        menu.broadcastChanges();
        expect(p, 1, 5, 0, 0, 12);
    }

    private void checkRenderer(int tick) {
        String pack = System.getProperty("absfield.pack", "none");
        try {
            boolean enabled = !pack.equals("none") && !pack.equals("(off)");
            if (!pack.equals("none")) {
                var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                var iris = Class.forName("net.irisshaders.iris.Iris");
                check(Boolean.valueOf(enabled).equals(api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null)))
                        && Boolean.FALSE.equals(iris.getMethod("isFallback").invoke(null))
                        && pack.equals(iris.getMethod("getCurrentPackName").invoke(null)), "wrong shader or fallback " + pack);
            } else check(!net.neoforged.fml.ModList.get().isLoaded("iris")
                    && !net.neoforged.fml.ModList.get().isLoaded("sodium"), "unclean control profile");
            check(CombatVisuals.manualSoft() == (tick == 98), "manual selection at " + tick);
            check(CombatVisuals.conservative() == (enabled || tick == 98), "shader response at " + tick);
            System.out.println("FIELD_RENDER " + tick + " pack=" + pack + " manual=" + CombatVisuals.manualSoft()
                    + " soft=" + CombatVisuals.conservative());
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Cannot read active shader pack", error);
        }
    }

    private void run(Minecraft mc, int tick) {
        if (tick == 31 || tick == 98 || tick == 194 || tick == 241 || tick == 669) checkRenderer(tick);
        switch (tick) {
            case 1 -> {
                for (int i = 107; i <= 112; ++i) {
                    var value = Component.translatable("guide.absmod.page." + i);
                    int count = mc.font.split(value, 114).size();
                    System.out.println("FIELD_RESULT page=" + i + " lines=" + count);
                    check(!value.getString().startsWith("guide.") && count <= 14, "page overflow " + i);
                }
                server(mc, this::setup);
            }
            case 20 -> server(mc, p -> {
                tasks(p, 0);
                cast(p, true);
            });
            case 31 -> capture(mc, "01-return");
            case 54 -> server(mc, p -> {
                expect(p, 1, 5, 0, 0, 12);
                tasks(p, 130);
                open(p, false);
            });
            case 70 -> {
                check(mc.screen instanceof ResonanceScreen, "normal heart use");
                capture(mc, "02-resonance");
                click(mc, 153, 12);
            }
            case 85 -> {
                server(mc, this::reject);
                check(menu(mc).position() == 40, "offhand position");
                var screen = (TemperingScreen) mc.screen;
                check(screen.getGuiLeft() >= 0 && screen.getGuiLeft() + screen.getXSize() <= screen.width
                        && screen.getGuiTop() >= 0 && screen.getGuiTop() + screen.getYSize() <= screen.height,
                        "workshop panel outside viewport");
                if (compact) check(screen.width == 320 && screen.height == 240, "wrong compact viewport");
                System.out.println("FIELD_RESULT size=" + screen.width + "x" + screen.height
                        + " panel=" + screen.getXSize() + "x" + screen.getYSize()
                        + " left=" + screen.getGuiLeft() + " top=" + screen.getGuiTop());
                click(mc, 211, 10);
                check(CombatVisuals.manualSoft() && CombatVisuals.conservative(), "manual soft");
                click(mc, 270, 73);
            }
            case 98 -> {
                capture(mc, "03-route");
                click(mc, 41, 165);
            }
            case 111 -> {
                capture(mc, "04-convert");
                click(mc, 278, 43);
            }
            case 125 -> {
                check(menu(mc).position() == 1, "blade select");
                server(mc, p -> {
                    var menu = (TemperingMenu) p.containerMenu;
                    check(!menu.clickMenuButton(p, menu.action(false, 2)), "missing points");
                });
                capture(mc, "05-mirror");
                click(mc, 278, 43);
            }
            case 137 -> {
                check(menu(mc).position() == 2, "bow select");
                capture(mc, "06-bow");
                click(mc, 278, 43);
            }
            case 150 -> {
                check(menu(mc).position() == 3, "end of dark route");
                capture(mc, "07-cap");
                click(mc, 278, 43);
            }
            case 163 -> click(mc, 278, 43);
            case 177 -> {
                check(menu(mc).position() == 40, "cycle");
                server(mc, p -> {
                    var menu = (TemperingMenu) p.containerMenu;
                    check(!menu.clickMenuButton(p, 10), "stale preview");
                    expect(p, 1, 5, 0, 0, 12);
                });
                click(mc, 28, 75);
                click(mc, 135, 98);
                click(mc, 211, 10);
                check(!CombatVisuals.manualSoft(), "reset manual soft");
            }
            case 194 -> {
                capture(mc, "08-ready");
                click(mc, 233, 198);
                mc.gameMode.handleInventoryButtonClick(menu(mc).containerId, menu(mc).action(false, 2));
            }
            case 208 -> {
                check(menu(mc).done(), "rank one");
                capture(mc, "09-complete");
                server(mc, p -> {
                    expect(p, 1, 5, 1, 2, 11);
                    check(p.getInventory().getItem(9).getCount() == 1 && p.getInventory().getItem(10).isEmpty(), "double cost");
                    tasks(p, 135);
                });
                click(mc, 233, 198);
            }
            case 230 -> server(mc, p -> cast(p, false));
            case 241 -> {
                capture(mc, "10-art");
                server(mc, p -> {
                    expect(p, 2, 6, 1, 2, 11);
                    check(p.hasEffect(MobEffects.MOVEMENT_SPEED), "speed effect");
                });
            }
            case 257 -> server(mc, p -> open(p, true));
            case 272 -> {
                capture(mc, "11-missing");
                click(mc, 134, 75);
                click(mc, 232, 98);
            }
            case 287 -> {
                capture(mc, "12-change");
                click(mc, 231, 198);
            }
            case 304 -> {
                check(menu(mc).done(), "switch failed");
                server(mc, p -> {
                    expect(p, 2, 6, 1, 3, 11);
                    check(MasteryCombat.cooldownTicks(p) > 0 && p.getInventory().getItem(9).isEmpty(), "exchange cost or timer");
                    tasks(p, 159);
                });
                click(mc, 231, 198);
            }
            case 326, 368, 472, 514, 556 -> server(mc, p -> cast(p, true));
            case 395, 581 -> server(mc, p -> open(p, true));
            case 411, 599 -> {
                capture(mc, tick == 411 ? "13-second" : "14-third");
                click(mc, 233, 198);
            }
            case 432, 620 -> {
                check(menu(mc).done(), "missing commit");
                if (tick == 432) server(mc, p -> {
                    expect(p, 4, 16, 2, 3, 9);
                    tasks(p, 191);
                });
                else server(mc, p -> {
                    expect(p, 7, 31, 3, 3, 6);
                    for (int i = 9; i <= 13; i++) check(p.getInventory().getItem(i).isEmpty(), "unspent material " + i);
                    tasks(p, 255);
                });
                click(mc, 233, 198);
            }
            case 643 -> {
                mc.player.getInventory().selected = 2;
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                mc.options.keyUse.setDown(true);
            }
            case 669 -> {
                check(mc.player.getTicksUsingItem() >= 20, "bow draw");
                capture(mc, "15-draw");
                mc.options.keyUse.setDown(false);
                mc.gameMode.releaseUsingItem(mc.player);
            }
            case 691 -> quests = ClientQuestFile.openGui();
            case 696 -> quests.selectChapter(ClientQuestFile.getInstance().getChapter(0x1C4E810187B7DDC2L));
            case 700 -> quests.addZoom((16 - quests.getZoom()) / 4.0);
            case 704 -> quests.questPanel.scrollTo(-5, -.5);
            case 716 -> capture(mc, "16-quests");
            case 722 -> quests.viewQuest(ClientQuestFile.getInstance().getQuest(OPEN + 2));
            case 737 -> capture(mc, "17-rank");
            case 755 -> {
                done = true;
                System.out.println("FIELD_PASS tempering bothEntries=1 rank=3 switch=1 checks=8 ftb=8 pages=6");
                mc.stop();
            }
        }
    }
}
