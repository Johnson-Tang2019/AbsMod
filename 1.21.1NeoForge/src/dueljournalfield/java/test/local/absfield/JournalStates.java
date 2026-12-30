package test.local.absfield;

import static test.local.absfield.DuelJournalField.check;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.Objects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;

/** Synthetic rows for layout only. These never come from or return to a player profile. */
final class JournalStates {
    static final String[] KEYS = {"hare_draw", "wing_cast", "fox_reload", "hart_return"};
    private static final long[] QUESTS = {0x56D0715C110000D1L, 0x56D0715C110000D2L,
            0x56D0715C110000D0L, 0x56D0715C110000CFL};
    static final String TABLE = "absmod:duel_techniques";
    static final int MAX_WINS = Integer.MAX_VALUE;
    private ItemStack guide;
    private ItemStack crystal;
    private Tag before;

    enum Record {
        BLANK("- ", 0, 0, 0),
        ZERO("+ ", 1, 0, 0),
        MAX("+ ", MAX_WINS, 5999, 6000),
        ERROR("? ", 0, 0, 0);

        final String symbol;
        final int wins, best, last;
        Record(String symbol, int wins, int best, int last) {
            this.symbol = symbol;
            this.wins = wins;
            this.best = best;
            this.last = last;
        }
    }

    enum Case {
        EMPTY, ZERO, MAXIMUM, MIXED, BROKEN;

        Record record(int i) {
            return switch (this) {
                case EMPTY -> Record.BLANK;
                case ZERO -> Record.ZERO;
                case MAXIMUM -> Record.MAX;
                case BROKEN -> Record.ERROR;
                case MIXED -> switch (i) {
                    case 0 -> Record.MAX;
                    case 1 -> Record.BLANK;
                    case 2 -> Record.ERROR;
                    default -> Record.ZERO;
                };
            };
        }
    }

    static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + name)).orElseThrow();
    }

    private static CompoundTag table(Case sample) {
        var table = new CompoundTag();
        table.putInt("schema", sample == Case.BROKEN ? 2 : 1);
        table.putString("unknown", "unchanged");
        for (int i = 0; i < KEYS.length; i++) {
            var record = sample == Case.BROKEN ? Record.MAX : sample.record(i);
            if (record == Record.BLANK) continue;
            var row = new CompoundTag();
            if (record == Record.ERROR) row.putString("wins", "invalid");
            else row.putInt("wins", record.wins);
            row.putInt("best", record.best);
            row.putInt("last", record.last);
            row.putString("extra", "preserve");
            table.put(KEYS[i], row);
        }
        return table;
    }

    void set(ServerPlayer p, Case sample) {
        check(!p.isShiftKeyDown() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Expected standing survival");
        var root = p.getPersistentData();
        var data = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (sample == Case.EMPTY) {
            check(!data.contains(TABLE), "Pre-existing observations");
            guide = new ItemStack(item("field_guide"));
            crystal = new ItemStack(item("cherry_crystal"));
            p.setItemInHand(InteractionHand.MAIN_HAND, guide);
            p.setItemInHand(InteractionHand.OFF_HAND, crystal);
            p.inventoryMenu.broadcastChanges();
            before = null;
        } else {
            var table = table(sample);
            before = table.copy();
            data.put(TABLE, table);
            root.put(Player.PERSISTED_NBT_TAG, data);
        }
        audit(p);
    }

    void audit(ServerPlayer p) {
        check(p.getMainHandItem() == guide && p.getOffhandItem() == crystal && guide.getCount() == 1
                && crystal.getCount() == 1, "Book or crystal consumed or replaced");
        var current = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).get(TABLE);
        check(Objects.equals(before, current), "Reading changed technique records");
        var team = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
        for (int i = 0; i < KEYS.length; ++i) {
            var adv = p.server.getAdvancements().get(ResourceLocation.parse("absmod:progression/duel/" + KEYS[i]));
            check(adv != null && !p.getAdvancements().getOrStartProgress(adv).isDone(), "Unexpected personal credit");
            check(team.getCompletedTime(QUESTS[i]).isEmpty(), "Unexpected team credit");
        }
    }
}
