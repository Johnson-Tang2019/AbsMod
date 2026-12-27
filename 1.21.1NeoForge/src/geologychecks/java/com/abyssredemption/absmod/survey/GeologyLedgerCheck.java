package com.abyssredemption.absmod.survey;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

import static com.abyssredemption.absmod.survey.GeologyLedger.*;
import static com.abyssredemption.absmod.survey.GeologyNotes.*;

/** Run separately with the local NeoForge NBT classes. No world, level, registry or client is created. */
public final class GeologyLedgerCheck {
    private static final GeologyNotes STONE = EMPTY.mine(Ore.STONE, 8, "minecraft:meadow", Method.PLAIN, false);
    private static final GeologyNotes BOTH = STONE.mine(Ore.DEEP, -16, "minecraft:lush_caves", Method.SILK, true);
    private static int rejected;

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static CompoundTag book(CompoundTag root) {
        return root.getCompound(Player.PERSISTED_NBT_TAG).getCompound(KEY);
    }

    private static void invalid(CompoundTag root, Consumer<CompoundTag> damage) {
        var data = root.copy();
        damage.accept(data);
        var before = data.copy();
        check(read(data) == null, "invalid data accepted: " + data);
        check(!save(data, EMPTY, STONE) && !save(data, BOTH, STONE), "invalid write");
        check(data.equals(before), "damaged data changed");
        rejected++;
    }

    public static void main(String[] args) {
        var root = new CompoundTag();
        check(read(root).equals(EMPTY) && root.isEmpty(), "old save read has no writes");
        var kept = new CompoundTag();
        kept.putString("thirdparty:notes", "other");
        root.put(Player.PERSISTED_NBT_TAG, kept);
        root.putLong("unrelated", 9);
        check(save(root, EMPTY, STONE) && read(root).equals(STONE), "one row");
        check(save(root, STONE, BOTH) && read(root).equals(BOTH), "two rows");
        check(!save(root, STONE, BOTH) && read(root).equals(BOTH), "stale snapshot");
        check(root.getLong("unrelated") == 9 && root.getCompound(Player.PERSISTED_NBT_TAG)
                .getString("thirdparty:notes").equals("other"), "neighbors");
        invalid(root, n -> n.putInt(Player.PERSISTED_NBT_TAG, 1));
        invalid(root, n -> n.getCompound(Player.PERSISTED_NBT_TAG).putString(KEY, "future"));
        invalid(root, n -> book(n).putString("version", "1"));
        invalid(root, n -> book(n).putInt("version", 2));
        invalid(root, n -> book(n).putInt("unknown", 1));
        invalid(root, n -> book(n).putString("stone", "bad"));
        invalid(root, n -> book(n).getCompound("stone").putInt("new_key", 1));
        for (String key : List.of("count", "lowest", "highest", "last", "plain", "silk", "fortune", "echoes", "biome")) {
            invalid(root, n -> book(n).getCompound("stone").remove(key));
            invalid(root, n -> book(n).getCompound("stone").putLong(key, 1));
        }
        invalid(root, n -> book(n).getCompound("stone").putInt("plain", -1));
        invalid(root, n -> book(n).getCompound("stone").putInt("silk", Integer.MAX_VALUE));
        invalid(root, n -> book(n).getCompound("deep").putInt("echoes", 2));
        invalid(root, n -> book(n).getCompound("deep").putInt("last", 0));
        invalid(root, n -> book(n).getCompound("deep").putInt("lowest", -17));
        invalid(root, n -> book(n).getCompound("deep").putInt("highest", 9999));
        invalid(root, n -> book(n).getCompound("deep").putString("biome", "bad id"));
        var all = BOTH.mine(Ore.SILVER, 42, "minecraft:nether_wastes", Method.FORTUNE, false)
                .mine(Ore.TIDE, 62, "other:local/end", Method.PLAIN, true);
        check(save(root, BOTH, all) && read(root.copy()).equals(all) && book(root).size() == 5, "four rows");
        System.out.println("GEOLOGY_LEDGER OK rejected=" + rejected + " old save / stale writes / round trip");
    }
}
