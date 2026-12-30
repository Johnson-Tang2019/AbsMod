package test.local.absfield;

import static net.minecraft.world.InteractionHand.MAIN_HAND;
import static net.minecraft.world.InteractionHand.OFF_HAND;
import static test.local.absfield.EchoJournalField.check;

import com.abyssredemption.absmod.cat.CatJournalMenu;
import com.abyssredemption.absmod.cat.NetherEchoJournal;
import com.google.gson.Gson;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;

/** Read the actual stacks, tags, progress and team. Never invoke production preview, exchange or victory callbacks. */
final class EchoCabinet {
    static final String TABLE = "absmod:nether_echoes";
    private static final List<String> KEYS = List.of("lion", "scorpion", "phoenix", "trio", "exchange", "repeat");
    private static final Gson JSON = new Gson();
    private EchoCase sample;
    private ItemStack[] original;
    private ItemStack originalBook, legacyCrystal;
    private CompoundTag originalData;
    private boolean changed;
    private int payments;
    private int credits;
    private int xp;

    static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + name)).orElseThrow();
    }

    private static CompoundTag saved(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static ItemStack named(Item type, int count) {
        var stack = new ItemStack(type, count);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Set aside"));
        return stack;
    }

    private static void fill(ServerPlayer p) {
        var bag = p.getInventory();
        for (int slot = 0; slot < 36; slot++) {
            if (bag.getItem(slot).isEmpty()) bag.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
    }

    private void seed(ServerPlayer p) {
        check(sample.seeded(), "Cannot seed a copied save");
        if (sample == EchoCase.SPENT) return;
        if (sample == EchoCase.SECOND) {
            var data = saved(p).getCompound(TABLE);
            check(data.getInt("mask") == 0 && data.getInt("rounds") == 1, "Lost first exchange");
            data.putInt("mask", 7);
        } else {
            var persisted = saved(p);
            var row = new CompoundTag();
            row.putInt("schema", sample == EchoCase.CORRUPT ? 2 : 1);
            row.putInt("mask", sample == EchoCase.CORRUPT ? 7 : sample.mask);
            row.putInt("rounds", sample.rounds);
            row.putString("future", "keep");
            if (sample != EchoCase.ABSENT) persisted.put(TABLE, row);
            else check(!persisted.contains(TABLE), "Unexpected table in new player");
            p.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
        }
        var wanted = sample == EchoCase.ADVENTURE ? GameType.ADVENTURE : GameType.SURVIVAL;
        if (p.gameMode.getGameModeForPlayer() != wanted) check(p.setGameMode(wanted), "Cannot set controlled mode");
        var bag = p.getInventory();
        bag.clearContent();
        bag.setItem(0, new ItemStack(item("field_guide")));
        var ingot = item("rose_gold_ingot");
        p.setItemInHand(OFF_HAND, sample == EchoCase.NAMED_INGOT ? named(ingot, 1)
                : new ItemStack(ingot, sample == EchoCase.SECOND ? 2 : 1));
        int amethyst = switch (sample) {
            case MISSING, RENAMED_AMETHYST, MODIFIED_AMETHYST -> 3;
            case MERGE -> 2;
            case SECOND -> 1;
            default -> 4;
        };
        bag.setItem(1, new ItemStack(Items.AMETHYST_SHARD, amethyst));
        switch (sample) {
            case RENAMED_AMETHYST -> bag.setItem(21, named(Items.AMETHYST_SHARD, 4));
            case MODIFIED_AMETHYST -> {
                var extra = new CompoundTag();
                extra.putInt("keep", 1);
                var stack = new ItemStack(Items.AMETHYST_SHARD, 4);
                stack.set(DataComponents.CUSTOM_DATA, CustomData.of(extra));
                bag.setItem(21, stack);
            }
            case NO_SPACE -> fill(p);
            case NAMED_ECHO, STACK_LIMIT, MERGE -> {
                bag.setItem(8, sample == EchoCase.NAMED_ECHO ? named(Items.ECHO_SHARD, 63)
                        : new ItemStack(Items.ECHO_SHARD, sample == EchoCase.MERGE ? 63 : 64));
                if (sample == EchoCase.MERGE) bag.setItem(21, new ItemStack(Items.AMETHYST_SHARD, 2));
                fill(p);
            }
            case SECOND -> {
                bag.setItem(21, new ItemStack(Items.AMETHYST_SHARD, 7));
                bag.setItem(31, named(Items.AMETHYST_SHARD, 3));
                bag.setItem(32, named(Items.ECHO_SHARD, 63));
            }
            default -> {}
        }
    }

    private int credit(ServerPlayer p) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        check(team.getTeamId().equals(p.getUUID()), "Unexpected owner");
        int result = 0;
        for (int index = 0; index < KEYS.size(); index++) {
            var id = ResourceLocation.parse("absmod:progression/nether_echoes/" + KEYS.get(index));
            var goal = p.server.getAdvancements().get(id);
            check(goal != null, "Missing " + id);
            boolean personal = p.getAdvancements().getOrStartProgress(goal).isDone();
            var quest = file.getQuest(0x56D0715C110000D9L + index);
            check(quest != null && quest.getRewards().isEmpty() && quest.getTasks().size() == 1
                    && team.isCompleted(quest) == personal
                    && team.getProgress(0x56D0715C220000D9L + index) == (personal ? 1 : 0),
                    "Wrong FTB or personal credit " + id);
            if (personal) result |= 1 << index;
        }
        return result;
    }

    void prepare(ServerPlayer p, EchoCase current) {
        sample = current;
        changed = false;
        check(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL || sample.seeded(), "Unexpected copied mode");
        var bag = p.getInventory();
        if (sample.seeded()) {
            seed(p);
            credits = payments == 0 ? 0 : payments == 1 ? 16 : 48;
        } else if (sample == EchoCase.LEGACY) {
            check(!saved(p).contains(TABLE) && p.getMainHandItem().is(item("field_guide"))
                    && p.getOffhandItem().is(item("cherry_crystal")) && bag.getItem(35).isEmpty(),
                    "Unexpected nine-guardian source");
            legacyCrystal = p.getOffhandItem();
            p.setItemInHand(OFF_HAND, new ItemStack(item("rose_gold_ingot")));
            bag.setItem(35, new ItemStack(Items.AMETHYST_SHARD, 4));
            credits = 0;
        } else {
            credits = sample == EchoCase.RELAY ? 15 : 31;
        }
        check(credit(p) == credits, "Wrong starting marks");
        p.inventoryMenu.broadcastChanges();
    }

    private void capture(ServerPlayer p) {
        var bag = p.getInventory();
        original = new ItemStack[bag.getContainerSize()];
        for (int i = 0; i < original.length; i++) original[i] = bag.getItem(i).copy();
        originalData = saved(p).copy();
        xp = p.totalExperience;
    }

    private static void absentDrops(ServerPlayer p) {
        for (var entity : p.serverLevel().getAllEntities()) {
            if (entity instanceof ItemEntity drop && drop.getItem().is(Items.ECHO_SHARD))
                throw new AssertionError("Ground echo shard");
        }
    }

    private void stable(ServerPlayer p) {
        check(originalData.equals(saved(p)) && p.totalExperience == xp, "Changed saved data " + sample);
        for (int i = 0; i < original.length; i++)
            check(ItemStack.matches(original[i], p.getInventory().getItem(i)), "Changed item " + sample + "/" + i);
        check(credit(p) == credits, "Unexpected quest update");
        absentDrops(p);
    }

    void begin(ServerPlayer p) {
        check(NetherEchoJournal.matches(p, MAIN_HAND) && !NetherEchoJournal.matches(p, OFF_HAND),
                "Wrong opening gesture");
        if (sample == EchoCase.ABSENT) {
            p.setShiftKeyDown(true);
            check(!NetherEchoJournal.matches(p, MAIN_HAND), "Sneaking matched");
            p.setShiftKeyDown(false);
        }
        originalBook = p.getMainHandItem();
        capture(p);
        log(p, "begin");
    }

    void page(ServerPlayer p, int menu, int page, boolean ready) {
        check(p.containerMenu instanceof CatJournalMenu book && book.containerId == menu
                && !book.clickMenuButton(p, 0) && !book.clickMenuButton(p, 11), "Non-action accepted");
        if (page == 5 && !ready) check(!p.containerMenu.clickMenuButton(p, 9), "Disabled confirm accepted");
        if (page > 0 && page < 5) check(!p.containerMenu.clickMenuButton(p, page + 4), "Disabled tab accepted");
        stable(p);
    }

    void alter(ServerPlayer p) {
        stable(p);
        var bag = p.getInventory();
        switch (sample) {
            case GOLD_REPLACED -> p.setItemInHand(OFF_HAND, p.getOffhandItem().copy());
            case BOOK_REPLACED -> p.setItemInHand(MAIN_HAND, p.getMainHandItem().copy());
            case SLOT_MOVED -> {
                bag.setItem(3, p.getMainHandItem());
                bag.setItem(0, ItemStack.EMPTY);
                bag.selected = 3;
            }
            case BAG_FILLED -> fill(p);
            case AMETHYST_REMOVED -> bag.getItem(1).shrink(1);
            case NEW_ROUND -> saved(p).getCompound(TABLE).putInt("rounds", 1);
            default -> throw new AssertionError("Unexpected mutation");
        }
        changed = true;
        capture(p);
        log(p, "changed");
    }

    private static int count(ItemStack stack, Item item) {
        return stack.is(item) && stack.getComponentsPatch().isEmpty() ? stack.getCount() : 0;
    }

    private void paid(ServerPlayer p) {
        var after = saved(p);
        var expected = originalData.copy();
        var ledger = expected.getCompound(TABLE);
        ledger.putInt("mask", 0);
        ledger.putInt("rounds", sample.rounds + 1);
        check(after.equals(expected) && p.totalExperience == xp && p.getMainHandItem() == originalBook,
                "Unexpected ledger or experience change");
        int shards = 0, echoes = 0;
        for (int i = 0; i < original.length; i++) {
            var old = original[i];
            var next = p.getInventory().getItem(i);
            if (i == 40) {
                check(ItemStack.matches(old.copyWithCount(old.getCount() - 1), next), "Wrong ingot debit");
            } else if (!ItemStack.matches(old, next)) {
                check(i < 36, "Equipment changed");
                int cost = count(old, Items.AMETHYST_SHARD) - count(next, Items.AMETHYST_SHARD);
                int reward = count(next, Items.ECHO_SHARD) - count(old, Items.ECHO_SHARD);
                if (cost > 0) {
                    check(reward == 0 && ItemStack.matches(old.copyWithCount(old.getCount() - cost), next),
                            "Unexpected payment source");
                    shards += cost;
                } else {
                    check(reward == 1 && (old.isEmpty() || count(old, Items.ECHO_SHARD) > 0)
                            && next.getCount() <= 64, "Unexpected output stack");
                    echoes += reward;
                }
            }
        }
        check(shards == 4 && echoes == 1, "Wrong payment amounts");
        if (sample == EchoCase.MERGE) check(count(p.getInventory().getItem(8), Items.ECHO_SHARD) == 64,
                "Did not merge into the only available stack");
        if (sample == EchoCase.SECOND) check(count(p.getInventory().getItem(2), Items.ECHO_SHARD) == 1,
                "Output did not use the first original empty slot");
        credits |= sample.rounds == 0 ? 16 : 48;
        check(credit(p) == credits, "Missing exchange credit");
        payments++;
        absentDrops(p);
    }

    void finish(ServerPlayer p) {
        check(p.containerMenu == p.inventoryMenu && changed == (sample.changeTerms() || sample.changeHands()),
                "Wrong final menu state");
        if (sample.pay()) paid(p);
        else stable(p);
        log(p, "end");
        if (sample == EchoCase.LEGACY) {
            p.setItemInHand(OFF_HAND, legacyCrystal);
            p.getInventory().setItem(35, ItemStack.EMPTY);
            p.inventoryMenu.broadcastChanges();
        }
        if (sample == EchoCase.SLOT_MOVED) p.getInventory().selected = 0;
    }

    private record State(String sample, String point, int mask, int rounds, int credits, int slot, int offhand,
                         int amethyst, int echo, int empty, int merges, int payments, int xp) {}

    private void log(ServerPlayer p, String point) {
        var bag = p.getInventory();
        var row = saved(p).getCompound(TABLE);
        int empty = 0, shards = 0, echoes = 0, merges = 0;
        for (var stack : bag.items) {
            if (stack.isEmpty()) empty++;
            shards += count(stack, Items.AMETHYST_SHARD);
            int matched = count(stack, Items.ECHO_SHARD);
            if (matched > 0 && matched < 64) merges++;
            echoes += matched;
        }
        var state = new State(sample.name(), point, row.getInt("mask"), row.getInt("rounds"), credit(p),
                bag.selected, count(p.getOffhandItem(), item("rose_gold_ingot")), shards, echoes, empty, merges,
                payments, p.totalExperience);
        System.out.println("ECHO_BAG " + JSON.toJson(state));
    }
}
