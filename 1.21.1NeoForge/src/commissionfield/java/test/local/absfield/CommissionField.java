package test.local.absfield;

import com.abyssredemption.absmod.commission.Commission.Route;
import com.abyssredemption.absmod.commission.JourneyLog;
import net.neoforged.neoforge.client.event.ScreenEvent;
import com.abyssredemption.absmod.commission.CommissionLedger;
import com.abyssredemption.absmod.commission.CommissionLedger.Result;
import com.abyssredemption.absmod.commission.CommissionMenu;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import com.abyssredemption.absmod.client.CommissionScreen;
import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.growth.WeaponMastery;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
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
public final class CommissionField {
    private static final long OPEN = 0x56D0715C11000058L;
    private static final String[] TASKS = {"open", "kitchen", "workshop", "hunt", "round", "veteran"};
    private static final List<String> LAST = List.of("practice/draw", "practice/chain", "practice/step",
            "trek/opal", "trek/silver", "trek/tide",
            "review/clear", "review/again", "review/clean", "review/overworld", "review/nether", "review/end",
            "patrol/overworld", "patrol/nether", "patrol/end", "patrol/focus", "patrol/relay", "patrol/complete",
            "technique_encore/start", "technique_encore/repeat", "technique_encore/blade",
            "technique_encore/bow", "technique_encore/staff", "technique_encore/relay",
            "field_temper/sample", "field_temper/defeat", "field_temper/complete",
            "field_temper/overworld", "field_temper/nether", "field_temper/end",
            "mineral_step/first", "mineral_step/dawn", "mineral_step/ember",
            "mineral_step/tide", "mineral_step/complete", "mineral_step/follow_up",
            "listening_guard/ready", "listening_guard/deflect", "listening_guard/answer",
            "listening_guard/night", "listening_guard/sidestep", "listening_guard/steadfast",
            "picnic/share", "picnic/wish", "picnic/pair",
            "picnic/camp", "picnic/moon", "picnic/album",
            "treasure/riddle", "treasure/trace", "treasure/attune",
            "treasure/clear", "treasure/volumes", "treasure/all",
            "ranged/middle", "ranged/close_in", "ranged/all_ranges",
            "ranged/left", "ranged/right", "ranged/reverse",
            "gun_practice/tempo", "gun_practice/switch", "gun_practice/loop",
            "gun_practice/reload", "gun_practice/follow", "gun_practice/reserve",
            "geology/first", "geology/echo", "geology/layers",
            "geology/span", "geology/methods", "geology/worlds",
            "reserve/fit", "reserve/trigger", "reserve/refill",
            "reserve/dawn", "reserve/ember", "reserve/tide",
            "ore_charms/bind", "ore_charms/trace", "ore_charms/gather",
            "ore_charms/silk", "ore_charms/duet", "ore_charms/bloom",
            "homecoming/sample", "homecoming/victory", "homecoming/picnic",
            "homecoming/deep", "homecoming/wish", "homecoming/encore",
            "spring_tray/seed", "spring_tray/tint", "spring_tray/chime",
            "spring_tray/harvest", "spring_tray/blossom", "spring_tray/harmony",
            "sounding/signal", "sounding/closer", "sounding/chord",
            "sounding/cradle", "sounding/cluster", "sounding/sow",
            "spring_fishing/cast", "spring_fishing/catch", "spring_fishing/lantern",
            "spring_fishing/pair", "spring_fishing/steam", "spring_fishing/gift",
            "spring_supper/meal", "spring_supper/tea", "spring_supper/cordial",
            "spring_supper/lantern", "spring_supper/cat", "spring_supper/menu");
    private final String world = System.getProperty("absmod.commissionField", "");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private boolean launched, done, hovering;
    private int age;
    private int lastServerTick = Integer.MIN_VALUE;
    private QuestScreen quests;
    private ItemStack staff;

