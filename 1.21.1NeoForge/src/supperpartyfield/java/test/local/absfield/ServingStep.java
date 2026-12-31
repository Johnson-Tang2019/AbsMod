package test.local.absfield;

import static test.local.absfield.PondParty.*;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Check a borrowed meal, overlapping personal timers and an interrupted pair of drinks. */
enum ServingStep {
    JOIN(0),
    CAST_A(1),
    CAST_B(2),
    START_A(1),
    SERVE_A(1),
    BORROW(2),
    CONTROL_TEA(2),
    START_B(2),
    SERVE_B(2),
    BOTH_EAT(3),
    REJOIN(0),
    BOTH_DRINK(3),
    END(0);

    static final String[] SUPPER = {"meal", "tea", "cordial", "lantern", "cat", "menu"};
    final int actors;

    ServingStep(int actors) {
        this.actors = actors;
    }

    boolean act(boolean alpha) {
        return (actors & (alpha ? 1 : 2)) != 0;
    }

    boolean fish() {
        return this == CAST_A || this == CAST_B;
    }

    boolean bowl() {
        return this == START_A || this == START_B || this == SERVE_A || this == SERVE_B;
    }

    boolean drink() {
        return this == CONTROL_TEA || this == BOTH_DRINK;
    }

    boolean eat() {
        return this == BORROW || this == BOTH_EAT;
    }

    boolean dine() {
        return eat() || drink();
    }

    int slot() {
        return fish() ? 0 : bowl() ? 1 : eat() ? 2 : 3;
    }

    boolean reached(ServingStep other) {
        return compareTo(other) >= 0;
    }

    boolean ready(String action) {
        return Files.isRegularFile(ROOT.resolve(this + "-" + action + ".ok"));
    }

    void mark(String action) throws IOException {
        Files.createFile(ROOT.resolve(this + "-" + action + ".ok"));
    }

    static Item tea() {
        return BuiltInRegistries.ITEM
                .getOptional(ResourceLocation.parse("absmod:blossom_tea"))
                .orElseThrow();
    }

    static Item cooked(Item raw) {
        check(edible(raw), "Wrong cooked species");
        return raw == Items.COD ? Items.COOKED_COD : Items.COOKED_SALMON;
    }

    static void validateSupper(String who) throws IOException {
        var cwd = Path.of("").toAbsolutePath();
        check(
                SESSION.matches("[0-9]{13}")
                        && ROOT.endsWith("build/season53/supper-pair/" + SESSION)
                        && cwd.toRealPath().equals(cwd)
                        && cwd.getFileName().toString().equals(who)
                        && Integer.getInteger("absfield.port", 0) > 0
                        && "supperparty".equals(System.getProperty("absfield.profile")),
                "Requires a new private network session");
    }
}
