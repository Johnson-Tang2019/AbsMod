package test.local.absfield;

import com.abyssredemption.absmod.combat.TechniqueJournal;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import com.abyssredemption.absmod.network.TechniqueJournalPayload;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** The technique fight already produced these scores. Read one live book without granting or resetting anything. */
final class TechniqueBookProbe {
    private static final String KEY = "technique_book.absmod.";
    private static final List<String> ROLES = List.of("blade", "bow", "staff", "gun");
    private static final List<String> GOALS = List.of("start", "repeat", "blade", "bow", "staff", "relay");
    private static final int SLOT = 7;
    private static final AtomicInteger WRITTEN = new AtomicInteger();
    private static int stage, wait, timeout, page, pending, maxLines;
    private static int quietTicks, notifications;
    private static TechniqueJournalPayload snapshot;
    private static CompoundTag ledger;
    private static ItemStack guide, feather;

    private TechniqueBookProbe() {}

    private static void check(boolean yes, String message) {
        if (!yes) throw new AssertionError(message);
    }

    private static void place(ServerPlayer p) {
        var bag = p.getInventory();
        check(!p.server.isPublished() && p.server.getPlayerCount() == 1
                && p.server.getWorldData().getLevelName().matches("absmod-technique-[0-9]+")
                && bag.getItem(SLOT).isEmpty() && p.getOffhandItem().isEmpty(), "Expected free test slots");
        // Face away from the stationary target on the existing technique platform.
        p.teleportTo(p.serverLevel(), .5, 204, -7.5, Set.of(), 180, -32);
        var book = BuiltInRegistries.ITEM.getOptional(Petalweaver.id("field_guide")).orElseThrow();
        guide = book.getDefaultInstance();
        feather = new ItemStack(Items.FEATHER);
        bag.setItem(SLOT, guide.copy());
        p.setItemInHand(InteractionHand.OFF_HAND, feather.copy());
        p.inventoryMenu.broadcastFullState();
    }

    private static void hands(Player p) {
        check(p.getInventory().selected == SLOT && !p.isShiftKeyDown() && p.onGround()
                && ItemStack.matches(p.getMainHandItem(), guide) && ItemStack.matches(p.getOffhandItem(), feather),
                "Wrong book hands or item mutation");
    }

    private static int trend(int position, int last, int old) {
        if (old == -1) return 0;
        if (last == old) return 2;
        return (last < old) == (position == 0 || position == 3) ? 1 : 3;
    }

    private static void inspect(ServerPlayer p, boolean first) {
        hands(p);
        var rows = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getCompound("absmod:technique_records");
        var card = TechniqueJournal.snapshot(p);
        check(card.available() && card.knownMask() == 63 && card.slot() == SLOT
                && (card.passedMask() & 7) == 7 && card.dimension().equals(p.level().dimension().location()),
                "Incomplete scorecard");
        for (int i = 0; i < 4; i++) {
            var row = rows.getCompound(ROLES.get(i));
            var entry = card.entries().get(i);
            if (row.isEmpty()) {
                check(i == 3 && entry.count() == 0 && entry.last() == -1 && entry.best() == -1, "Missing role " + i);
            } else {
                check(row.size() == 5 && entry.count() == row.getInt("count")
                        && entry.last() == row.getInt("last") && entry.best() == row.getInt("best")
                        && entry.lastTrend() == trend(i, entry.last(), row.getInt("previous"))
                        && entry.bestTrend() == trend(i, entry.last(), row.getInt("prior_best")), "Bad score " + i);
            }
        }
        int earned = 0;
        for (int i = 0; i < GOALS.size(); i++) {
            var holder = p.server.getAdvancements().get(Petalweaver.id("progression/technique_encore/" + GOALS.get(i)));
            if (p.getAdvancements().getOrStartProgress(holder).isDone()) earned |= 1 << i;
        }
        check(card.earnedMask() == earned, "Different personal mark count");
        if (first) {
            snapshot = card;
            ledger = rows.copy();
        } else {
            check(ledger.equals(rows) && snapshot.earnedMask() == earned && snapshot.passedMask() == card.passedMask()
                    && snapshot.activeMask() == card.activeMask() && snapshot.remainingTicks() >= card.remainingTicks()
                    && snapshot.entries().equals(card.entries()), "Reading changed scores, relay or marks");
        }
    }

    private static String text(String name, Object... args) {
        var value = Component.translatable(KEY + name, args).getString();
        check(!value.contains(".absmod."), "Missing " + name);
        return value;
    }

