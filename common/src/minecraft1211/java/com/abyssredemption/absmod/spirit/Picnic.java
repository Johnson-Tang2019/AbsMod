package com.abyssredemption.absmod.spirit;

import com.abyssredemption.absmod.block.MilkshakeTrayBlockEntity;
import com.abyssredemption.absmod.block.TeaTableBlock;
import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.MilkshakeItem;
import com.abyssredemption.absmod.item.MilkshakeVariant;
import com.abyssredemption.absmod.survey.Homecoming;
import com.abyssredemption.absmod.survey.PicnicCamp;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A player's own meal follows a real serving. This observer never takes custody of food or the tea-game ticket. */
public final class Picnic {
    public static final int WINDOW_TICKS = PicnicRules.WINDOW_TICKS;
    public static final List<MilkshakeVariant> CUPS = List.of(MilkshakeVariant.PLAIN, MilkshakeVariant.PINK,
            MilkshakeVariant.GOLD, MilkshakeVariant.CHORUS);
    private static final Map<ServerPlayer, Table> ACTIVE = new WeakHashMap<>();

    private Picnic() {}

    public enum Food {
        CHERRIES(0, "dew_cherries"), DUMPLINGS(1, "blossom_dumplings"), TART(2, "cherry_tart"),
        TEA(3, "blossom_tea"), CORDIAL(4, "dew_cherry_cordial");

        private final int index;
        private final String id;
        Food(int index, String id) { this.index = index; this.id = id; }
        public String id() { return id; }
        public boolean drink() { return index >= 3; }
        public Component nameText() { return Component.translatable("item.absmod." + id); }
        public Component shortName() { return text("short." + id); }
        public int index(MilkshakeVariant cup) { return PicnicRules.index(index, CUPS.indexOf(cup)); }

        public static Food at(int index) {
            for (var food : values()) if (food.index == index) return food;
            throw new IllegalArgumentException("food");
        }

        @Nullable
        static Food of(ItemStack item) {
            if (item.isEmpty()) return null;
            var key = BuiltInRegistries.ITEM.getKey(item.getItem());
            if (key.getNamespace().equals("absmod"))
                for (var food : values()) if (key.getPath().equals(food.id)) return food;
            return null;
        }
    }

    public record Wish(Food treat, Food drink) {
        public boolean accepts(Food food) { return food == treat || food == drink; }
    }

    public record Snapshot(UUID soul, int remainingTicks, MilkshakeVariant cup, boolean paired,
                           boolean camp, boolean moon, Wish wish) {}

    public record History(int combinations, int wished, int paired, int camp, int moon, int latest) {
        static final History EMPTY = new History(0, 0, 0, 0, 0, -1);
        public int foodCount() { return PicnicRules.foodCount(combinations); }
        public int count(Food food) { return Integer.bitCount((combinations >>> (food.index * 4)) & 15); }
        public boolean known(int index) { return index >= 0 && index < 20 && (combinations & 1 << index) != 0; }

        History remember(int index, boolean matched, Snapshot table) {
            int bit = 1 << index;
            return new History(combinations | bit, wished | (matched ? bit : 0), paired | (table.paired ? bit : 0),
                    camp | (table.camp ? bit : 0), moon | (table.moon ? bit : 0), index);
        }
    }

    private record Bite(Food food, ItemStack held, ItemStack before, long started) {}

    private static final class Table {
        final UUID soul;
        final WeakReference<BladeSpiritEntity> guest;
        final WeakReference<MilkshakeTrayBlockEntity> tray;
        final BlockPos pos;
        final int slot;
        final ItemStack original;
        final ItemStack diagonal;
        final MilkshakeVariant cup;
        final long invited;
        @Nullable final UUID homecoming;
        boolean paired;
        long served = -1;
        Wish wish;
        Bite bite;

        Table(ServerPlayer player, BladeSpiritEntity spirit, MilkshakeTrayBlockEntity tray, int slot,
              ItemStack original, MilkshakeVariant cup) {
            soul = spirit.soulId();
            guest = new WeakReference<>(spirit);
            this.tray = new WeakReference<>(tray);
            pos = tray.getBlockPos().immutable();
            this.slot = slot;
            this.original = original;
            this.cup = cup;
            invited = now(player);
            homecoming = Homecoming.invited(player);
            diagonal = tray.cup(slot ^ 3);
            paired = !diagonal.isEmpty() && diagonal.getItem() instanceof MilkshakeItem;
        }

