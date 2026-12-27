package test.local.absfield;

import static test.local.absfield.PatrolAudit.HOME;
import static test.local.absfield.PatrolAudit.WORLDS;
import static test.local.absfield.PatrolAudit.item;
import static test.local.absfield.PatrolField.check;

import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Read the vanilla screen and independent personal records, without calling the production page builder. */
final class PatrolBook {
    private static final String KEYS = "patrol_log.absmod.";
    private static final List<String> REALMS = List.of("overworld", "nether", "end");
    private static final List<String> DIRECTIONS = List.of("north", "east", "south", "west");
    private static final List<String> CLASSES = List.of("blade", "bow", "staff", "gun");
    private ItemStack guide, lamp, client;
    private String records;
    private int current, distance;

    void before(ServerPlayer p) {
        check(p.getInventory().selected == 7 && p.getMainHandItem().is(item("field_guide"))
                && p.getOffhandItem().is(item("cherry_blossom_lantern")) && !p.isShiftKeyDown(), "Wrong guide hands");
        guide = p.getMainHandItem().copy();
        lamp = p.getOffhandItem().copy();
        current = WORLDS.indexOf(p.level().dimension());
        records = PatrolAudit.records(p);
        distance = (int)Math.ceil(Math.sqrt(p.blockPosition().distSqr(HOME)));
    }

    void hand(Minecraft mc, boolean first) {
        var stack = mc.player.getMainHandItem();
        if (first) client = stack.copy();
        check(ItemStack.matches(guide, stack) && ItemStack.matches(client, stack)
                && ItemStack.matches(lamp, mc.player.getOffhandItem()), "Predicted inventory write");
    }

    void after(ServerPlayer p) {
        check(ItemStack.matches(guide, p.getMainHandItem()) && ItemStack.matches(lamp, p.getOffhandItem())
                && records.equals(PatrolAudit.records(p)), "Opening the journal changed the player's items or ledger");
    }

    private static void collect(Component text, List<TranslatableContents> found) {
        if (text.getContents() instanceof TranslatableContents key) found.add(key);
        for (var child : text.getSiblings()) collect(child, found);
    }

    private static void includes(List<TranslatableContents> labels, String name) {
        check(labels.stream().anyMatch(k -> k.getKey().equals(KEYS + name)), "Missing journal text " + name);
    }

    private void realm(int n, List<TranslatableContents> labels, String value) {
        includes(labels, REALMS.get(n));
        String sides = records.split("/")[n];
        if (sides.equals("....")) {
            includes(labels, "idle");
            includes(labels, "start");
            return;
        }
        int count = (int)sides.chars().filter(c -> c != '-').count();
        check(value.contains(count + "/3"), "Wrong patrol count " + value);
        if (n == current) {
            check(labels.stream().anyMatch(k -> k.getKey().equals(KEYS + "distance") && k.getArgs().length == 1
                    && k.getArgs()[0].toString().equals(Integer.toString(distance))), "Wrong distance " + value);
        } else {
            includes(labels, "away");
            check(labels.stream().noneMatch(k -> k.getKey().equals(KEYS + "distance")), "Remote range leak");
        }
        var actual = labels.stream().map(TranslatableContents::getKey).filter(k -> k.startsWith("patrol.absmod.")
                || k.equals(KEYS + "unused") || k.equals(KEYS + "open")).toList();
        var expected = new ArrayList<String>();
        for (int i = 0; i < 4; ++i) {
            expected.add("patrol.absmod.direction." + DIRECTIONS.get(i));
            int role = "BASG".indexOf(sides.charAt(i));
            expected.add(role < 0 ? KEYS + (count == 3 ? "unused" : "open") : "patrol.absmod.role." + CLASSES.get(role));
        }
        check(expected.equals(actual), "Wrong journal marks " + actual);
        if (count == 3) {
            includes(labels, switch ((int)sides.chars().filter(c -> c != '-').distinct().count()) {
                case 1 -> "focus";
                case 3 -> "relay";
                default -> "mixed";
            });
            includes(labels, n == current && distance <= 3 ? "report" : "return");
        } else {
            includes(labels, "remaining");
            includes(labels, "range");
        }
    }

    void read(Minecraft mc, String label) {
        hand(mc, false);
        var screen = (GuideBookAccessor) mc.screen;
        var pages = screen.absmod$getBook().pages();
        check(screen.absmod$getPage() == 0 && pages.size() == 6, "Wrong journal " + label);
        int height = 0;
        for (int i = 0; i < 6; ++i) {
            var page = pages.get(i);
            var value = page.getString();
            var keys = new ArrayList<TranslatableContents>();
            collect(page, keys);
            var lines = mc.font.split(page, 114);
            int width = lines.stream().mapToInt(mc.font::width).max().orElseThrow();
            height = Math.max(height, lines.size());
            check(width <= 114 && lines.size() <= 14 && !value.isBlank() && !value.contains(".absmod.")
                    && !value.contains("%s") && !value.contains("$s") && !value.contains("\ufffd"),
                    "Bad field journal " + label + " page=" + (i + 1) + " lines=" + lines.size() + " width=" + width
                            + " " + value.replace('\n', '|'));
            if (i == 0) {
                includes(keys, "title");
                check(value.contains("> " + Component.translatable(KEYS + REALMS.get(current)).getString()),
                        "Wrong active realm");
            } else if (i < 4) realm(i - 1, keys, value);
            else includes(keys, i == 4 ? "rules.body" : "restart.body");
        }
        System.out.println("PATROL_BOOK " + label + " realm=" + current + " distance=" + distance + " notes="
                + records + " pages=6 maxLines=" + height);
    }

    static void click(Minecraft mc, int target) {
        var screen = (BookViewScreen) mc.screen;
        int left = (screen.width - 192) / 2 + 36;
        for (int y = 34; y < 158; y += 9) for (int x = left; x < left + 114; x += 2) {
            var style = screen.getClickedComponentStyleAt(x, y);
            var action = style == null ? null : style.getClickEvent();
            if (action != null && action.getAction() == ClickEvent.Action.CHANGE_PAGE
                    && action.getValue().equals(Integer.toString(target)) && screen.mouseClicked(x, y, 0)) {
                screen.mouseReleased(x, y, 0);
                check(((GuideBookAccessor) screen).absmod$getPage() + 1 == target, "Wrong link " + target);
                System.out.println("PATROL_LINK " + target);
                return;
            }
        }
        throw new AssertionError("Missing link to " + target);
    }
}
