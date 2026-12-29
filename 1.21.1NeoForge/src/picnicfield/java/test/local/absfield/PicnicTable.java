package test.local.absfield;

import static test.local.absfield.PicnicField.check;

import com.abyssredemption.absmod.block.MilkshakeTrayBlock;
import com.abyssredemption.absmod.block.MilkshakeTrayBlockEntity;
import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.item.MilkshakeVariant;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.abyssredemption.absmod.spirit.Picnic;
import com.abyssredemption.absmod.spirit.SpiritTransformationService;
import com.abyssredemption.absmod.spirit.TeaKeepsakes;
import com.abyssredemption.absmod.survey.PicnicCamp;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Use the real tray and bell interactions. Only the private test profile supplies the starting kit. */
final class PicnicTable {
    static final BlockPos TABLE = new BlockPos(1, 90, 0);
    static final List<MilkshakeVariant> CUPS = List.of(MilkshakeVariant.PLAIN, MilkshakeVariant.PINK,
            MilkshakeVariant.GOLD, MilkshakeVariant.CHORUS);
    private final List<Picnic.Food> order = new ArrayList<>();
    private BladeSpiritEntity spirit;
    private ItemStack sword, companion;
    private int guests;
    private long invited;
    private Picnic.Wish wish;

    static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("absmod", path); }

    static ItemStack item(String path) { return BuiltInRegistries.ITEM.getOptional(id(path)).orElseThrow().getDefaultInstance(); }

    static void look(ServerPlayer p, boolean away) {
        p.teleportTo(p.serverLevel(), 1.5, 90.125, away ? -5 : -2.75, Set.of(), 0, 9);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    private static void hold(ServerPlayer p, ItemStack stack) { p.setItemInHand(InteractionHand.MAIN_HAND, stack); }

    private static void use(ServerPlayer p, BlockPos pos, double x, double z) {
        p.gameMode.useItemOn(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atLowerCornerOf(pos).add(x, .99, z), Direction.UP, pos, false));
    }

    private static void ring(ServerPlayer p, int slot) {
        use(p, TABLE, MilkshakeTrayBlock.cupX(slot), MilkshakeTrayBlock.cupZ(slot));
    }

    private static MilkshakeTrayBlockEntity tray(ServerPlayer p) {
        return (MilkshakeTrayBlockEntity) p.serverLevel().getBlockEntity(TABLE);
    }

    void setup(ServerPlayer p) {
        var level = p.serverLevel();
        var inv = p.getInventory();
        check(level == p.server.overworld() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && inv.countItem(Items.BUCKET) == 0 && inv.countItem(Items.GLASS_BOTTLE) == 0, "Expected fresh survival kit");
        for (var pos : BlockPos.betweenClosed(TABLE.offset(-7, -1, -8), TABLE.offset(7, -1, 5))) {
            check(level.isEmptyBlock(pos) && level.setBlockAndUpdate(pos.immutable(), Blocks.CHERRY_PLANKS.defaultBlockState()),
                    "Occupied test deck");
        }
        // Keep the path to the tray clear. Use normal block lighting for night-time pictures.
        var glass = BuiltInRegistries.BLOCK.getOptional(id("pink_glowing_glass")).orElseThrow();
        var lamp = BuiltInRegistries.BLOCK.getOptional(id("cherry_floor_lamp")).orElseThrow();
        for (int side : new int[]{-1, 1}) {
            for (int z = -2; z <= 2; z++) {
                level.setBlockAndUpdate(TABLE.offset(side, -1, z), glass.defaultBlockState());
            }
            var pos = TABLE.offset(side * 2, 0, 1);
            DoublePlantBlock.placeAt(level, lamp.defaultBlockState(), pos, 3);
            check(level.getBlockState(pos.above()).is(lamp), "Missing lamp");
        }
        for (int i = 0; i < 9; i++) if (!inv.getItem(i).isEmpty()) {
            check(inv.getItem(18 + i).isEmpty(), "No room for starting kit");
            inv.setItem(18 + i, inv.removeItemNoUpdate(i));
        }
        level.setDayTime(6000);
        look(p, false);
        inv.selected = 0;
        hold(p, item("cherry_tea_table"));
        use(p, TABLE.below(), .5, .5);
        hold(p, item("milkshake_tray"));
        use(p, TABLE, .5, .5);
        check(tray(p) != null && p.getMainHandItem().isEmpty(), "Missing mounted tray");
        hold(p, item("meow_blade"));
        p.getMainHandItem().set(DataComponents.CUSTOM_NAME, Component.literal("April"));
        BladeSoulService.initialize(BladeSoulStore.forInitialization(p.server), p.getMainHandItem(), p.getUUID());
        sword = p.getMainHandItem().copy();
        spirit = SpiritTransformationService.manifest(p);
        inv.setItem(1, item("bond_bell"));
        inv.setItem(2, item("rose_wayfinder"));
        p.inventoryMenu.broadcastFullState();
        check(!PicnicCamp.nearby(p, TABLE) && Picnic.snapshot(p) == null && history(p).latest() == -1,
                "Existing picnic data");
        identity(p);
    }

    private void identity(ServerPlayer p) {
        wish = Picnic.wish(p, spirit.soulId());
        order.add(Picnic.Food.at((wish.treat().ordinal() + 1) % 3));
        order.add(wish.drink());
        for (var food : Picnic.Food.values()) if (!order.contains(food)) order.add(food);
        check(order.size() == 5 && !wish.accepts(order.getFirst()) && wish.accepts(order.get(1)), "Bad meal order");
        System.out.println("PICNIC_OWNER " + p.getUUID() + " team=" + ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow().getTeamId()
                + " spirit=" + spirit.soulId() + " treat=" + wish.treat().id() + " drink=" + wish.drink().id());
    }

    Picnic.Food food(int round) { return order.get(Math.max(0, round - 1) % 5); }

    Picnic.Food treat() { return wish.treat(); }

    static MilkshakeVariant cup(int round) { return CUPS.get(Math.max(0, round - 1) % 5 % 4); }

    Picnic.History history(ServerPlayer p) { return Picnic.read(p, spirit.soulId()); }

    int tea(ServerPlayer p) { return spirit.tea.secondsLeft(p); }

    private static void place(ServerPlayer p, int slot, ItemStack drink) {
        var bell = p.getMainHandItem();
        check(tray(p).cup(slot).isEmpty() && drink.getCount() == 1, "Occupied cup " + slot);
        hold(p, drink);
        ring(p, slot);
        check(p.getMainHandItem().isEmpty() && !tray(p).cup(slot).isEmpty(), "Cup was not placed");
        hold(p, bell);
    }

    void invite(ServerPlayer p, int round) {
        check(p.getMainHandItem().is(item("bond_bell").getItem()) && p.isAlive() && spirit.active()
                && guests == round && !Picnic.awaiting(p) && Picnic.snapshot(p) == null, "Bad invitation " + round);
        place(p, 0, item(cup(round).itemId()));
        if (round == 1) place(p, 3, item(MilkshakeVariant.PINK.itemId()));
        if (round >= 1) companion = tray(p).cup(3);
        p.interactOn(spirit, InteractionHand.MAIN_HAND);
        ring(p, 0);
        check(Picnic.awaiting(p) && Picnic.snapshot(p) == null, "No invitation " + round);
        invited = p.serverLevel().getGameTime();
        if (round == 1) {
            // Re-seat exactly the same flavor. The originally reserved diagonal stack must not count.
            place(p, 3, tray(p).removeCup(3));
            check(tray(p).cup(3) != companion && !tray(p).cup(3).isEmpty(), "Same cup was not replaced");
            companion = tray(p).cup(3);
        }
        p.inventoryMenu.broadcastChanges();
        guests++;
    }

    boolean served(ServerPlayer p, int round) {
        return served(p, round, round >= 2);
    }

    boolean served(ServerPlayer p, int round, boolean moonlitCamp) {
        int buckets = p.getInventory().countItem(Items.BUCKET);
        if (buckets < guests) return false;
        var scene = Picnic.snapshot(p);
        var elapsed = p.serverLevel().getGameTime() - invited;
        check(elapsed >= 32 && buckets == round + 1 && tray(p).cup(0).isEmpty() && !Picnic.awaiting(p)
                && scene != null && scene.soul().equals(spirit.soulId()) && scene.remainingTicks() > 1140
                && scene.cup() == cup(round) && scene.wish().equals(wish) && scene.paired() == (round >= 2)
                && scene.camp() == moonlitCamp && scene.moon() == moonlitCamp
                && (round == 0 || tray(p).cup(3) == companion) && tea(p) > 0, "Wrong serving " + round + " " + scene);
        preserved(p);
        System.out.println("PICNIC_CUP " + round + " flavor=" + scene.cup() + " buckets=" + buckets
                + " elapsed=" + elapsed + " remaining=" + scene.remainingTicks() + " diagonal=" + scene.paired()
                + " camp=" + scene.camp() + " moon=" + scene.moon());
        return true;
    }

    void preserved(ServerPlayer p) {
        var record = BladeSoulStore.find(p.server).orElseThrow().find(spirit.soulId()).orElseThrow();
        check(record.affection().orElseThrow() == 1D && ItemStack.matches(sword, record.carrier().orElseThrow().sword())
                && sword.get(BladeSoulComponents.REFERENCE).soulId().equals(spirit.soulId())
                && spirit.ownerId().equals(p.getUUID()) && spirit.active(), "Sword changed or extra affection");
    }

    boolean reload(ServerPlayer p) {
        var records = BladeSoulStore.find(p.server).orElseThrow().records();
        check(records.size() == 1, "Duplicated spirit");
        var record = records.iterator().next();
        var source = record.carrier().orElseThrow();
        if (!(p.serverLevel().getEntity(source.entityId()) instanceof BladeSpiritEntity loaded) || !loaded.active()) return false;
        spirit = loaded;
        sword = source.sword().copy();
        check(sword.getHoverName().getString().equals("April") && Picnic.snapshot(p) == null && !Picnic.awaiting(p)
                && tea(p) == 0 && p.getInventory().countItem(Items.BUCKET) == 8
                && tray(p).cup(3).is(item("pink_milkshake").getItem()) && TeaKeepsakes.read(p, spirit.soulId()).tasted().size() == 4,
                "Replayed invitation or missing cup/sword");
        preserved(p);
        identity(p);
        return true;
    }

    void resume(ServerPlayer p) {
        check(ItemStack.matches(sword, p.getMainHandItem()), "Original missing before next invitation");
        spirit = SpiritTransformationService.manifest(p);
        preserved(p);
    }

    void recall(ServerPlayer p) {
        recall(p, ItemStack.EMPTY);
    }

    void recall(ServerPlayer p, ItemStack otherBlade) {
        check(Picnic.snapshot(p) == null && !Picnic.awaiting(p), "Dangling picnic");
        var memory = history(p);
        SpiritTransformationService.recall(p, spirit, 0);
        var bag = p.getInventory();
        check(ItemStack.matches(sword, p.getMainHandItem()) && memory.equals(history(p))
                && bag.countItem(sword.getItem()) == (otherBlade.isEmpty() ? 1 : 2), "Recall changed the carrier or memory");
        if (!otherBlade.isEmpty()) {
            check(otherBlade.is(sword.getItem()) && !ItemStack.matches(sword, otherBlade)
                    && bag.items.stream().filter(stack -> ItemStack.matches(sword, stack)).count() == 1
                    && bag.items.stream().filter(stack -> ItemStack.matches(otherBlade, stack)).count() == 1,
                    "The guest blade and combat blade must remain distinct");
        }
        System.out.println("PICNIC_RECALL original=true affection=1 copies=1");
    }
}
