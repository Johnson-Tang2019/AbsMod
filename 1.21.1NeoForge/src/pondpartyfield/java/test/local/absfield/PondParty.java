package test.local.absfield;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Loopback protocol. Markers only indicate when to perform client actions. */
final class PondParty {
    static final String A = "PetalAlpha", B = "PetalBeta";
    static final String SESSION = System.getProperty("absfield.session", "");
    static final Path ROOT = Path.of("").toAbsolutePath().getParent();
    static final BlockPos HEATER = new BlockPos(8, 98, 8);
    static final String[] GOALS = {"cast", "catch", "lantern", "pair", "steam", "gift"};

    enum Step {
        JOIN,
        CAST_A,
        DENY_FIRST,
        DENY_REPEAT,
        CAST_B,
        START,
        REJOIN,
        SERVE,
        RETRY,
        RETRY_AGAIN,
        RECAST_B,
        NEW_START,
        NEW_SERVE,
        END;

        boolean fish() {
            return this == CAST_A || this == CAST_B || this == RECAST_B;
        }

        boolean holdBowl() {
            return switch (this) {
                case DENY_FIRST,
                        DENY_REPEAT,
                        START,
                        SERVE,
                        RETRY,
                        RETRY_AGAIN,
                        NEW_START,
                        NEW_SERVE ->
                        true;
                default -> false;
            };
        }

        boolean act(boolean alpha) {
            return switch (this) {
                case CAST_A -> alpha;
                case DENY_FIRST, DENY_REPEAT, CAST_B, RECAST_B, NEW_START, NEW_SERVE -> !alpha;
                case START, SERVE, RETRY, RETRY_AGAIN -> true;
                default -> false;
            };
        }
    }

    static void check(boolean ok, String detail) {
        if (!ok) throw new IllegalStateException(detail);
    }

    static void validate(String who) throws IOException {
        var cwd = Path.of("").toAbsolutePath();
        check(
                SESSION.matches("[0-9]{13}")
                        && ROOT.endsWith("build/season53/network/records/" + SESSION)
                        && cwd.toRealPath().equals(cwd)
                        && cwd.getFileName().toString().equals(who)
                        && Integer.getInteger("absfield.port", 0) > 0
                        && "pondparty".equals(System.getProperty("absfield.profile")),
                "Use a fresh local network test");
    }

    static void mark(Step step, String action) throws IOException {
        Files.createFile(ROOT.resolve(step + "-" + action + ".ok"));
    }

    static boolean ready(Step step, String action) {
        return Files.isRegularFile(ROOT.resolve(step + "-" + action + ".ok"));
    }

    static Item lamp() {
        return BuiltInRegistries.ITEM
                .getOptional(ResourceLocation.parse("absmod:cherry_blossom_lantern"))
                .orElseThrow();
    }

    static boolean edible(Item item) {
        return item == Items.COD || item == Items.SALMON;
    }

    static String bag(Player p) {
        var bag = p.getInventory();
        return bag.countItem(Items.COD)
                + "/"
                + bag.countItem(Items.SALMON)
                + "/"
                + bag.countItem(Items.COOKED_COD)
                + "/"
                + bag.countItem(Items.COOKED_SALMON)
                + "/"
                + bag.countItem(Items.BOWL)
                + "/"
                + bag.countItem(lamp())
                + "/"
                + bag.getItem(0).getDamageValue();
    }
}
