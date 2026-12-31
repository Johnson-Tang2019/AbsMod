package test.local.absfield;

import static test.local.absfield.EchoTrial.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Replay on a copy of a closed, first-exchange field session. Keep the original equipment and trade items. */
final class EchoReplay {
    static final String SOURCE = System.getProperty("absmod.echoReplay", "");

    private EchoReplay() {}

    static void open(Minecraft mc, Path root, String name) throws IOException {
        var save = root.resolve("saves").resolve(name);
        check(RIFLES && SOURCE.matches("absmod-nether-echo-[0-9]{13}") && !name.equals(SOURCE)
                && save.toRealPath().equals(save) && Files.isRegularFile(root.resolve("source.json"))
                && Files.isRegularFile(save.resolve("level.dat")), "Expected a copied first exchange");
        mc.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("Cannot load copy"); });
    }

    static boolean confirm(Minecraft mc) {
        if (!(mc.screen instanceof BackupConfirmScreen prompt)) return false;
        String label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
        prompt.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button -> label.equals(button.getMessage().getString())).findFirst().orElseThrow().onPress();
        return true;
    }

    private static void supplies(ServerPlayer p) {
        var pack = p.getInventory();
        check(p.level().dimension() == Level.OVERWORLD && pack.selected == 5 && pack.getItem(6).isEmpty()
                && pack.getItem(4).is(Items.ECHO_SHARD) && pack.getItem(4).getCount() == 1
                && pack.getItem(5).is(item("field_guide")) && pack.getItem(5).getCount() == 1
                && pack.getItem(7).is(Items.AMETHYST_SHARD) && pack.getItem(7).getCount() == 4
                && p.getOffhandItem().is(item("rose_gold_ingot")) && p.getOffhandItem().getCount() == 1
                && p.getOffhandItem().getComponentsPatch().isEmpty() && pack.getItem(7).getComponentsPatch().isEmpty(),
                "Expected the first exchange's original receipt and supplies");
    }

    static void prepare(ServerPlayer p) {
        supplies(p);
        var pack = p.getInventory();
        check(pack.getItem(0).is(item("cherry_crystal")) && pack.getItem(0).getCount() == STARTING_CRYSTALS,
                "Missing retained crystals");
        for (int slot = 1; slot <= 3; slot++) {
            check(!pack.getItem(slot).isEmpty() && pack.getItem(slot + 25).isEmpty(), "Missing original equipment");
            pack.setItem(slot + 25, pack.removeItemNoUpdate(slot));
        }
        pack.setItem(6, p.getOffhandItem());
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
    }

    static void restore(ServerPlayer p) {
        var pack = p.getInventory();
        for (int slot = 1; slot <= 3; slot++) {
            var rifle = pack.removeItemNoUpdate(slot);
            pack.setItem(slot, pack.removeItemNoUpdate(slot + 25));
            pack.setItem(slot + 25, rifle);
        }
        p.setItemInHand(InteractionHand.OFF_HAND, pack.removeItemNoUpdate(6));
        p.inventoryMenu.broadcastFullState();
    }

    static void seal(ServerPlayer p) {
        supplies(p);
        System.out.println("ECHO_SUPPLY guide=1 ingots=1 amethyst=4 shards=1 selected=5 offhand=gold");
    }
}