    public CommissionField() {
        if (world.isBlank()) return;
        check(139 * TemperingScreen.labelScale(139, 115) <= 115
                && 148 * TemperingScreen.labelScale(148, 115) > 115, "label clipping boundary");
        check(world.matches("absmod-commission-[0-9]+"), "invalid world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::hover);
    }

    // Render a real supply tooltip without taking control of the desktop cursor.
    private void hover(ScreenEvent.Render.Pre event) {
        if (!hovering || !(event.getScreen() instanceof CommissionScreen screen)) return;
        event.setCanceled(true);
        screen.renderWithTooltip(event.getGuiGraphics(), screen.getGuiLeft() + 26, screen.getGuiTop() + 85,
                event.getPartialTick());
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
            // Exclude unrelated recipe toasts from GUI screenshots. Advancement data is checked below.
            mc.getToasts().clear();
            // The advancement task polls the player every five server ticks. Client catch-up ticks
            // must not consume the wait between a real payment and its dependent quest check.
            if (age < 327) {
                int now = game.getTickCount();
                if (now == lastServerTick) return;
                lastServerTick = now;
            }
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
        bag.setItem(0, item("field_guide", 1));
        staff = item("blossom_staff", 1);
        p.setItemInHand(InteractionHand.OFF_HAND, staff);
        p.inventoryMenu.broadcastChanges();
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

    private static String label(String key) {
        String id = "journey.absmod." + key;
        String label = Component.translatable(id).getString();
        check(!label.isBlank() && !label.equals(id), "untranslated label " + id);
        return label;
    }

    private static float fitted(int labelWidth, int available) {
        float scale = TemperingScreen.labelScale(labelWidth, available);
        check(scale >= .78F && scale <= 1F, "invalid text scale");
        check(labelWidth * scale <= available, "text clipped at " + labelWidth + "/" + available);
        return scale;
    }

    private static boolean visibleRows(Minecraft mc) {
        var screen = (CommissionScreen) mc.screen;
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .anyMatch(b -> b.visible && b.active && b.getX() <= screen.getGuiLeft() + 110
                        && b.isMouseOver(screen.getGuiLeft() + 110, screen.getGuiTop() + 63));
    }

    private static void navigate(Minecraft mc, int key, int expected) {
        check(mc.screen.keyPressed(key, 0, 0), "chapter key ignored " + key);
        check(mc.screen.getFocused() instanceof Button button
                && button.getMessage().getString().equals(label("chapter." + expected))
                && visibleRows(mc), "lost chapter focus " + expected);
    }

    private static void checkKeys(Minecraft mc) {
        check(!visibleRows(mc), "expected last excerpt");
        mc.screen.keyPressed(GLFW.GLFW_KEY_END, 0, 0);
        mc.screen.keyPressed(GLFW.GLFW_KEY_HOME, 0, GLFW.GLFW_MOD_CONTROL);
        check(!visibleRows(mc), "same tab or modified key closed the excerpt");
        navigate(mc, GLFW.GLFW_KEY_PAGE_UP, JourneyLog.PAGES.size() - 2);
        navigate(mc, GLFW.GLFW_KEY_PAGE_DOWN, JourneyLog.PAGES.size() - 1);
        check(!mc.screen.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0), "wrapped after last");
        navigate(mc, GLFW.GLFW_KEY_HOME, 0);
        check(!mc.screen.keyPressed(GLFW.GLFW_KEY_PAGE_UP, 0, 0), "wrapped before first");
        navigate(mc, GLFW.GLFW_KEY_END, JourneyLog.PAGES.size() - 1);
        for (int group = (JourneyLog.PAGES.size() - 1) / 6; group > 0; --group) click(mc, 15, 37);
        var screen = (CommissionScreen) mc.screen;
        check(screen.children().stream().anyMatch(b -> b instanceof Button button && button.visible
                && button.getMessage().getString().equals(label("chapter.0"))), "previous group did not open");
        click(mc, 281, 37);
        check(screen.children().stream().anyMatch(b -> b instanceof Button button && button.visible
                && button.getMessage().getString().equals(label("chapter.6"))), "next group did not open");
        System.out.println("BOARD_GROUPS first=0 second=6 slots=6");
        System.out.println("BOARD_KEYS default=true detail=true modifiers=false wrap=false");
    }

    private static void chapter(Minecraft mc, int index) {
        var screen = (CommissionScreen) mc.screen;
        if (index > 0 && index % 6 == 0) click(mc, 281, 37);
        String title = label("chapter." + index);
        var buttons = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
        Button tab = buttons.stream().filter(b -> b.visible && b.active && title.equals(b.getMessage().getString()))
                .findFirst().orElseThrow();
        int x = 29 + 40 * (index % 6);
        check(tab.getX() == screen.getGuiLeft() + x && tab.getY() == screen.getGuiTop() + 28
                && tab.getWidth() == 38 && tab.getHeight() == 18
                && tab.getX() >= 0 && tab.getX() + tab.getWidth() <= screen.width
                && tab.getY() >= 0 && tab.getY() + tab.getHeight() <= screen.height, "wrong tab bounds " + title);
        int pixels = mc.font.width(tab.getMessage());
        check(tab.getClass().getName().endsWith("JourneyPages$Chapter"), "unexpected renderer " + tab.getClass());
        float scale = fitted(pixels, tab.getWidth() - 2);
        fitted(mc.font.width(label("tabs.keys")), 52);
        check(!label("tabs.title." + index).isBlank() && !label("tabs.help").isBlank(), "missing tab help");
        click(mc, x + tab.getWidth() / 2, 37);
        for (int row = 0; row < 6; ++row) {
            var entry = JourneyLog.PAGES.get(index).get(row);
            String prefix = entry.key();
            var lines = mc.font.split(Component.translatable("guide.absmod.page." + entry.page()), 254);
            check(!lines.isEmpty() && lines.size() <= 9 && lines.stream().allMatch(line -> mc.font.width(line) <= 254),
                    "excerpt overflow " + entry.page());
            System.out.println("BOARD_EXCERPT tab=" + index + " row=" + row + " page=" + entry.page()
                    + " lines=" + lines.size());
            int stateWidth = mc.font.width(label(index == 0 ? "done" : "pending"));
            int statusRoom = Math.clamp(stateWidth, 24, 36);
            fitted(mc.font.width(label(prefix + ".name")), 77);
            fitted(mc.font.width(label(prefix + ".action")), 139 - statusRoom);
            fitted(stateWidth, statusRoom);
            String text = label(prefix + ".name") + " " + label(prefix + ".action") + " "
                    + label(index == 0 ? "done" : "pending");
            int y = screen.getGuiTop() + 53 + 23 * row;
            check(buttons.stream().anyMatch(b -> b.visible && b.active && b.getY() == y
                    && text.equals(b.getMessage().getString())), "wrong visible entry " + prefix);
        }
        System.out.println("BOARD_CHAPTER index=" + index + " x=" + x + " width=38 text=" + pixels
                + " inner=" + (tab.getWidth() - 2) + " scale=" + scale);
    }

    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static CommissionMenu menu(Minecraft mc) {
        return ((CommissionScreen) mc.screen).getMenu();
    }

    private static void tasks(ServerPlayer p, int mask) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        int actual = 0, vanilla = 0;
        for (int i = 0; i < TASKS.length; i++) {
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/commissions/" + TASKS[i]);
            var advancement = p.server.getAdvancements().get(id);
            if (p.getAdvancements().getOrStartProgress(advancement).isDone()) vanilla |= 1 << i;
            if (team.isCompleted(file.getQuest(OPEN + i))) actual |= 1 << i;
        }
        System.out.println("FIELD_RESULT vanilla=" + vanilla + " ftb=" + actual + " expected=" + mask);
        check(vanilla == mask && actual == mask, "unlock timing");
    }

