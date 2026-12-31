package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianKind;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

/** Only step synchronization uses local marker files. All input and game data use a loopback connection. */
final class EchoPartyTrial {
    static final String ALPHA = "PetalAlpha", BETA = "PetalBeta";
    static final String SESSION = System.getProperty("absfield.session", "");
    static final String MODE = System.getProperty("absfield.profile", "");
    static final Path BASE = Path.of("").toAbsolutePath().getParent();
    static final BlockPos ALTAR = new BlockPos(0, 159, 0), TRAY = new BlockPos(0, 90, 0);
    static final Vec3 CENTER = Vec3.atBottomCenterOf(ALTAR.above());

    enum Step {
        ASSIST, LION, SCORPION, PHOENIX, PREVIEW, CONFIRM, RECEIPT, PLAIN, SOW, RIPE, TINT, FIRST, SECOND, THIRD, PINK, END;

        boolean fight() { return ordinal() <= PHOENIX.ordinal(); }
        boolean harvest() { return this == PLAIN || this == PINK; }
        boolean garden() { return ordinal() >= SOW.ordinal() && ordinal() <= THIRD.ordinal(); }
        boolean brush() { return this == FIRST || this == SECOND || this == THIRD; }
        String tender() {
            return switch (this) {
                case SOW, THIRD -> ALPHA;
                case TINT, FIRST, SECOND -> BETA;
                default -> "-";
            };
        }
        GuardianKind kind() {
            return switch (this) {
                case ASSIST, LION -> GuardianKind.CINDER_LION;
                case SCORPION -> GuardianKind.MAGMA_SCORPION;
                case PHOENIX -> GuardianKind.EMBER_PHOENIX;
                default -> throw new IllegalStateException(name());
            };
        }
    }

    static final List<Step> STEPS = switch (MODE) {
        case "echo" -> List.of(Step.ASSIST, Step.LION, Step.SCORPION, Step.PHOENIX, Step.PREVIEW,
                Step.CONFIRM, Step.RECEIPT, Step.END);
        case "tray" -> List.of(Step.PLAIN, Step.PINK, Step.END);
        case "relay" -> List.of(Step.PLAIN, Step.SOW, Step.RIPE, Step.TINT, Step.FIRST, Step.SECOND, Step.THIRD,
                Step.PINK, Step.END);
        default -> throw new IllegalStateException("Unexpected mode " + MODE);
    };

    private EchoPartyTrial() {}

    static void check(boolean valid, String detail) {
        if (!valid) throw new AssertionError(detail);
    }

    static void validate(String actor) throws IOException {
        var cwd = Path.of("").toAbsolutePath();
        check(SESSION.matches("[0-9]{13}") && BASE.endsWith("build/season50/echoparty/" + SESSION)
                && cwd.toRealPath().equals(cwd) && cwd.getFileName().toString().equals(actor)
                && Integer.getInteger("absfield.port", 0) > 0, "Wrong session");
    }

    static void mark(Step step, String key) throws IOException {
        Files.createFile(BASE.resolve(step + "-" + key + ".ok"));
    }

    static boolean ready(Step step, String key) {
        return Files.isRegularFile(BASE.resolve(step + "-" + key + ".ok"));
    }

    static Item item(String key) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", key)).orElseThrow();
    }

    static Block block(String key) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", key)).orElseThrow();
    }
}
