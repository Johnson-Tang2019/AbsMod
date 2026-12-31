package test.local.absfield;

import static test.local.absfield.SpringTrayField.check;
import static test.local.absfield.SpringTrayField.server;
import static test.local.absfield.TrayShore.*;
import static net.minecraft.world.item.Items.*;

import com.abyssredemption.absmod.client.SupplyPlanScreen;
import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.garden.SpringCrystalTray;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.SupplyPlanMenu;
import com.abyssredemption.absmod.growth.TemperingMenu;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

/** Single uninterrupted survival run. All material transfers after setup are vanilla client actions. */
final class ClusterRoute {
    private final SpringTrayField run;
    private final TrayShore shore;
    private final TrayInputs input;

    ClusterRoute(SpringTrayField run, TrayShore shore) {
        this.run = run;
        this.shore = shore;
        this.input = new TrayInputs(run);
    }

    private static final BlockPos CLUSTER = new BlockPos(8, 100, 8);

    static void prepare(ServerPlayer p) {
        var level = p.serverLevel();
        var bag = p.getInventory();
        check(bag.isEmpty(), "Not a new player");
        level.setBlockAndUpdate(CLUSTER, Blocks.AMETHYST_CLUSTER.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        check(level.getBlockState(CLUSTER).is(Blocks.AMETHYST_CLUSTER), "Missing cluster");
        bag.setItem(8, new ItemStack(IRON_PICKAXE));
        bag.setItem(9, new ItemStack(COPPER_INGOT, 5));
        bag.setItem(10, new ItemStack(CALCITE, 2));
        bag.setItem(11, new ItemStack(CHERRY_PLANKS, 6));
        bag.setItem(12, new ItemStack(GOLD_INGOT));
        bag.setItem(13, new ItemStack(PINK_DYE, 2));
        bag.setItem(14, new ItemStack(BOOK));
        bag.setItem(15, new ItemStack(COD, 2));
        bag.setItem(16, new ItemStack(DIAMOND, 2));
        bag.setItem(17, new ItemStack(STICK, 2));
        bag.setItem(18, new ItemStack(FEATHER));
        for (int i = 0; i < bag.items.size(); i++)
            if (!bag.getItem(i).isEmpty()) System.out.println("HEART_INITIAL slot=" + i + " id=" + id(bag.getItem(i))
                    + " count=" + bag.getItem(i).getCount());
        p.inventoryMenu.broadcastChanges();
    }

    private void close() {
        run.step("close menu", 7, mc -> mc.screen.onClose());
        run.until("back in world", 70, mc -> mc.screen == null && server(mc, p -> p.containerMenu == p.inventoryMenu));
    }

    private void recipe(String photo, Item result, int slot, Item... ingredients) {
        for (int i = 0; i < ingredients.length; i++) {
            int dest = i + 1;
            Item part = ingredients[i];
            if (part == null) continue;
            run.step(photo + " ingredient " + dest, 3, mc -> {
                var m = mc.player.containerMenu;
                int src = 10;
                while (src < 46 && !m.getSlot(src).getItem().is(part)) src++;
                check(src < 46 && !m.getSlot(dest).hasItem() && m.getCarried().isEmpty(), "Missing " + part);
                TrayInputs.click(mc, src, 0);
                TrayInputs.click(mc, dest, 1);
                if (!m.getCarried().isEmpty()) TrayInputs.click(mc, src, 0);
            });
        }
        run.until("result " + result, 75, mc -> mc.player.containerMenu.getSlot(0).getItem().is(result));
        run.capture(photo);
        run.step("take " + result, 4, mc -> {
            check(!mc.player.containerMenu.getSlot(37 + slot).hasItem(), "Occupied output");
            TrayInputs.click(mc, 0, 0);
            TrayInputs.click(mc, 37 + slot, 0);
        });
        run.inspect("validate " + result, 7, p -> {
            for (int j = 0; j < 10; j++) check(!p.containerMenu.getSlot(j).hasItem(), "Leftover " + j);
            var stack = p.getInventory().getItem(slot);
            check(p.containerMenu.getCarried().isEmpty() && stack.is(result) && stack.getCount() == 1, "Wrong output");
            System.out.println("HEART_CRAFT id=" + id(stack) + " slot=" + slot + " gems=" + plain(p, AMETHYST_SHARD)
                    + " gold=" + plain(p, GOLD_INGOT) + " dye=" + plain(p, PINK_DYE) + " tick=" + p.level().getGameTime());
        });
    }

    private void state(String name, BlockPos pos, int age, int notes, int progress, int gems, int reserve) {
        run.inspect(name, 6, p -> {
            var level = p.serverLevel();
            var s = level.getBlockState(pos);
            var brush = p.getInventory().getItem(4);
            var other = p.getOffhandItem();
            check(stage(level, pos) == age && !s.getValue(SpringCrystalTray.TINTED)
                    && s.getValue(SpringCrystalTray.NOTES) == notes && marks(p) == progress, "State " + name + " " + s);
            check(brush.is(BRUSH) && brush.getDamageValue() == ((progress & 2) != 0 ? 3 : notes), "Brush wear");
            check(plain(p, AMETHYST_SHARD) == gems && other.getCount() == reserve
                    && (reserve == 0 || other.is(AMETHYST_SHARD)), "Count " + name + " " + plain(p, AMETHYST_SHARD));
            check(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Changed mode");
            for (var entity : level.getAllEntities()) check(!(entity instanceof ItemEntity), "Unexpected drop");
            signal(level, pos, name);
            System.out.println("HEART_STATE name=" + name + " tick=" + level.getGameTime() + " x=" + pos.getX()
                    + " age=" + age + " notes=" + notes + " credits=" + progress + " wear=" + brush.getDamageValue()
                    + " gems=" + gems + " offhand=" + reserve);
        });
    }

    private void click(int x, int y) {
        run.step("menu " + x + "," + y, 9, mc -> {
            var m = (AbstractContainerScreen<?>) mc.screen;
            int u = m.getGuiLeft() + x, v = m.getGuiTop() + y;
            check(m.mouseClicked(u, v, 0), "Missed button " + x + "," + y);
            m.mouseReleased(u, v, 0);
        });
    }

    void schedule() {
        run.inspect("prepare bank", 2, p -> shore.setup(p, "heart"));
        run.step("stand still", 35, mc -> check(mc.player.onGround(), "Not standing"));
        input.mine(CLUSTER, true);
        run.inspect("check drops", 3, p -> {
            int count = 0;
            for (var entity : p.serverLevel().getAllEntities())
                if (entity instanceof ItemEntity e && e.getItem().is(AMETHYST_SHARD)) count += e.getItem().getCount();
            check(count == 4 && plain(p, AMETHYST_SHARD) == 0 && p.getMainHandItem().getDamageValue() == 1,
                    "Unexpected cluster yield " + count);
            System.out.println("HEART_MINE drops=" + count + " pickWear=1 gems=0");
        });
        run.capture("00-drops");
        run.step("walk to cluster", 2, mc -> mc.options.keyUp.setDown(true));
        run.step("stop", 10, mc -> mc.options.keyUp.setDown(false));
        run.until("pick up four", 70, mc -> server(mc, p -> plain(p, AMETHYST_SHARD) == 4
                && p.getInventory().getItem(0).is(AMETHYST_SHARD)));
        run.step("walk back", 5, mc -> mc.options.keyDown.setDown(true));
        run.step("stop", 10, mc -> mc.options.keyDown.setDown(false));
        run.step("settle", 12, mc -> check(mc.player.onGround(), "Not standing at bank"));
        input.openTable();
        recipe("00-brush", BRUSH, 4, FEATHER, null, null, COPPER_INGOT, null, null, STICK);
        close();
        input.craft();
        input.touch(A, 0, "center", "seed");
        state("seed-a", A, 1, 0, 1, 3, 0);
        input.touch(B, 0, "center", "seed");
        state("seed-b", B, 1, 0, 1, 2, 0);
        run.step("save mined surplus", 4, mc -> KeyMapping.click(mc.options.keySwapOffhand.getKey()));
        run.until("two in reserve", 60, mc -> mc.player.getOffhandItem().is(AMETHYST_SHARD)
                && mc.player.getMainHandItem().isEmpty() && server(mc, p -> p.getOffhandItem().getCount() == 2));
        state("reserve", A, 1, 0, 1, 0, 2);
        run.capture("03-both-planted");
        input.openTable();
        recipe("03-book", item("field_guide"), 5, BOOK, COD);
        recipe("03-sword", DIAMOND_SWORD, 6, DIAMOND, null, null, DIAMOND, null, null, STICK);
        close();
        input.touch(A, 0, "center", "bud");
        run.until("both buds", 1300, mc -> server(mc, p -> stage(p.serverLevel(), A) == 2 && stage(p.serverLevel(), B) == 2));
        state("bud-a", A, 2, 0, 1, 0, 2);
        state("bud-b", B, 2, 0, 1, 0, 2);
        run.capture("04-buds");
        run.until("both ripe", 1300, mc -> server(mc, p -> stage(p.serverLevel(), A) == 3 && stage(p.serverLevel(), B) == 3));
        state("ripe-a", A, 3, 0, 1, 0, 2);
        state("ripe-b", B, 3, 0, 1, 0, 2);
        run.capture("05-ripe");
        for (int i = 1; i <= 3; i++) {
            input.touch(A, 4, "correct", i == 3 ? "chime" : "note");
            state("note-" + i, A, 3, i, i == 3 ? 3 : 1, 0, 2);
        }
        run.capture("06-three-chimes");
        input.touch(A, 0, "center", "harvest");
        state("six", A, 0, 0, 7, 6, 2);
        run.capture("07-six");
        input.touch(A, 1, "center", "seed");
        state("replant-a", A, 1, 0, 7, 5, 2);
        input.openTable();
        recipe("08-heart", item("resonance_heart"), 2, AMETHYST_SHARD, AMETHYST_SHARD, AMETHYST_SHARD,
                AMETHYST_SHARD, GOLD_INGOT, PINK_DYE);
        close();
        state("spare", A, 1, 0, 7, 1, 2);
        input.touch(B, 0, "center", "harvest");
        state("four", B, 0, 0, 7, 5, 2);
        run.capture("09-four");
        input.touch(B, 1, "center", "seed");
        state("replant-b", B, 1, 0, 7, 4, 2);
        input.openTable();
        recipe("10-blade", item("meow_blade"), 3, COD, AMETHYST_SHARD, null, AMETHYST_SHARD, DIAMOND_SWORD,
                AMETHYST_SHARD, null, AMETHYST_SHARD, PINK_DYE);
        close();
        state("made-both", B, 1, 0, 7, 0, 2);
        supplies();
    }

    private void supplies() {
        run.select(2);
        run.step("look up", 4, mc -> { mc.player.setXRot(-30); mc.options.keyShift.setDown(true); });
        run.until("sneaking", 50, mc -> mc.hitResult.getType() == HitResult.Type.MISS && server(mc, p -> p.isShiftKeyDown()));
        run.step("use crafted heart", 4, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("workshop", 90, mc -> mc.screen instanceof TemperingScreen && server(mc, p ->
                p.containerMenu instanceof TemperingMenu m && m.weapon().is(item("meow_blade"))));
        run.step("release crouch", 2, mc -> mc.options.keyShift.setDown(false));
        run.capture("11-workshop");
        click(240, 73);
        click(50, 198);
        run.capture("12-plan");
        click(126, 198);
        run.until("saved selection", 60, mc -> server(mc, p -> SupplyPlan.snapshot(p).status() == SupplyPlan.Status.ACTIVE));
        run.capture("13-saved");
        close();
        run.select(5);
        run.until("stand", 60, mc -> !mc.player.isShiftKeyDown() && server(mc, p -> !p.isShiftKeyDown()));
        run.step("guide with two shards", 5, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("opened list", 80, mc -> mc.screen instanceof SupplyPlanScreen && server(mc, p -> p.containerMenu instanceof SupplyPlanMenu));
        run.inspect("saved list", 6, p -> {
            var snap = SupplyPlan.snapshot(p);
            check(snap.selection().target() == 2 && !snap.selection().convert() && snap.lines().size() == 2,
                    "Unexpected selection " + snap);
            for (var row : snap.lines()) {
                check(List.of(AMETHYST_SHARD, COPPER_INGOT).contains(row.item()) && row.missing() == 8, "Bad missing count");
                System.out.println("HEART_LIST id=" + row.item() + " need=" + row.required() + " missing=" + row.missing());
            }
        });
        run.capture("14-supplies");
        click(20, 66);
        run.capture("15-sources");
        run.step("open 233", 4, mc -> {
            String text = Component.translatable("guide.absmod.material.page.233").getString();
            var target = mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                    .filter(b -> b.visible && b.active && b.getMessage().getString().equals(text))
                    .findFirst().orElseThrow();
            int x = target.getX() + target.getWidth() / 2, y = target.getY() + target.getHeight() / 2;
            check(mc.screen.mouseClicked(x, y, 0), "Missed link");
            mc.screen.mouseReleased(x, y, 0);
        });
        run.capture("16-page-233");
        for (int i = 0; i < 2; i++) run.step("back", 5, mc -> {
            check(mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0), "Back");
            mc.screen.keyReleased(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        });
        run.capture("17-back");
        close();
        state("complete", A, 1, 0, 7, 0, 2);
        run.inspect("final", 5, p -> {
            for (var stack : p.getInventory().items) if (!stack.isEmpty())
                System.out.println("HEART_FINAL id=" + id(stack) + " count=" + stack.getCount() + " wear=" + stack.getDamageValue());
        });
    }
}
