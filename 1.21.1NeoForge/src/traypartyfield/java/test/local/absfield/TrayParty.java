package test.local.absfield;

import com.abyssredemption.absmod.garden.SpringCrystalTray;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Protocol of a disposable pair of actual clients. Marker files carry only synchronization signals. */
final class TrayParty {
    static final String A = "PetalAlpha", B = "PetalBeta";
    static final String SESSION = System.getProperty("absfield.session", "");
    static final Path BASE = Path.of("").toAbsolutePath().getParent();
    static final int[] TRAYS = {3, 5, 7, 9, 11, 13};
    static final String[] GOALS = {"spring_tray/seed", "spring_tray/chime", "spring_tray/harvest",
            "spring_tray/tint", "spring_tray/blossom", "spring_tray/harmony", "sounding/signal",
            "sounding/closer", "sounding/chord", "sounding/cradle", "sounding/cluster", "sounding/sow"};

    enum Action {
        SEED(2), TINT(3), BRUSH(4), LISTEN(5), PICK(8), IDLE(8);
        final int slot;
        Action(int slot) { this.slot = slot; }

        boolean matches(Player player) {
            var main = player.getMainHandItem();
            return player.getInventory().selected == slot && player.getOffhandItem().is(Items.STICK)
                    && switch (this) {
                case SEED -> main.is(Items.AMETHYST_SHARD);
                case TINT -> main.is(item("fragrant_cherry_blossom"));
                case BRUSH -> main.is(Items.BRUSH);
                case LISTEN -> main.is(Items.COPPER_INGOT);
                case PICK, IDLE -> main.isEmpty();
            };
        }
    }

    enum Step {
        LISTEN(1, Action.LISTEN, Action.IDLE, 0),
        SOW_A(3, Action.SEED, Action.SEED, -7),
        SOW_B(5, Action.SEED, Action.SEED, 7),
        SOW_C(7, Action.SEED), SOW_D(9, Action.SEED), SOW_E(11, Action.SEED), SOW_F(13, Action.SEED),
        GROW(3, Action.IDLE),
        PLAIN(3, Action.PICK),
        DYE(5, Action.TINT),
        FIRST(5, Action.BRUSH), SECOND(5, Action.BRUSH, Action.BRUSH, 7),
        THIRD(5, Action.BRUSH, Action.BRUSH, -7),
        PINK(5, Action.PICK, Action.PICK, 7),
        DYE_FIRST(7, Action.TINT, Action.PICK, 7),
        PICK_FIRST(9, Action.TINT, Action.PICK, -7),
        DYE_AGAIN(11, Action.TINT), SINGLE(11, Action.PICK),
        DYE_LATE(13, Action.TINT, Action.TINT, -7), LAST(13, Action.PICK),
        REJOIN(13, Action.IDLE), RETRY(13, Action.PICK), REPLANT(13, Action.SEED),
        END(13, Action.IDLE);

        final int x, offset;
        final Action alpha, beta;

        Step(int x, Action both) { this(x, both, both, 0); }
        Step(int x, Action alpha, Action beta, int offset) {
            this.x = x;
            this.alpha = alpha;
            this.beta = beta;
            this.offset = offset;
        }

        BlockPos pos() { return bank(x); }
        Action action(boolean first) { return first ? alpha : beta; }
        int waitTicks(boolean first) { return Math.max(0, first ? -offset : offset); }
        boolean held() { return alpha == Action.PICK && beta == Action.PICK; }
        boolean synchronizedUse() { return alpha == beta && alpha != Action.IDLE && offset == 0; }
    }

    private TrayParty() {}

    static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    static void validate(String actor) throws IOException {
        var cwd = Path.of("").toAbsolutePath();
        check(SESSION.matches("[0-9]{13}") && BASE.endsWith("build/season51/network/records/" + SESSION)
                && cwd.toRealPath().equals(cwd) && cwd.getFileName().toString().equals(actor)
                && Integer.getInteger("absfield.port", 0) > 0 && "trayparty".equals(System.getProperty("absfield.profile")),
                "Wrong local profile");
    }

    static void mark(Step step, String key) throws IOException {
        Files.createFile(BASE.resolve(step + "-" + key + ".ok"));
    }

    static boolean ready(Step step, String key) {
        return Files.isRegularFile(BASE.resolve(step + "-" + key + ".ok"));
    }

    static BlockPos bank(int x) { return new BlockPos(x, 100, 8); }
    static Item item(String key) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", key)).orElseThrow();
    }
    static Block block(String key) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", key)).orElseThrow();
    }

    static String crop(BlockState state) {
        if (!(state.getBlock() instanceof SpringCrystalTray)) return "cluster";
        return state.getValue(SpringCrystalTray.AGE) + "/" + (state.getValue(SpringCrystalTray.TINTED) ? 1 : 0)
                + "/" + state.getValue(SpringCrystalTray.NOTES) + "/" + state.getValue(SpringCrystalTray.FACING);
    }

    static String bag(Player p) {
        var bag = p.getInventory();
        return bag.countItem(Items.AMETHYST_SHARD) + "/" + bag.countItem(item("fragrant_cherry_blossom")) + "/"
                + bag.countItem(item("cherry_crystal")) + "/" + bag.getItem(4).getDamageValue();
    }
}