    private static void read(Minecraft mc) {
        var screen = (GuideBookAccessor)mc.screen;
        var pages = screen.absmod$getBook().pages();
        check(pages.size() == 8 && screen.absmod$getPage() == 0, "Wrong technique journal");
        for (int i = 0; i < 8; i++) {
            var component = pages.get(i);
            var lines = mc.font.split(component, 114);
            int width = lines.stream().mapToInt(mc.font::width).max().orElseThrow();
            var value = component.getString();
            maxLines = Math.max(maxLines, lines.size());
            System.out.println("TECH_JOURNAL_FIT page=" + (i + 1) + " lines=" + lines.size() + " width=" + width
                    + " text=" + value.replace('\n', '|'));
            check(width <= 114 && lines.size() <= 14 && !value.isBlank() && !value.contains(".absmod.")
                    && !value.contains("%s") && !value.contains("$s") && !value.contains("\ufffd"),
                    "Clipped or untranslated technique page " + (i + 1));
            if (i == 0) check(value.contains(text("title")) && value.contains(text("pick")), "Wrong index");
            else if (i <= 4) {
                var score = snapshot.entries().get(i - 1);
                var unit = i == 1 || i == 4 ? "ticks" : "blocks";
                check(value.contains(text("how." + ROLES.get(i - 1))), "Wrong trial instructions");
                if (score.count() == 0) check(i == 4 && value.contains(text("empty")), "Missing optional rifle entry");
                else {
                    check(value.contains(text("runs", score.count()))
                            && value.contains(text("last", text(unit, score.last())))
                            && value.contains(text("best", text(unit, score.best())))
                            && value.contains(text("previous." + score.lastTrend())), "Wrong result " + i);
                    if (score.bestTrend() == 1 || score.bestTrend() == 2)
                        check(value.contains(text(score.bestTrend() == 1 ? "record" : "equal")), "Wrong best trend");
                }
            } else if (i == 5) {
                int count = Integer.bitCount(snapshot.activeMask());
                check(value.contains(count + "/3") && value.contains(text("relay_help")), "Wrong current relay");
                if (count == 0) check(value.contains(text("idle")), "Phantom relay");
            } else if (i == 6) {
                for (int n = 0; n < GOALS.size(); n++) {
                    String prefix = (snapshot.earnedMask() & (1 << n)) != 0 ? "+ " : "- ";
                    check(value.contains(prefix + text("goal." + GOALS.get(n))), "Wrong personal mark " + n);
                }
            } else check(value.contains(text("help")), "Missing rules");
        }
    }

    private static void click(Minecraft mc, int target) {
        var screen = (BookViewScreen) mc.screen;
        int left = (screen.width - 192) / 2 + 36;
        for (int y = 34; y < 158; y += 9) for (int x = left; x < left + 114; x += 2) {
            var style = screen.getClickedComponentStyleAt(x, y);
            var action = style == null ? null : style.getClickEvent();
            if (action != null && action.getAction() == ClickEvent.Action.CHANGE_PAGE
                    && action.getValue().equals(Integer.toString(target)) && screen.mouseClicked(x, y, 0)) {
                screen.mouseReleased(x, y, 0);
                check(((GuideBookAccessor) screen).absmod$getPage() + 1 == target, "Wrong link " + target);
                System.out.println("TECH_JOURNAL_LINK " + target);
                return;
            }
        }
        throw new AssertionError("Missing link to " + target);
    }

    // FTB quest notifications use both vanilla queues. Let them finish normally before reading the book.
    private static boolean unobstructed(Minecraft mc) {
        int count = 0;
        try {
            for (String name : List.of("visible", "queued")) {
                var field = ToastComponent.class.getDeclaredField(name);
                field.setAccessible(true);
                count += ((Collection<?>) field.get(mc.getToasts())).size();
            }
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Cannot inspect notification queues", error);
        }
        notifications = Math.max(notifications, count);
        return count == 0;
    }

    private static void frame(RenderFrameEvent.Post event) {
        if (pending == 0) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || !(mc.screen instanceof BookViewScreen) || !unobstructed(mc)) return;
        check(((GuideBookAccessor)mc.screen).absmod$getPage() + 1 == pending, "Screenshot on the wrong page");
        Screenshot.grab(mc.gameDirectory, "journal-" + pending + ".png", mc.getMainRenderTarget(),
                ignored -> WRITTEN.incrementAndGet());
        pending = 0;
    }

    static boolean tick(Minecraft mc, ServerPlayer p) {
        check(++timeout < 1800, "Technique book timeout in " + stage);
        if (mc.getOverlay() != null || pending > 0 || wait-- > 0) return false;
        switch (stage) {
            case 0 -> {
                NeoForge.EVENT_BUS.addListener(TechniqueBookProbe::frame);
                if (mc.screen != null) mc.screen.onClose();
                mc.options.keyAttack.setDown(false);
                mc.options.keyShift.setDown(false);
                mc.options.keyUse.setDown(false);
                p.server.submit(() -> place(p)).join();
                wait = 12;
            }
            case 1 -> {
                KeyMapping.click(mc.options.keyHotbarSlots[SLOT].getKey());
                wait = 12;
            }
            case 2 -> {
                quietTicks = unobstructed(mc) ? quietTicks + 1 : 0;
                if (quietTicks < 12) return false;
                System.out.println("TECH_JOURNAL_CLEAR peak=" + notifications + " waitingTicks=" + timeout);
                hands(mc.player);
                check(mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS && mc.screen == null,
                        "Technique book requires free air");
                p.server.submit(() -> inspect(p, true)).join();
                KeyMapping.click(mc.options.keyUse.getKey());
                wait = 8;
            }
            case 3 -> {
                if (!(mc.screen instanceof BookViewScreen)) return false;
                check(mc.screen.width == 320 && mc.screen.height == 240, "Expected compact GUI");
                hands(mc.player);
                read(mc);
                pending = page = 1;
                wait = 4;
            }
            case 4 -> {
                if (page > 1) click(mc, 1);
                wait = 3;
                if (page == 8) {
                    stage = 6;
                    return false;
                }
            }
            case 5 -> {
                click(mc, ++page);
                pending = page;
                wait = 4;
                stage = 4;
                return false;
            }
            case 6 -> {
                hands(mc.player);
                mc.screen.onClose();
                wait = 12;
            }
            case 7 -> {
                if (WRITTEN.get() != 8) return false;
                check(mc.screen == null, "Technique book still open");
                hands(mc.player);
                p.server.submit(() -> inspect(p, false)).join();
                System.out.println("TECH_JOURNAL_PASS pages=8 maxLines=" + maxLines + " links=14 shots=8 mask="
                        + snapshot.earnedMask() + " active=" + snapshot.activeMask() + " locale="
                        + mc.getLanguageManager().getSelected());
                return true;
            }
            default -> throw new IllegalStateException("Unexpected book state");
        }
        ++stage;
        return false;
    }
}