        boolean same(BladeSpiritEntity spirit, MilkshakeTrayBlockEntity table, int index, ItemStack cup) {
            return guest.get() == spirit && tray.get() == table && slot == index && original == cup;
        }

        void checkPair(MilkshakeTrayBlockEntity table) {
            paired &= table.cup(slot ^ 3) == diagonal && !diagonal.isEmpty();
        }

        boolean present(ServerPlayer player, boolean verifySoul) {
            var level = player.serverLevel();
            var spirit = guest.get();
            var table = tray.get();
            return eligible(player) && spirit != null && spirit.isAlive() && !spirit.isRemoved()
                    && spirit.level() == level && level.getEntity(spirit.getUUID()) == spirit
                    && player.getUUID().equals(spirit.ownerId()) && soul.equals(spirit.soulId()) && (!verifySoul || spirit.active())
                    && table != null && !table.isRemoved()
                    && level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null
                    && (!verifySoul || level.getBlockEntity(pos) == table)
                    && table.getBlockState().getBlock() instanceof TeaTableBlock.Laid;
        }

        boolean seated(ServerPlayer player) {
            var spirit = guest.get();
            var center = Vec3.atCenterOf(pos);
            return spirit != null && player.distanceToSqr(center) <= 16 && spirit.distanceToSqr(center) <= 16;
        }
    }

    public static Component text(String suffix, Object... args) {
        return Component.translatable("picnic.absmod." + suffix, args);
    }

    public static Component story(MilkshakeVariant cup, Food food, String line) {
        return text("memory." + cup.itemId() + "." + food.id + "." + line);
    }

    public static Wish wish(ServerPlayer player, UUID soul) {
        long day = Math.floorDiv(player.server.overworld().getDayTime(), 24000L);
        int pick = PicnicRules.wish(player.getUUID(), soul, day);
        return new Wish(Food.at(pick % 3), Food.at(3 + pick % 2));
    }

    @Nullable
    public static History read(ServerPlayer player, UUID soul) { return PicnicLedger.read(player, soul); }

    private static long now(ServerPlayer player) { return player.server.overworld().getGameTime(); }

