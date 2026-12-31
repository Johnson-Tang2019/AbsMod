package test.local.absfield;

import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BondAdvice;
import com.abyssredemption.absmod.spirit.ResonanceMenu;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

/** Loopback markers only schedule actions. No expected result or player data travels through them. */
enum PrivacyStep {
    JOIN, OPEN, OWNER, REWIND, THAW, TOMORROW, ORIGINAL, SECOND, CLEAR, REJECT, DANGLING, BLANK,
    RESTORE, CLOSE, REOPEN, BORROW, RECOVER, LAST_CLOSE, RETURN;

    static final String A = "PetalAlpha", B = "PetalBeta";
    static final String SESSION = System.getProperty("absfield.session", "");
    static final Path ROOT = Path.of("").toAbsolutePath().getParent();

    static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    static void location(String side) throws IOException {
        var cwd = Path.of("").toAbsolutePath();
        check(SESSION.matches("[0-9]{13}") && ROOT.endsWith("build/season54/bond-pair/" + SESSION)
                && cwd.toRealPath().equals(cwd) && cwd.getFileName().toString().equals(side)
                && "bondprivacy".equals(System.getProperty("absfield.profile"))
                && Integer.getInteger("absfield.port", 0) > 0, "Private loopback fixture only");
    }

    static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", name)).orElseThrow();
    }

    boolean menu() {
        return this != JOIN && this != CLOSE && this != LAST_CLOSE && this != RETURN;
    }

    Item inserted() {
        return switch (this) {
            case OWNER, REWIND, THAW, TOMORROW, ORIGINAL, RESTORE, BORROW -> item("meow_blade_stage_2");
            case SECOND, RECOVER -> item("dark_meow_blade_stage_2");
            case DANGLING -> item("meow_blade");
            case BLANK -> item("dark_meow_blade");
            default -> Items.AIR;
        };
    }

    void mark(String side) throws IOException {
        Files.createFile(ROOT.resolve(name() + "-" + side + ".ok"));
    }

    boolean ready(String side) {
        return Files.isRegularFile(ROOT.resolve(name() + "-" + side + ".ok"));
    }

    /** A barrier for delayed packets. All semantic checks still run after both peers have settled. */
    boolean received(Player player) {
        if (!player.containerMenu.getCarried().isEmpty()) return false;
        if (!menu()) return player.containerMenu == player.inventoryMenu;
        if (!(player.containerMenu instanceof ResonanceMenu m)) return false;
        var sword = m.getSlot(0).getItem();
        return (inserted() == Items.AIR ? sword.isEmpty() : sword.is(inserted()))
                && m.getSlot(10).hasItem() == !sword.isEmpty();
    }

    static String state(Player player) {
        if (!(player.containerMenu instanceof ResonanceMenu m)) return "inventory";
        return "menu=" + m.containerId + " state=" + m.getStateId() + " input=" + m.getSlot(0).getItem()
                + " preview=" + m.getSlot(10).getItem() + " flags=" + m.advice().flags();
    }

    void inspect(Player player) {
        String who = player.getScoreboardName();
        boolean a = who.equals(A);
        check(a || who.equals(B), "Unexpected player");
        check(player.containerMenu.getCarried().isEmpty(), "Item retained on cursor");
        if (!menu()) {
            check(player.containerMenu == player.inventoryMenu, "Menu did not close");
            System.out.println("BOND_IDLE step=" + this + " who=" + who);
            return;
        }
        var m = (ResonanceMenu) player.containerMenu;
        var v = m.advice();
        var sword = m.getSlot(0).getItem();
        var preview = m.getSlot(10);
        check((inserted() == Items.AIR ? sword.isEmpty() : sword.is(inserted()))
                && preview.hasItem() == !sword.isEmpty() && !m.isComplete() && !m.mirrorCleared(),
                "Wrong input or preview at " + this + ": " + sword + " -> " + preview.getItem());
        check(!preview.mayPickup(player) && !preview.mayPlace(sword)
                && !preview.getItem().has(BladeSoulComponents.REFERENCE), "Interactive or identified preview");
        // Every normal item has ItemLore.EMPTY among its default components.
        check(preview.getItem().getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().isEmpty()
                && sword.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines().isEmpty(),
                "Temporary advice leaked onto an item");
        int bond = 0, flags = 0, walk = 0, hits = 0;
        var expected = BondAdvice.Step.HIDDEN;
        switch (this) {
            case OWNER, REWIND, THAW, ORIGINAL, RESTORE -> {
                bond = a ? 10 : 17;
                flags = (a ? 7 : 27) + (this == THAW ? 0 : 256) + (this == THAW || this == REWIND ? 512 : 0);
                walk = a ? 18020 : 7250;
                hits = a ? 0 : 3;
                expected = a ? BondAdvice.Step.BATH : BondAdvice.Step.GIFT;
            }
            case TOMORROW -> {
                bond = a ? 10 : 17;
                flags = a ? 1 : 17;
                expected = BondAdvice.Step.TALK;
            }
            case SECOND, RECOVER -> {
                bond = a ? 11 : 6;
                flags = 271;
                walk = a ? 23990 : 24000;
                hits = a ? 0 : 9;
                expected = a ? BondAdvice.Step.WALK : BondAdvice.Step.HUNT;
            }
            case BORROW, DANGLING -> bond = -1;
            case BLANK -> {
                flags = -1;
                expected = BondAdvice.Step.MANIFEST;
            }
            default -> {}
        }
        var ref = sword.get(BladeSoulComponents.REFERENCE);
        String trace = "step=" + this + " who=" + who + " menu=" + m.containerId + " soul="
                + (ref == null ? "-" : ref.soulId()) + " bond=" + m.currentAffection() + " hint=" + v.step()
                + " flags=" + v.flags() + " walk=" + v.followTicks() + " hits=" + v.combatHits() + " left=" + v.secondsLeft();
        check(m.currentAffection() == bond && v.flags() == flags && v.followTicks() == walk
                && v.combatHits() == hits && v.step() == expected
                && (this == TOMORROW ? v.secondsLeft() >= 1100 && v.secondsLeft() <= 1200 : v.secondsLeft() == 0),
                "Leaked or stale preview " + trace);
        System.out.println("BOND_VIEW " + trace);
    }
}
