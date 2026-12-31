package test.local.absfield;

import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.UpgradePlan;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.util.DefaultGunAttachments;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Isolated client test: use the heart, navigate the real workshop and inspect the server-side results. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class PlannerField {
    private final String world = System.getProperty("absmod.plannerField", "");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private final EchoHints echo = Boolean.getBoolean("absfield.echoHints") ? new EchoHints() : null;
    private final MaterialProbe materials = Boolean.getBoolean("absfield.materialGuide") ? new MaterialProbe() : null;
    private final SupplyReviewProbe review = Boolean.getBoolean("absfield.supplyReview") ? new SupplyReviewProbe() : null;
    private boolean launched, done, hovering;
    private int age, stale;
    private List<ItemStack> original;

    public PlannerField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-planner-[0-9]+"), "invalid world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::hover);
    }

    static void check(boolean valid, String reason) {
        if (!valid) throw new AssertionError(reason);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) {
                check(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "not a fresh save");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.testLocale")), "locale");
                launched = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                mc.getWindow().setWindowed(compact ? 960 : 1320, compact ? 720 : 816);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                                false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1919L, false, false),
                        lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
            }
            if (!launched || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.player.tickCount < 40 || age == 0 && mc.screen != null) return;
            var game = mc.getSingleplayerServer();
            check(!game.isPublished() && game.getWorldData().getLevelName().equals(world)
                    && game.getPlayerCount() == 1, "wrong world");
            mc.getToasts().clear();
            if (review != null) done = review.step(mc, ++age, compact);
            else if (materials != null) done = materials.step(mc, ++age, compact);
            else if (echo == null) run(mc, ++age);
            else runEcho(mc, ++age);
        } catch (Throwable error) {
            done = true;
            System.out.println("FIELD_FAIL tick=" + age + " screen=" + mc.screen + " error=" + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    // Supply a logical cursor to the real screen for one tooltip photograph. Do not move the OS cursor.
    private void hover(ScreenEvent.Render.Pre event) {
        if (!hovering || !(event.getScreen() instanceof TemperingScreen screen)) return;
        event.setCanceled(true);
        screen.renderWithTooltip(event.getGuiGraphics(), screen.getGuiLeft() + 174, screen.getGuiTop() + 128,
                event.getPartialTick());
    }

    static void server(Minecraft mc, Consumer<ServerPlayer> job) {
        var game = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        game.submit(() -> job.accept(game.getPlayerList().getPlayer(id))).join();
    }

    static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(Petalweaver.id(id)).orElseThrow());
    }

    private void setup(ServerPlayer p) {
        var bag = p.getInventory();
        bag.clearContent();
        bag.selected = 0;
        bag.setItem(0, item("resonance_heart"));
        var blade = item("meow_blade");
        blade.set(WeaponMastery.COMPONENT, new WeaponMastery.Record(UUID.randomUUID(),
                new WeaponMastery.Progress(4, 4, 0, 0)));
        bag.setItem(1, blade);
        bag.setItem(2, item("blossom_bow"));
        bag.setItem(3, item("blossom_staff"));
        var key = Petalweaver.id("blossom_gun");
        bag.setItem(4, GunItemBuilder.create().setId(key).setCount(1)
                .putAllVirtualAttachment(DefaultGunAttachments.defaults(key))
                .setFireMode(FireMode.SEMI).setAmmoCount(13).build(p.registryAccess()));
        bag.setItem(5, item("dark_meow_blade"));
        bag.setItem(6, item("dark_blossom_staff_stage_8"));
        bag.setItem(9, new ItemStack(Items.PINK_PETALS, 3));
        bag.setItem(10, new ItemStack(Items.AMETHYST_SHARD, 8));
        bag.setItem(11, new ItemStack(Items.AMETHYST_BLOCK, 14));
        bag.setItem(12, new ItemStack(Items.DIAMOND, 8));
        if (echo == null) {
            bag.setItem(13, new ItemStack(Items.CRYING_OBSIDIAN));
            bag.setItem(14, new ItemStack(Items.ECHO_SHARD));
        }
        bag.setItem(15, new ItemStack(Items.COPPER_INGOT, 5));
        bag.setItem(16, new ItemStack(Items.COPPER_INGOT, 3));
        p.setExperienceLevels(12);
        p.inventoryMenu.broadcastChanges();
        original = bag.items.stream().map(ItemStack::copy).toList();
        p.setShiftKeyDown(true);
        p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        p.setShiftKeyDown(false);
    }

    private void unchanged(ServerPlayer p) {
        for (int i = 0; i < original.size(); ++i)
            check(ItemStack.matches(original.get(i), p.getInventory().getItem(i)), "inventory changed in slot " + i);
        check(p.experienceLevel == 12 && p.getOffhandItem().isEmpty(), "expense");
        if (p.containerMenu instanceof TemperingMenu m)
            check(!m.done() && m.getCarried().isEmpty(), "unexpected transaction");
    }

    private void progress(ServerPlayer p, boolean expected) {
        unchanged(p);
        var entry = p.server.getAdvancements().get(Petalweaver.id("progression/tempering/plan"));
        check(entry != null && p.getAdvancements().getOrStartProgress(entry).isDone() == expected, "personal progress");
        var file = ServerQuestFile.INSTANCE;
        var quest = file.getQuest(0x56D0715C1100004CL);
        check(quest != null && file.getTeamData(p).orElseThrow().isCompleted(quest) == expected, "team progress");
        System.out.println("FIELD_RESULT quest=" + expected + " mutation=0");
    }

    private void reject(ServerPlayer p) {
        var m = (TemperingMenu) p.containerMenu;
        check(m.check(false, 1) == TemperingMenu.State.READY && m.position() == 1, "must be able to pay");
        stale = m.planAction(false, 9);
        check(!m.clickMenuButton(p, stale), "lost open");
        check(!m.clickMenuButton(p, m.planAction(true, 0)), "blade conversion");
        check(m.clickMenuButton(p, m.planAction(false, 0)), "initial preview");
        check(!m.clickMenuButton(p, m.planAction(false, 2)), "one step");
        check(!m.clickMenuButton(p, m.planAction(false, 10)), "past cap");
        var blade = m.weapon();
        p.getInventory().setItem(1, blade.copy());
        check(!m.clickMenuButton(p, stale), "substituted blade");
        p.getInventory().setItem(1, blade);
        m.broadcastChanges();
        check(!m.clickMenuButton(p, stale), "lost preview not cancelled");
        progress(p, false);
    }

    private static TemperingScreen screen(Minecraft mc) {
        return (TemperingScreen) mc.screen;
    }

    private static void click(Minecraft mc, int x, int y) {
        var ui = screen(mc);
        int mx = ui.getGuiLeft() + x, my = ui.getGuiTop() + y;
        check(mx >= 0 && mx < ui.width && my >= 0 && my < ui.height && ui.mouseClicked(mx, my, 0),
                "not clickable " + x + "," + y);
    }

    static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static boolean visible(Minecraft mc, String key) {
        var label = Component.translatable("mastery.absmod.plan." + key).getString();
        return screen(mc).children().stream().anyMatch(widget -> widget instanceof Button b
                && b.visible && b.getMessage().getString().equals(label));
    }

    private static void inspect(Minecraft mc, Role role, boolean convert, int target, int expectedMissing) {
        check(visible(mc, "back") && visible(mc, "sum"), "not showing planner");
        var m = screen(mc).getMenu();
        var path = WeaponPaths.identify(m.weapon());
        check(path != null && path.role() == role, "selected " + path);
        var plan = new UpgradePlan(path, convert, target);
        var missing = plan.missingKinds(true, m::available);
        check(missing == expectedMissing, "wrong shortage " + missing + " for " + path);
        System.out.println("FIELD_RESULT role=" + role + " route=" + plan.route() + " from=" + path.stage()
                + " to=" + target + " steps=" + plan.steps() + " items=" + plan.costs(true).size() + " missing=" + missing);
    }

    // Check real screen clicks, server slot updates and the final positioned tooltip without paying for a craft.
    private void runEcho(Minecraft mc, int tick) {
        final int passLength = 165;
        boolean second = tick > passLength;
        boolean narrow = compact != second;
        switch (second ? tick - passLength : tick) {
            case 1 -> server(mc, this::setup);
            case 20 -> {
                var ui = screen(mc);
                check(ui.width == (narrow ? 320 : 440) && ui.height == (narrow ? 240 : 272),
                        "viewport " + ui.width + "x" + ui.height);
                click(mc, 270, 73);
                click(mc, 278, 43);
            }
            case 36 -> {
                check(screen(mc).getMenu().position() == 2, "not the bow");
                click(mc, 41, 165);
                echo.hover(false, Items.ECHO_SHARD, 0);
            }
            case 45 -> {
                echo.verify(mc, "01-route-missing");
                click(mc, 50, 198);
                echo.hover(true, Items.ECHO_SHARD, 0);
            }
            case 54 -> {
                inspect(mc, Role.BOW, true, 1, 2);
                echo.verify(mc, "02-plan-missing");
                echo.hover(true, Items.CRYING_OBSIDIAN, 0);
            }
            case 63 -> {
                echo.verify(mc, "03-other");
                server(mc, p -> {
                    unchanged(p);
                    var bag = p.getInventory();
                    bag.setItem(13, new ItemStack(Items.CRYING_OBSIDIAN));
                    bag.setItem(14, new ItemStack(Items.ECHO_SHARD));
                    original = bag.items.stream().map(ItemStack::copy).toList();
                    p.containerMenu.broadcastChanges();
                });
            }
            case 79 -> {
                inspect(mc, Role.BOW, true, 1, 0);
                echo.hover(true, Items.ECHO_SHARD, 1);
            }
            case 88 -> {
                echo.verify(mc, "04-plan-ready");
                click(mc, 50, 198);
                check(!visible(mc, "sum") && visible(mc, "open"), "route not restored");
                echo.hover(false, Items.ECHO_SHARD, 1);
            }
            case 97 -> {
                echo.verify(mc, "05-route-ready");
                click(mc, 233, 198);
            }
            case 113 -> {
                server(mc, p -> {
                    check(p.containerMenu == p.inventoryMenu, "workshop still open");
                    progress(p, false);
                    p.setItemInHand(InteractionHand.MAIN_HAND, item("field_guide"));
                    p.inventoryMenu.broadcastChanges();
                    p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
                });
            }
            case 128 -> echo.openPage(mc);
            case 138 -> {
                echo.verifyPage(mc);
                ((BookViewScreen) mc.screen).onClose();
            }
            case 148 -> {
                check(mc.screen == null, "book stayed open");
                if (!second) mc.getWindow().setWindowed(narrow ? 1320 : 960, narrow ? 816 : 720);
                else {
                    done = true;
                    System.out.println("FIELD_PASS echo_hints viewports=2 tooltips=10 books=2 mutation=0");
                    mc.stop();
                }
            }
        }
    }

    private void run(Minecraft mc, int tick) {
        switch (tick) {
            case 1 -> {
                PlannerChecks.allRoutes();
                server(mc, this::setup);
            }
            case 20 -> {
                var ui = screen(mc);
                check(ui.getGuiLeft() >= 0 && ui.getGuiTop() >= 0 && ui.getGuiLeft() + ui.getXSize() <= ui.width
                        && ui.getGuiTop() + ui.getYSize() <= ui.height, "cropped screen");
                if (compact) check(ui.width == 320 && ui.height == 240, "compact viewport");
                System.out.println("FIELD_RESULT width=" + ui.width + " height=" + ui.height);
                server(mc, this::reject);
                click(mc, 270, 73);
            }
            case 29 -> {
                capture(mc, "01-route");
                click(mc, 50, 198);
            }
            case 38 -> {
                check(visible(mc, "sum"), "not open");
                server(mc, p -> progress(p, false));
                capture(mc, "02-step");
                click(mc, 106, 97);
            }
            case 46 -> {
                server(mc, p -> progress(p, false));
                click(mc, 246, 97);
            }
            case 62 -> {
                inspect(mc, Role.BLADE, false, 3, 1);
                capture(mc, "03-to-three");
                server(mc, p -> {
                    progress(p, true);
                    var m = (TemperingMenu) p.containerMenu;
                    check(!m.clickMenuButton(p, m.planAction(false, 3)), "replay");
                });
                click(mc, 142, 97);
            }
            case 71 -> {
                inspect(mc, Role.BLADE, false, 9, 11);
                capture(mc, "04-to-nine");
                hovering = true;
            }
            case 80 -> {
                capture(mc, "05-material");
                hovering = false;
                click(mc, 195, 97);
            }
            case 89 -> {
                capture(mc, "06-ninth-step");
                click(mc, 278, 43);
            }
            case 105 -> {
                check(visible(mc, "open") && !visible(mc, "sum"), "plan stayed on switched weapon");
                server(mc, p -> {
                    var m = (TemperingMenu) p.containerMenu;
                    check(m.position() == 2 && !m.clickMenuButton(p, stale), "stale action");
                    check(!m.clickMenuButton(p, m.planAction(false, 9)), "preview survived slot change");
                    unchanged(p);
                });
                click(mc, 41, 165);
                click(mc, 50, 198);
            }
            case 114 -> {
                capture(mc, "07-convert");
                click(mc, 142, 97);
                click(mc, 246, 97);
            }
            case 125 -> {
                inspect(mc, Role.BOW, true, 8, 8);
                capture(mc, "08-dark-bow");
                click(mc, 50, 198);
                check(!visible(mc, "sum") && visible(mc, "open"), "back button");
                click(mc, 278, 43);
            }
            case 141, 167, 193 -> {
                check(!visible(mc, "sum"), "stale planner");
                click(mc, 50, 198);
                click(mc, 142, 97);
                click(mc, 246, 97);
            }
            case 151, 177, 203 -> {
                var role = tick == 151 ? Role.STAFF : tick == 177 ? Role.GUN : Role.BLADE;
                inspect(mc, role, false, role == Role.BLADE ? 8 : 9, role == Role.BLADE ? 8 : 5);
                capture(mc, tick == 151 ? "09-staff" : tick == 177 ? "10-gun" : "11-dark-blade");
                server(mc, this::unchanged);
                click(mc, 278, 43);
            }
            case 219 -> {
                check(!visible(mc, "open") && !visible(mc, "sum") && screen(mc).getMenu().position() == 6,
                        "planner on terminal weapon");
                capture(mc, "12-cap");
                click(mc, 233, 198);
            }
            case 235 -> {
                server(mc, p -> {
                    check(p.containerMenu == p.inventoryMenu, "unexpected container");
                    progress(p, true);
                });
                done = true;
                System.out.println("FIELD_PASS planner roles=4 stale=1 replay=1 mutation=0 quest=1");
                mc.stop();
            }
        }
    }
}
