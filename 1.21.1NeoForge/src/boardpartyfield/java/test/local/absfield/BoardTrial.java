package test.local.absfield;

import com.abyssredemption.absmod.block.MilkshakeTrayBlock;
import com.abyssredemption.absmod.commission.Commission.Route;
import com.abyssredemption.absmod.commission.CommissionMenu;
import com.abyssredemption.absmod.commission.JourneyLog;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Disk files are barriers only. Inventory, menu actions, attacks and page states use the game's own connection. */
final class BoardTrial {
    static final String ALPHA = "PetalAlpha", BETA = "PetalBeta";
    static final String SESSION = System.getProperty("absfield.session", "");
    static final boolean REOPEN = "reopen".equals(System.getProperty("absfield.profile"));
    static final String RUN = REOPEN ? "reopen" : "initial";
    static final Path FOLDER = Path.of("").toAbsolutePath().getParent();
    static final BlockPos TABLE = new BlockPos(1, 90, 0);

    enum Step {
        OPEN, PREVIEW, KITCHEN, WORKSHOP, CLOSE, A1, A2, A3, A4, B1, RETURN, HUNT,
        JOURNEY, DETAIL, LEAVE, TABLE_READY, TAKE, SIP, REPLAY, EARLY, FINISH;

        boolean cast() { return ordinal() >= A1.ordinal() && ordinal() <= B1.ordinal(); }
        int expected() { return this == B1 ? 1 : ordinal() - A1.ordinal() + 1; }
    }

    static final List<Step> STEPS = REOPEN
            ? List.of(Step.OPEN, Step.REPLAY, Step.EARLY, Step.JOURNEY, Step.DETAIL, Step.LEAVE, Step.FINISH)
            : List.of(Step.OPEN, Step.PREVIEW, Step.KITCHEN, Step.WORKSHOP, Step.CLOSE, Step.A1, Step.A2,
                    Step.A3, Step.A4, Step.B1, Step.RETURN, Step.HUNT, Step.JOURNEY, Step.DETAIL, Step.LEAVE,
                    Step.TABLE_READY, Step.TAKE, Step.SIP, Step.FINISH);

    static void check(boolean valid, String detail) {
        if (!valid) throw new AssertionError(detail);
    }

    static void validate(String actor) {
        check(SESSION.matches("[0-9]+") && FOLDER.getFileName().toString().equals(SESSION)
                && FOLDER.getParent().getFileName().toString().equals("boardparty")
                && Path.of("").toAbsolutePath().getFileName().toString().equals(actor)
                && RUN.equals(System.getProperty("absfield.profile")), "wrong test directory");
    }

    private static Path signal(String actor, Step stage) {
        return FOLDER.resolve(RUN + "-" + stage.name() + "-" + actor + ".ok");
    }

    static void mark(String actor, Step stage) throws IOException {
        Files.createFile(signal(actor, stage));
    }

    static boolean ready(String actor, Step stage) {
        return Files.exists(signal(actor, stage));
    }

    static ItemStack item(String name, int count) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(
                ResourceLocation.fromNamespaceAndPath("absmod", name)).orElseThrow(), count);
    }

    static ItemStack paper(boolean alpha) {
        var stack = new ItemStack(Items.PAPER, alpha ? 2 : 7);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(alpha ? ALPHA : BETA));
        return stack;
    }

    static int stamps(CommissionMenu menu) {
        int flags = 0;
        for (int row = 0; row < 6; ++row) {
            var state = menu.stamp(0, row);
            check(state != JourneyLog.Status.UNAVAILABLE, "missing stamp " + row);
            if (state == JourneyLog.Status.EARNED) flags |= 1 << row;
        }
        return flags;
    }

    static void journal(CommissionMenu menu, boolean alpha) {
        check(stamps(menu) == (alpha ? 31 : 3) && menu.progress() == (alpha ? 0 : 1), "wrong journal owner");
        for (var route : Route.values()) {
            boolean completed = alpha || route == Route.KITCHEN;
            check(menu.completed(route) == (completed ? 1 : 0) && menu.index(route) == (completed ? 1 : 0)
                    && (menu.seconds(route) > 0) == completed, "wrong " + route + " counter");
        }
    }

    static BlockHitResult cup(int slot) {
        var point = Vec3.atLowerCornerOf(TABLE).add(MilkshakeTrayBlock.cupX(slot), .75, MilkshakeTrayBlock.cupZ(slot));
        return new BlockHitResult(point, Direction.UP, TABLE, false);
    }
}