    private static final String LEDGER = "absmod_commissions";

    private static CompoundTag board(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(LEDGER);
    }

    private void supplies(ServerPlayer p, boolean named) {
        var bag = p.getInventory();
        for (int i = 1; i < 36; ++i) bag.setItem(i, new ItemStack(Items.DIRT, 64));
        var fruit = item("dew_cherries", 5);
        if (named) fruit.set(DataComponents.CUSTOM_NAME, Component.literal("Keep these cherries"));
        bag.setItem(1, fruit);
        bag.setItem(2, new ItemStack(Items.BREAD, 4));
        bag.setItem(3, new ItemStack(Items.CHERRY_PLANKS, 16));
        bag.setItem(4, new ItemStack(Items.CHARCOAL, 4));
        bag.setItem(5, staff);
        bag.setItem(35, item("dew_cherries", 2));
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.PAPER, 2));
        p.inventoryMenu.broadcastChanges();
    }

    private static void open(Minecraft mc) {
        check(mc.screen == null && mc.player.getOffhandItem().is(Items.PAPER), "guide not ready");
        mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
    }

    private void partial(ServerPlayer p) {
        var menu = (CommissionMenu) p.containerMenu;
        check(menu.check(Route.KITCHEN) == Result.MISSING && menu.available(menu.offer(Route.KITCHEN).supplies().getFirst()) == 2,
                "named supplies were accepted");
        // 255 selects the 128th stamp. The first unused pair follows the 150th stamp.
        for (int action : new int[] {-1, 0, 11, 15, 17 + 4, 32, 47, 48, 127, 404, 405, Integer.MAX_VALUE})
            check(!menu.clickMenuButton(p, action), "invalid delivery " + action);
        check(p.getInventory().getItem(1).has(DataComponents.CUSTOM_NAME)
                        && p.getInventory().getItem(2).getCount() == 4 && p.getInventory().getItem(35).getCount() == 2,
                "failed order consumed items");
        supplies(p, false);
        menu.broadcastChanges();
    }

    private static void assertFull(ServerPlayer p) {
        var menu = (CommissionMenu) p.containerMenu;
        check(menu.result() == Result.SPACE && menu.completed(Route.KITCHEN) == 0, "not blocked by full inventory");
        check(p.getInventory().getItem(1).getCount() == 5 && p.getInventory().getItem(2).getCount() == 4,
                "cost lost when full");
        // Only the payment itself will make room. Use split stacks and preserve this named spare.
        p.getInventory().getItem(1).setCount(1);
        p.getInventory().getItem(2).setCount(2);
        var extra = item("dew_cherries", 32);
        extra.set(DataComponents.CUSTOM_NAME, Component.literal("Keep these cherries"));
        p.getInventory().setItem(7, extra);
        menu.broadcastChanges();
    }

    private static void assertPaid(ServerPlayer p) {
        var menu = (CommissionMenu) p.containerMenu;
        var inv = p.getInventory();
        check(menu.result() == Result.SUCCESS && menu.index(Route.KITCHEN) == 1, "delivery not complete");
        check(inv.countItem(Items.PINK_PETALS) == 6 && inv.countItem(Items.AMETHYST_SHARD) == 0, "wrong reward");
        check(inv.getItem(7).getCount() == 32 && inv.getItem(7).has(DataComponents.CUSTOM_NAME)
                && inv.getItem(35).isEmpty() && inv.countItem(Items.BREAD) == 0, "wrong cost");
        check(!menu.clickMenuButton(p, 1) && menu.completed(Route.KITCHEN) == 1, "replayed old selection");
        p.serverLevel().setDayTime(p.serverLevel().getDayTime() + 360000);
        menu.broadcastChanges();
        check(menu.seconds(Route.KITCHEN) > 590 && menu.seconds(Route.WORKSHOP) == 0, "daytime or shared timer");
    }

    private static void exchange(ServerPlayer p, Route route, int index) {
        var menu = (CommissionMenu) p.containerMenu;
        var order = menu.offer(route);
        var bag = p.getInventory();
        check(index == menu.index(route) && menu.seconds(route) == 0, "stale preview");
        for (int i = 1; i < 36; ++i) bag.setItem(i, ItemStack.EMPTY);
        int slot = 1;
        for (var material : order.supplies()) bag.setItem(slot++, material.stack());
        if (route == Route.HUNT) {
            check(menu.progress() == 0, "stale points");
            for (int i = 0; i < order.target(); ++i) CommissionLedger.onDefeat(p, 1, false);
        }
        menu.broadcastChanges();
        int before = menu.completed(route);
        boolean right = (index % 2) == 0;
        int button = menu.action(route, right);
        check(menu.clickMenuButton(p, button), "could not exchange " + order.name());
        check(!menu.clickMenuButton(p, button) && !menu.clickMenuButton(p, menu.action(route, !right)),
                "duplicate or early delivery");
        check(menu.completed(route) == before + 1 && menu.seconds(route) == 600, "schedule drift");
        var prize = order.reward(right).stack();
        check(ItemStack.matches(bag.getItem(1), prize) && bag.getItem(2).isEmpty(), "wrong payout " + order.name());
    }

    private static void rotate(ServerPlayer p, int from, int to) {
        var menu = (CommissionMenu) p.containerMenu;
        // Shorten only this test player's wait between rotations. Live game time remains untouched.
        for (int round = from; round < to; ++round) {
            for (var route : Route.values()) {
                board(p).putLong(route.key() + "_ready", 0L);
                menu.broadcastChanges();
                exchange(p, route, round);
            }
        }
        for (var route : Route.values())
            check(menu.index(route) == to % 6 && menu.completed(route) == to, "rotation " + route);
        check(p.getOffhandItem().is(Items.PAPER) && p.getOffhandItem().getCount() == 2, "paper changed");
        check(p.getMainHandItem().is(item("field_guide", 1).getItem()), "guide changed");
    }

    private void run(Minecraft mc, int tick) {
        switch (tick) {
            case 1 -> {
                for (int i = 1; i <= 256; ++i) {
                    if (i != 1 && i <= 112) continue;
                    var value = Component.translatable("guide.absmod.page." + i);
                    int count = mc.font.split(value, 114).size();
                    System.out.println("FIELD_RESULT page=" + i + " lines=" + count);
                    check(!value.getString().startsWith("guide.") && count <= 14, "page overflow " + i);
                }
                server(mc, this::setup);
            }
            case 19 -> server(mc, p -> {
                tasks(p, 0);
                cast(p, false);
            });
            case 25 -> server(mc, p -> {
                check(WeaponMastery.read(staff).points() == 1 && board(p).isEmpty(),
                        "a pre-board defeat should earn spirit without a hunt");
                supplies(p, true);
                p.setGameMode(GameType.CREATIVE);
            });
            case 31 -> open(mc);
            case 44 -> {
                check(menu(mc).check(Route.KITCHEN) == Result.SURVIVAL, "creative should preview");
                capture(mc, "01-preview");
                server(mc, p -> {
                    check(!p.containerMenu.clickMenuButton(p, 16) && board(p).isEmpty(), "creative delivery");
                    tasks(p, 0);
                });
                mc.screen.onClose();
            }
            case 50 -> server(mc, p -> p.setGameMode(GameType.SURVIVAL));
            case 57 -> open(mc);
            case 71 -> {
                capture(mc, "02-kitchen");
                server(mc, p -> {
                    tasks(p, 1);
                    partial(p);
                });
            }
            case 73 -> hovering = true;
            case 78 -> {
                capture(mc, "02-source");
                hovering = false;
                click(mc, 210, 160);
            }
            case 84 -> {
                capture(mc, "03-choice");
                server(mc, p -> check(p.getInventory().countItem(Items.BREAD) == 4, "selection consumed items"));
                click(mc, 231, 199);
            }
            case 95 -> {
                capture(mc, "04-no-space");
                server(mc, CommissionField::assertFull);
            }
            case 101 -> click(mc, 225, 160);
            case 106 -> click(mc, 237, 199);
            case 120 -> {
                capture(mc, "05-delivered");
                server(mc, p -> {
                    tasks(p, 3);
                    assertPaid(p);
                });
                click(mc, 144, 38);
            }
            case 126 -> click(mc, 77, 156);
            case 132 -> {
                capture(mc, "06-supply");
                click(mc, 235, 201);
            }
            case 148 -> {
                check(menu(mc).completed(Route.WORKSHOP) == 1, "second route");
                server(mc, p -> {
                    tasks(p, 7);
                    check(p.getInventory().countItem(Items.IRON_INGOT) == 3, "supply payout");
                });
                click(mc, 245, 36);
            }
            case 156 -> {
                capture(mc, "07-patrol");
                check(menu(mc).progress() == 0, "early progress");
                mc.screen.onClose();
            }
            case 167 -> server(mc, p -> {
                p.getInventory().setItem(5, ItemStack.EMPTY);
                p.setItemInHand(InteractionHand.OFF_HAND, staff);
                check(WeaponMastery.imprint(staff, 1, 2), "cannot set test art");
                cast(p, false);
            });
            case 201, 236 -> server(mc, p -> cast(p, false));
            case 249 -> server(mc, p -> {
                check(WeaponMastery.read(staff).points() == 4 && staff.getDamageValue() == 4, "hunt changed weapon spirit " + WeaponMastery.read(staff));
                check(board(p).getInt("HuntPoints") == 4, "missing art bonus");
                p.getInventory().setItem(5, staff);
                p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.PAPER, 2));
                p.inventoryMenu.broadcastChanges();
            });
            case 256 -> open(mc);
            case 268 -> click(mc, 249, 35);
            case 272 -> click(mc, 68, 165);
            case 277 -> {
                capture(mc, "08-earned");
                click(mc, 217, 198);
            }
            case 294 -> {
                capture(mc, "09-wait");
                server(mc, p -> {
                    tasks(p, 31);
                    check(p.getInventory().countItem(item("cherry_crystal", 1).getItem()) == 1, "wrong hunt reward");
                    CommissionLedger.onDefeat(p, 5, true);
                    check(!board(p).contains("HuntPoints"), "hunt scored while waiting");
                    rotate(p, 1, 3);
                });
            }
            case 306 -> server(mc, p -> {
                tasks(p, 31);
                p.setGameMode(GameType.ADVENTURE);
                rotate(p, 3, 6);
            });
            case 321 -> {
                server(mc, p -> tasks(p, 63));
                check(menu(mc).completed(Route.HUNT) == 6 && menu(mc).progress() == 0, "cycle reset");
                capture(mc, "10-cycle");
                click(mc, 240, 12);
            }
            case 328 -> {
                check(mc.screen instanceof CommissionScreen, "journal left the board");
                if (compact) check(mc.screen.width == 320 && mc.screen.height == 240, "wrong compact board");
                System.out.println("FIELD_LAYOUT " + mc.getLanguageManager().getSelected() + " " + mc.screen.width
                        + "x" + mc.screen.height + " compact=" + compact);
                check(JourneyLog.PAGES.size() == 25 && JourneyLog.PAGES.stream().allMatch(p -> p.size() == 6)
                        && JourneyLog.PAGES.stream().flatMap(List::stream).map(JourneyLog.Entry::advancement)
                                .distinct().count() == 150, "wrong personal stamp layout");
                chapter(mc, 0);
                int completed = 0;
                for (int page = 0; page < JourneyLog.PAGES.size(); ++page) {
                    for (int row = 0; row < 6; ++row) {
                        var state = menu(mc).stamp(page, row);
                        check(state != JourneyLog.Status.UNAVAILABLE, "missing entry " + page + "," + row);
                        if (state == JourneyLog.Status.EARNED) completed++;
                        check((page == 0) == (state == JourneyLog.Status.EARNED), "a personal stamp leaked");
                        var entry = JourneyLog.PAGES.get(page).get(row);
                        if (page >= 6) {
                            int tail = (page - 6) * 6 + row;
                            var expected = ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + LAST.get(tail));
                            check(entry.advancement().equals(expected) && entry.page() == (141 + tail + (page >= 9 ? 2 : 0)),
                                    "wrong final page " + tail);
                        }
                        var value = Component.translatable("guide.absmod.page." + entry.page());
                        check(!value.getString().isBlank() && !value.getString().startsWith("guide.absmod.page.")
                                && mc.font.split(value, 254).size() <= 9, "invalid extract " + entry.page());
                    }
                }
                check(completed == 6, "wrong stamp count " + completed);
                System.out.println("BOARD_STAMPS earned=6 entries=150 last=256");
                capture(mc, "13-personal");
                chapter(mc, 1);
            }
            case 337 -> {
                capture(mc, "14-echoes");
                chapter(mc, 2);
            }
            case 346 -> {
                capture(mc, "15-trials");
                click(mc, 137, 155);
            }
            case 356 -> {
                capture(mc, "16-extract");
                click(mc, 239, 201);
            }
            case 365 -> chapter(mc, 3);
            case 375 -> {
                capture(mc, "17-moments");
                click(mc, 110, 63);
            }
            case 383 -> {
                capture(mc, "18-tea");
                mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                check(mc.screen instanceof CommissionScreen, "escape closed the whole menu");
                chapter(mc, 4);
            }
            case 390 -> {
                capture(mc, "21-prospect");
                chapter(mc, 5);
            }
            case 396 -> {
                capture(mc, "22-triad");
                chapter(mc, 6);
            }
            case 402 -> {
                capture(mc, "23-journey");
                click(mc, 110, 63);
            }
            case 410 -> {
                capture(mc, "24-draw");
                click(mc, 239, 201);
            }
            case 417 -> click(mc, 110, 178);
            case 425 -> {
                capture(mc, "25-tide");
                mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                check(mc.screen instanceof CommissionScreen, "escape on last extract closed the whole menu");
                chapter(mc, 7);
            }
            case 433 -> {
                capture(mc, "26-solo");
                click(mc, 110, 63);
            }
            case 440 -> {
                capture(mc, "27-solo-clear");
                click(mc, 239, 201);
            }
            case 447 -> click(mc, 110, 109);
            case 454 -> {
                capture(mc, "28-solo-clean");
                click(mc, 239, 201);
            }
            case 461 -> click(mc, 110, 178);
            case 468 -> {
                capture(mc, "29-solo-end");
                mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                check(mc.screen instanceof CommissionScreen, "escape after end review");
                chapter(mc, 8);
            }
            case 475 -> {
                capture(mc, "30-patrol");
                click(mc, 110, 178);
            }
            case 482 -> {
                capture(mc, "31-patrol-complete");
                mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                check(mc.screen instanceof CommissionScreen, "escape after last patrol page");
                chapter(mc, 9);
            }
            case 489 -> {
                capture(mc, "32-encore");
                click(mc, 110, 178);
            }
            case 496 -> {
                capture(mc, "33-encore-relay");
                mc.screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
                check(mc.screen instanceof CommissionScreen, "escape after last rematch page");
                chapter(mc, 10);
            }
            case 503 -> {
                capture(mc, "34-field");
                click(mc, 110, 178);
            }
            case 510 -> {
                capture(mc, "35-field-end");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 63);
            }
            case 517 -> {
                capture(mc, "36-field-sample");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                check(visibleRows(mc), "escape after sampling excerpt");
                chapter(mc, 11);
            }
            case 524 -> {
                capture(mc, "37-step");
                click(mc, 110, 63);
            }
            case 531 -> {
                capture(mc, "38-first-step");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 538 -> {
                capture(mc, "39-follow-up");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                chapter(mc, 12);
            }
            case 545 -> {
                capture(mc, "40-guard");
                click(mc, 110, 63);
            }
            case 552 -> {
                capture(mc, "41-ready");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 559 -> {
                capture(mc, "42-steadfast");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                chapter(mc, 13);
            }
            case 566 -> {
                capture(mc, "43-picnic");
                click(mc, 110, 63);
            }
            case 573 -> {
                capture(mc, "44-share");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 580 -> {
                capture(mc, "45-album");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                chapter(mc, 14);
            }
            case 587 -> {
                capture(mc, "46-treasure");
                click(mc, 110, 63);
            }
            case 594 -> {
                capture(mc, "47-riddle");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 601 -> {
                capture(mc, "48-ending");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                chapter(mc, 15);
            }
            case 608 -> {
                capture(mc, "49-ranged");
                click(mc, 110, 63);
            }
            case 615 -> {
                capture(mc, "50-middle");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 622 -> {
                capture(mc, "51-reverse");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                chapter(mc, 16);
            }
            case 629 -> {
                capture(mc, "52-rhythm");
                click(mc, 110, 63);
            }
            case 636 -> {
                capture(mc, "53-tempo");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 643 -> {
                capture(mc, "54-reserve");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                chapter(mc, 17);
            }
            case 650 -> {
                capture(mc, "55-geology");
                click(mc, 110, 63);
            }
            case 657 -> {
                capture(mc, "56-first-ore");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 664 -> {
                capture(mc, "57-worlds");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                chapter(mc, 18);
            }
            case 671 -> {
                capture(mc, "58-reserve-art");
                click(mc, 110, 63);
            }
            case 678 -> {
                capture(mc, "59-fit");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 685 -> {
                capture(mc, "60-tide");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                chapter(mc, 19);
            }
            case 692 -> {
                capture(mc, "61-books");
                click(mc, 110, 63);
            }
            case 699 -> {
                capture(mc, "62-bind");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 706 -> {
                capture(mc, "63-bloom");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                chapter(mc, 20);
            }
            case 713 -> {
                capture(mc, "64-home");
                click(mc, 110, 63);
            }
            case 720 -> {
                capture(mc, "65-sample");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 727 -> {
                capture(mc, "66-encore");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                chapter(mc, 21);
            }
            case 734 -> {
                capture(mc, "67-tray");
                click(mc, 110, 63);
            }
            case 741 -> {
                capture(mc, "68-seed");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                click(mc, 110, 178);
            }
            case 748 -> {
                capture(mc, "69-harmony");
                checkKeys(mc);
                click(mc, 230, 12);
            }
            case 759 -> {
                capture(mc, "19-back");
                check(menu(mc).completed(Route.HUNT) == 6, "reading the journal had side effects");
                mc.screen.onClose();
            }
            case 774 -> quests = ClientQuestFile.openGui();
            case 782 -> quests.selectChapter(ClientQuestFile.getInstance().getChapter(0x1C4E810187B7DDC2L));
            case 789 -> quests.addZoom((16 - quests.getZoom()) / 4.0);
            case 795 -> quests.questPanel.scrollTo(-13, 1);
            case 810 -> capture(mc, "11-quests");
            case 817 -> quests.viewQuest(ClientQuestFile.getInstance().getQuest(OPEN + 3));
            case 835 -> capture(mc, "12-hunt-quest");
            case 848 -> {
                done = true;
                System.out.println("FIELD_PASS commission first=3 simulated=15 payments=18 ftb=6 tabs=3");
                mc.stop();
            }
        }
    }
}
