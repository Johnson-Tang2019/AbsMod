package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import com.abyssredemption.absmod.cat.CatJournalMenu;
import com.abyssredemption.absmod.client.CatJournalScreen;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Files;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** One real exchange or a read-only restart. No simulated victory, rewards, inventory edits or tag writes. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class EchoRepeatField {
    private static final String PREFIX = "nether_echo.absmod.";
    private static final String TABLE = "absmod:nether_echoes";
    private static final List<String> GOALS = List.of("lion", "scorpion", "phoenix", "trio", "exchange", "repeat");
    private static final List<String> BOSSES = List.of("cinder_lion", "magma_scorpion", "ember_phoenix");
    private enum Phase { START, BAG, OPEN, OVERVIEW, PREVIEW, PAID, ITEMS, END }
    private final String world = System.getProperty("absmod.echoRepeat", "");
    private final String mode = System.getProperty("absmod.echoPhase", "");
    private final boolean trade = mode.equals("trade");
    private Phase phase = Phase.START;
    private int age, rendered = -1, previous = -1, receipts;
    private boolean loading, approved, done, bagRendered;

    public EchoRepeatField() {
        check(world.matches("absmod-echo-repeat-[0-9]{13}") && (trade || mode.equals("restart")), "Unknown test");
        NeoForge.EVENT_BUS.addListener(this::client);
        NeoForge.EVENT_BUS.addListener(this::notice);
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post event) -> {
            var screen = Minecraft.getInstance().screen;
            if (screen instanceof CatJournalScreen journal) rendered = journal.getMenu().containerId;
            if (screen instanceof InventoryScreen) bagRendered = true;
        });
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private static String label(String key, Object... values) {
        return Component.translatable(PREFIX + key, values).getString();
    }

    private void notice(ClientChatReceivedEvent.System event) {
        var text = event.getMessage();
        if (text.getContents() instanceof TranslatableContents message && message.getKey().startsWith(PREFIX)) {
            boolean match = text.getString().equals(label("received", 2));
            System.out.println("REPEAT_NOTICE type=" + message.getKey() + " overlay=" + event.isOverlay()
                    + " exact=" + match);
            receipts++;
        }
    }

    private static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static void items(Player p, boolean paid) {
        var bag = p.getInventory();
        check(bag.selected == 5 && id(p.getMainHandItem()).equals("absmod:field_guide"), "Unselected handbook");
        check(bag.getItem(4).is(Items.ECHO_SHARD) && bag.getItem(4).getCount() == (paid ? 2 : 1)
                && bag.getItem(4).getComponentsPatch().isEmpty(), "Unexpected echo stack");
        if (paid) check(p.getOffhandItem().isEmpty() && bag.getItem(7).isEmpty(), "Unexpected materials");
        else check(id(p.getOffhandItem()).equals("absmod:rose_gold_ingot") && p.getOffhandItem().getCount() == 1
                && p.getOffhandItem().getComponentsPatch().isEmpty() && bag.getItem(7).is(Items.AMETHYST_SHARD)
                && bag.getItem(7).getCount() == 4 && bag.getItem(7).getComponentsPatch().isEmpty(), "Supply changed");
    }

    private static void audit(ServerPlayer p, boolean paid, String point) {
        check(p.isAlive() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Expected survival");
        items(p, paid);
        CompoundTag saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var table = saved.getCompound(TABLE);
        for (String field : List.of("schema", "mask", "rounds"))
            check(table.contains(field, Tag.TAG_INT), "Bad integer " + field);
        check(table.getInt("schema") == 1 && table.getInt("mask") == (paid ? 0 : 7)
                && table.getInt("rounds") == (paid ? 2 : 1), "Wrong round " + table);
        for (String boss : BOSSES)
            check(saved.getCompound("absmod:guardian_reviews").getCompound(boss).getInt("wins") == 2,
                    "Missing second win " + boss);
        var team = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
        check(team.getTeamId().equals(p.getUUID()), "Wrong team");
        int credits = 0;
        for (int i = 0; i < GOALS.size(); i++) {
            var key = ResourceLocation.parse("absmod:progression/nether_echoes/" + GOALS.get(i));
            var goal = p.server.getAdvancements().get(key);
            boolean earned = i < 5 || paid;
            check(goal != null && p.getAdvancements().getOrStartProgress(goal).isDone() == earned
                    && team.getCompletedTime(0x56D0715C110000D9L + i).isPresent() == earned
                    && team.getProgress(0x56D0715C220000D9L + i) == (earned ? 1 : 0), "Bad credit " + key);
            if (earned) credits |= 1 << i;
        }
        for (var e : p.serverLevel().getAllEntities())
            check(!(e instanceof ItemEntity drop) || !drop.getItem().is(Items.ECHO_SHARD), "Dropped echo");
        System.out.println("REPEAT_STATE point=" + point + " owner=" + p.getUUID() + " mask=" + table.getInt("mask")
                + " rounds=" + table.getInt("rounds") + " credits=" + credits + " echo=" + p.getInventory().getItem(4).getCount()
                + " gold=" + p.getOffhandItem().getCount() + " amethyst=" + p.getInventory().getItem(7).getCount()
                + " xp=" + p.totalExperience);
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> check) {
        var game = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        game.submit(() -> check.accept(game.getPlayerList().getPlayer(uuid))).join();
    }

    private void open(Minecraft mc) throws Exception {
        var base = mc.gameDirectory.toPath().toRealPath();
        var save = base.resolve("saves").resolve(world);
        check(base.endsWith("build/season50/echo-repeat/" + world.substring(world.length() - 13))
                && save.toRealPath().equals(save) && Files.isRegularFile(base.resolve("source.json"))
                && Files.isRegularFile(save.resolve("level.dat")) && "zh_cn".equals(mc.getLanguageManager().getSelected()),
                "Expected a closed QA copy in Chinese");
        loading = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("Cannot load copy"); });
    }

    private void client(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Visible client");
            if (!loading && mc.screen instanceof TitleScreen) open(mc);
            if (loading && !approved && mc.screen instanceof BackupConfirmScreen prompt) {
                approved = true;
                var label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                prompt.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(button -> label.equals(button.getMessage().getString())).findFirst().orElseThrow().onPress();
                return;
            }
            var game = mc.getSingleplayerServer();
            if (game == null || mc.player == null || mc.level == null || mc.player.tickCount < 75) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && mc.player.isAlive(), "Expected one owner");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            check(++age < 180, "Timeout " + mc.screen);
            step(mc);
        } catch (Throwable problem) {
            done = true;
            System.out.println("REPEAT_FAIL phase=" + phase + " age=" + age + " " + problem);
            problem.printStackTrace();
            mc.stop();
        }
    }

    private void next(Phase to) {
        phase = to;
        age = 0;
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void step(Minecraft mc) {
        var player = mc.player;
        switch (phase) {
            case START -> {
                if (mc.screen != null) return;
                server(mc, p -> audit(p, !trade, "loaded"));
                items(player, !trade);
                player.setXRot(-72);
                KeyMapping.click(mc.options.keyInventory.getKey());
                next(Phase.BAG);
            }
            case BAG, ITEMS -> {
                if (age < 8 || !bagRendered || !(mc.screen instanceof InventoryScreen screen)) return;
                boolean paid = phase == Phase.ITEMS || !trade;
                items(player, paid);
                shot(mc, phase == Phase.ITEMS ? "paid" : trade ? "before" : "restart");
                screen.onClose();
                bagRendered = false;
                next(paid ? Phase.END : Phase.OPEN);
            }
            case OPEN -> {
                if (age < 8) return;
                check(mc.screen == null && !player.isShiftKeyDown() && mc.hitResult.getType() == HitResult.Type.MISS,
                        "Incorrect opening gesture");
                check(mc.gameMode.useItem(player, InteractionHand.MAIN_HAND).consumesAction(), "Book rejected");
                next(Phase.OVERVIEW);
            }
            case OVERVIEW, PREVIEW -> {
                if (age < 6 || !(mc.screen instanceof CatJournalScreen screen)
                        || rendered != screen.getMenu().containerId || rendered == previous) return;
                String tab = phase == Phase.PREVIEW ? "preview" : "overview";
                int menu = rendered;
                server(mc, p -> {
                    check(p.containerMenu instanceof CatJournalMenu && p.containerMenu.containerId == menu, "Stale menu");
                    audit(p, false, tab);
                });
                var title = screen.getTitle().getSiblings();
                var button = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList().get(4);
                check(screen.width == 480 && screen.height == 360 && title.size() == 4
                        && title.get(0).getString().equals(label("title", label("tab." + tab)))
                        && title.get(1).getString().equals(label("summary", 3, 1))
                        && title.get(2).getSiblings().get(4).getSiblings().get(2).getString().equals(label("status.success"))
                        && button.getMessage().getString().equals(label(tab.equals("preview") ? "confirm" : "tab.preview"))
                        && button.active, "Wrong trade prompt");
                shot(mc, tab);
                int x = button.getX() + 25, y = button.getY() + 8;
                check(screen.mouseClicked(x, y, 0), "Rejected button");
                screen.mouseReleased(x, y, 0);
                if (phase == Phase.PREVIEW) mc.gameMode.handleInventoryButtonClick(menu, 9);
                System.out.println("REPEAT_CLICK page=" + tab + " menu=" + menu + " id=9 duplicate=" + (phase == Phase.PREVIEW));
                previous = menu;
                next(phase == Phase.PREVIEW ? Phase.PAID : Phase.PREVIEW);
            }
            case PAID -> {
                if (age < 25) return;
                check(mc.screen == null && player.containerMenu == player.inventoryMenu, "Menu remained open");
                server(mc, p -> audit(p, true, "confirmed"));
                items(player, true);
                KeyMapping.click(mc.options.keyInventory.getKey());
                next(Phase.ITEMS);
            }
            case END -> {
                if (age < 30) return;
                check(mc.screen == null && receipts == (trade ? 1 : 0), "Unexpected exchange receipt");
                items(player, true);
                server(mc, p -> audit(p, true, "closing"));
                done = true;
                System.out.println("REPEAT_PASS mode=" + mode + " owner=" + player.getUUID());
                mc.stop();
            }
        }
    }
}