    private static boolean eligible(ServerPlayer player) {
        return player.level().dimension() == Level.OVERWORLD && Expedition.eligible(player)
                && !player.isRemoved() && !player.isChangingDimension() && player.connection.isAcceptingMessages()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    /** A real, accepted invitation replaces only this owner's previous picnic, never another tea service. */
    static void invite(ServerPlayer owner, BladeSpiritEntity spirit, MilkshakeTrayBlockEntity tray, int slot,
                       ItemStack drink) {
        forget(owner);
        if (!eligible(owner) || !(drink.getItem() instanceof MilkshakeItem) || drink.getCount() != 1) return;
        var key = BuiltInRegistries.ITEM.getKey(drink.getItem());
        if (!key.getNamespace().equals("absmod")) return;
        for (var cup : CUPS) if (key.getPath().equals(cup.itemId())) {
            ACTIVE.put(owner, new Table(owner, spirit, tray, slot, drink, cup));
            return;
        }
    }

    static void endInvitation(BladeSpiritEntity spirit, MilkshakeTrayBlockEntity tray, int slot, ItemStack drink) {
        if (tray == null || !(spirit.level().getPlayerByUUID(spirit.ownerId()) instanceof ServerPlayer player)) return;
        var table = ACTIVE.get(player);
        if (table != null && table.served < 0 && table.same(spirit, tray, slot, drink)) forget(player);
    }

    /** Called after the original service has removed its cup, returned the bucket and settled ordinary tea. */
    static void served(ServerPlayer owner, BladeSpiritEntity spirit, MilkshakeTrayBlockEntity tray, int slot, ItemStack cup) {
        var table = ACTIVE.get(owner);
        if (table == null || table.served >= 0 || !table.same(spirit, tray, slot, cup) || !table.present(owner, true)) return;
        if (!table.seated(owner) || read(owner, table.soul) == null) {
            forget(owner);
            owner.sendSystemMessage(text(table.seated(owner) ? "protected" : "too_far"));
            return;
        }
        table.checkPair(tray);
        table.served = now(owner);
        table.wish = wish(owner, table.soul);
        owner.sendSystemMessage(text("served", table.wish.treat.nameText(), table.wish.drink.nameText(),
                WINDOW_TICKS / 20).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    /** An older table can still count for an ordinary picnic, but cannot finish the current trip. */
    public static boolean needsNewInvitation(ServerPlayer owner) {
        var table = ACTIVE.get(owner);
        if (table == null) return false;
        var round = Homecoming.invited(owner);
        return round != null && !round.equals(table.homecoming);
    }

    public static boolean awaiting(ServerPlayer owner) {
        var table = ACTIVE.get(owner);
        return table != null && table.served < 0;
    }

    /** Passive guide hints never open the soul ledger or instantiate a block entity. */
    @Nullable
    public static Snapshot snapshot(ServerPlayer owner) {
        return snapshot(owner, false);
    }

    @Nullable
    private static Snapshot snapshot(ServerPlayer owner, boolean verifySoul) {
        var table = ACTIVE.get(owner);
        if (table == null || table.served < 0) return null;
        int left = PicnicRules.remaining(table.served, now(owner));
        if (left == 0 || !table.present(owner, verifySoul) || !table.seated(owner)) return null;
        return new Snapshot(table.soul, left, table.cup, table.paired, PicnicCamp.nearby(owner, table.pos),
                PicnicRules.moon(owner.level().getDayTime()), table.wish);
    }

    public static void start(ServerPlayer player, ItemStack held) {
        var table = ACTIVE.get(player);
        if (table == null || table.served < 0) return;
        table.bite = null;
        var food = Food.of(held);
        if (food == null || player.getMainHandItem() != held && player.getOffhandItem() != held
                || snapshot(player, true) == null) return;
        table.bite = new Bite(food, held, held.copy(), now(player));
    }

    public static void stop(ServerPlayer player) {
        var table = ACTIVE.get(player);
        if (table != null) table.bite = null;
    }

    /** Observe the actual stack change after vanilla food handling, including its own empty-bottle conversion. */
    private static boolean consumed(Bite bite, ItemStack before, ItemStack result) {
        if (!ItemStack.matches(bite.before, before) || before.getCount() != bite.held.getCount() + 1) return false;
        if (before.getCount() == 1) return bite.food.drink() ? result.is(Items.GLASS_BOTTLE)
                && result.getCount() == 1 : result.isEmpty();
        return ItemStack.matches(bite.held, result) && ItemStack.isSameItemSameComponents(before, result);
    }

    public static boolean finish(ServerPlayer player, ItemStack before, ItemStack result) {
        var table = ACTIVE.get(player);
        if (table == null || table.bite == null) return false;
        var bite = table.bite;
        table.bite = null;
        var scene = snapshot(player, true);
        if (scene == null || !player.isUsingItem() || player.getUseItem() != bite.held || now(player) <= bite.started
                || !consumed(bite, before, result)) return false;
        // Retire the one-use invitation before any callbacks or progress listeners run.
        forget(player);
        var history = read(player, table.soul);
        if (history == null) {
            player.sendSystemMessage(text("protected"));
            return false;
        }
        int index = bite.food.index(table.cup);
        boolean matched = scene.wish.accepts(bite.food);
        var next = history.remember(index, matched, scene);
        if (!next.equals(history)) PicnicLedger.save(player, table.soul, next);
        if (table.homecoming != null) Homecoming.picnic(player, table.homecoming, table.invited, matched);
        BladeAdvancements.award(player, "picnic/share");
        if (matched) BladeAdvancements.award(player, "picnic/wish");
        if (scene.paired) BladeAdvancements.award(player, "picnic/pair");
        if (scene.camp) BladeAdvancements.award(player, "picnic/camp");
        if (scene.moon) BladeAdvancements.award(player, "picnic/moon");
        if (next.foodCount() == PicnicRules.FOODS) BladeAdvancements.award(player, "picnic/album");
        player.sendSystemMessage(text(matched ? "matched" : "shared", bite.food.nameText(), next.foodCount()));
        player.sendSystemMessage(story(table.cup, bite.food, "reply").copy().withStyle(ChatFormatting.LIGHT_PURPLE));
        return true;
    }

    public static void tick(ServerPlayer player) {
        var table = ACTIVE.get(player);
        if (table == null) return;
        if (table.served < 0) {
            var tray = table.tray.get();
            if (tray == null || !table.present(player, true) || now(player) - table.invited > 180
                    || tray.cup(table.slot) != table.original) forget(player);
            else table.checkPair(tray);
        } else if (PicnicRules.remaining(table.served, now(player)) == 0
                || !table.present(player, true) || !table.seated(player)) {
            forget(player);
            if (eligible(player)) player.sendSystemMessage(text("ended"), true);
        }
    }

    public static void forget(ServerPlayer player) { ACTIVE.remove(player); }
    public static void clear() { ACTIVE.clear(); }
}
