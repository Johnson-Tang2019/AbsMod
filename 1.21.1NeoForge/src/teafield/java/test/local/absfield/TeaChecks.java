package test.local.absfield;

import com.abyssredemption.absmod.block.MilkshakeTrayBlock;
import com.abyssredemption.absmod.block.MilkshakeTrayBlockEntity;
import com.abyssredemption.absmod.cat.CatJournalMenu;
import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.item.MilkshakeVariant;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.abyssredemption.absmod.spirit.SpiritGameMenu;
import com.abyssredemption.absmod.spirit.SpiritGameType;
import com.abyssredemption.absmod.spirit.SpiritTransformationService;
import com.abyssredemption.absmod.spirit.TeaKeepsakes;
import com.mojang.authlib.GameProfile;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.Set;
import java.util.UUID;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** All mutations run on the integrated server in a new, private test world. */
final class TeaChecks {
    private static final BlockPos TABLE = new BlockPos(1, 90, 0);
    private static final String FOUR = "keepsakes/four_flavors", GAME = "keepsakes/tea_game";
    private static final long FOUR_QUEST = 0x56D0715C11000060L, GAME_QUEST = 0x56D0715C11000061L;
    private BladeSpiritEntity spirit;
    private ItemStack sword;
    private UUID otherSoul;

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", id)).orElseThrow());
    }

    private static ServerPlayer guest(ServerPlayer p) {
        var other = FakePlayerFactory.get(p.serverLevel(),
                new GameProfile(UUID.fromString("3bc5d66e-1e1b-4a73-9ee9-3b188c568c51"), "TeaVisitor"));
        other.setPos(p.getX() + .5, p.getY(), p.getZ());
        return other;
    }

    private static void hold(ServerPlayer p, ItemStack stack) {
        p.setItemInHand(InteractionHand.MAIN_HAND, stack);
        p.inventoryMenu.broadcastChanges();
    }

    private static void use(ServerPlayer p, BlockPos pos, double x, double z) {
        var at = Vec3.atLowerCornerOf(pos).add(x, .99, z);
        p.gameMode.useItemOn(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(at, Direction.UP, pos, false));
    }

    private static void ring(ServerPlayer p, int slot) {
        use(p, TABLE, MilkshakeTrayBlock.cupX(slot), MilkshakeTrayBlock.cupZ(slot));
    }

    private static MilkshakeTrayBlockEntity tray(ServerPlayer p) {
        return (MilkshakeTrayBlockEntity) p.serverLevel().getBlockEntity(TABLE);
    }

    private static boolean done(ServerPlayer p, String name) {
        var node = p.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + name));
        check(node != null, "unregistered " + name);
        return p.getAdvancements().getOrStartProgress(node).isDone();
    }

    private TeaKeepsakes.History history(ServerPlayer p) {
        return TeaKeepsakes.read(p, spirit.soulId());
    }

    void prepare(ServerPlayer p) {
        var level = p.serverLevel();
        for (int x = -7; x <= 7; ++x) for (int z = -8; z <= 5; ++z)
            level.setBlockAndUpdate(new BlockPos(x, 89, z), Blocks.CHERRY_PLANKS.defaultBlockState());
        level.setDayTime(1000);
        p.teleportTo(level, 1.5, 90, -4, Set.of(), 0, 7);
        p.getInventory().selected = 0;
        hold(p, item("cherry_tea_table"));
        use(p, TABLE.below(), .5, .5);
        hold(p, item("milkshake_tray"));
        use(p, TABLE, .5, .5);
        check(tray(p) != null && p.getMainHandItem().isEmpty(), "mount tray");
        for (int i = 0; i < 4; i++) {
            hold(p, item(TeaKeepsakes.FLAVORS.get(i).itemId()));
            ring(p, i);
            check(!tray(p).cup(i).isEmpty(), "put cup " + i);
        }
        hold(p, item("meow_blade"));
        p.getMainHandItem().set(DataComponents.CUSTOM_NAME, Component.literal("April"));
        BladeSoulService.initialize(BladeSoulStore.forInitialization(p.server), p.getMainHandItem(), p.getUUID());
        sword = p.getMainHandItem().copy();
        spirit = SpiritTransformationService.manifest(p);
        check(history(p).tasted().isEmpty() && !done(p, FOUR) && !done(p, GAME), "unexpected prior progress");
        p.getInventory().selected = 1;
        hold(p, item("bond_bell"));
    }

    void invite(ServerPlayer p) {
        p.interactOn(spirit, InteractionHand.MAIN_HAND);
        ring(p, 0);
        var other = guest(p);
        hold(other, ItemStack.EMPTY);
        ring(other, 0);
        check(tray(p).cup(0).isEmpty() && other.getInventory().countItem(item("milkshake").getItem()) == 1,
                "guest did not retrieve the invited cup");
        hold(other, item("milkshake"));
        ring(other, 0);
        check(!tray(p).cup(0).isEmpty() && !spirit.tea.tick(spirit, p.serverLevel()) && history(p).tasted().isEmpty()
                && !done(p, "spirit_tea") && spirit.tea.secondsLeft(p) == 0, "same flavor replacement credited");
        ring(p, 0);
        start(p, spirit, SpiritGameType.TIC_TAC_TOE);
        System.out.println("TEA_RACE guest_replaced=true progress=0");
    }

    boolean served(ServerPlayer p, int count) {
        if (p.getInventory().countItem(Items.BUCKET) < count) return false;
        int size = Math.min(count, 4);
        check(p.getInventory().countItem(Items.BUCKET) == count && tray(p).cup((count - 1) % 4).isEmpty()
                && history(p).tasted().equals(Set.copyOf(TeaKeepsakes.FLAVORS.subList(0, size)))
                && done(p, "spirit_tea") && done(p, FOUR) == (size == 4)
                && spirit.tea.secondsLeft(p) > 0 && spirit.tea.secondsLeft(guest(p)) == 0
                && history(guest(p)).tasted().isEmpty(), "bad serving " + count);
        var record = BladeSoulStore.find(p.server).orElseThrow().find(spirit.soulId()).orElseThrow();
        check(record.affection().orElseThrow() == 1D && ItemStack.matches(sword, record.carrier().orElseThrow().sword()),
                "changed original or repeated affection");
        System.out.println("TEA_SERVED cups=" + count + " flavors=" + size + " affection=1 original=true");
        return true;
    }

    private static SpiritGameMenu start(ServerPlayer p, BladeSpiritEntity spirit, SpiritGameType type) {
        SpiritGameMenu.open(p, spirit, type, () -> {});
        return (SpiritGameMenu) p.containerMenu;
    }

    private static void finish(ServerPlayer p, SpiritGameMenu game) {
        check(!game.clickMenuButton(guest(p), 0), "another player took a turn");
        int limit = game.gameType().cellCount();
        for (int turn = 0; turn < limit && game.result() == 0; turn++) {
            int cell = 0;
            while (cell < limit && !game.canSelect(cell)) cell++;
            check(cell < limit && game.clickMenuButton(p, cell), "no legal move");
        }
        check(game.result() != 0 && done(p, game.gameType().advancement()), "incomplete board");
    }

    void rematch(ServerPlayer p) {
        var old = (SpiritGameMenu) p.containerMenu;
        finish(p, old);
        check(history(p).game() == null && !done(p, GAME), "pre-tea game counted");
        check(old.clickMenuButton(p, SpiritGameMenu.RESTART), "could not start new game");
        finish(p, old);
        check(done(p, GAME) && !done(p, FOUR) && history(p).game() == SpiritGameType.TIC_TAC_TOE
                && history(p).cup() == MilkshakeVariant.PLAIN && spirit.tea.secondsLeft(p) == 0, "new game not credited");
        finish(p, start(p, spirit, SpiritGameType.GOMOKU));
        check(!old.clickMenuButton(p, SpiritGameMenu.RESTART) && history(p).game() == SpiritGameType.TIC_TAC_TOE,
                "game replayed a used invitation");
        p.closeContainer();
        ring(p, 1);
        System.out.println("TEA_REMATCH preexisting=false restart=true extra=false");
    }

    void isolate(ServerPlayer p) {
        p.getInventory().selected = 6;
        hold(p, item("meow_blade"));
        var blade = p.getMainHandItem();
        otherSoul = BladeSoulService.initialize(BladeSoulStore.forInitialization(p.server), blade, p.getUUID()).soulId();
        var other = SpiritTransformationService.manifest(p);
        finish(p, start(p, other, SpiritGameType.TIC_TAC_TOE));
        p.closeContainer();
        check(TeaKeepsakes.read(p, otherSoul).tasted().isEmpty() && TeaKeepsakes.read(p, otherSoul).game() == null
                && spirit.tea.secondsLeft(p) > 0, "tea shared with second spirit");
        SpiritTransformationService.recall(p, other, 6);
        p.getInventory().selected = 1;
        start(p, spirit, SpiritGameType.REVERSI);
        ring(p, 2);
    }

    void journal(ServerPlayer p) {
        finish(p, (SpiritGameMenu) p.containerMenu);
        check(history(p).cup() == MilkshakeVariant.PLAIN && spirit.tea.secondsLeft(p) > 0, "stale game used newer cup");
        p.closeContainer();
        p.gameMode.useItem(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        check(p.containerMenu instanceof CatJournalMenu, "bell did not open partners");
        System.out.println("TEA_ISOLATION fake_guest=true second_soul=true replaced_invite=true");
    }

    void guiGame(ServerPlayer p) {
        var menu = (SpiritGameMenu) p.containerMenu;
        check(menu.gameType() == SpiritGameType.GOMOKU, "selected wrong game");
        finish(p, menu);
        check(history(p).game() == SpiritGameType.GOMOKU && history(p).cup() == MilkshakeVariant.GOLD
                && spirit.tea.secondsLeft(p) == 0, "journal game missing");
    }

    void lastFlavor(ServerPlayer p) {
        p.closeContainer();
        ring(p, 3);
    }

    void expire(ServerPlayer p) {
        var menu = start(p, spirit, SpiritGameType.REVERSI);
        // Advance the isolated world's clock only for this assertion, without ticking unrelated systems.
        var time = p.server.getWorldData().overworldData();
        long now = time.getGameTime();
        try {
            time.setGameTime(now + 6000);
            check(spirit.tea.secondsLeft(p) == 0, "expired invitation active");
            spirit.tea.tick(spirit, p.serverLevel());
        } finally {
            time.setGameTime(now);
        }
        finish(p, menu);
        check(history(p).cup() == MilkshakeVariant.GOLD && spirit.tea.secondsLeft(p) == 0, "expired game consumed");
        p.closeContainer();
        var bell = p.getMainHandItem();
        hold(p, item("chorus_milkshake"));
        ring(p, 0);
        hold(p, bell);
        ring(p, 0);
        System.out.println("TEA_EXPIRE advanced=6000 stale=false");
    }

    private boolean quests(ServerPlayer p) {
        var quests = ServerQuestFile.INSTANCE;
        var team = quests.getTeamData(p).orElseThrow();
        return team.isCompleted(quests.getQuest(FOUR_QUEST)) && team.isCompleted(quests.getQuest(GAME_QUEST));
    }

    boolean save(ServerPlayer p) {
        if (!quests(p)) return false;
        check(TeaKeepsakes.read(p, otherSoul).tasted().isEmpty() && spirit.tea.secondsLeft(p) > 0, "bad pending state");
        p.gameMode.useItem(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        return true;
    }

    void checkpoint(ServerPlayer p) {
        p.closeContainer();
        check(spirit.tea.secondsLeft(p) > 0 && history(p).cup() == MilkshakeVariant.GOLD, "no pending tea to test");
        p.server.saveEverything(true, true, true);
    }

    boolean reopen(ServerPlayer p) {
        var records = BladeSoulStore.find(p.server).orElseThrow().records();
        var record = records.stream().filter(r -> r.form().equals("spirit")).findFirst().orElseThrow();
        var source = record.carrier().orElseThrow();
        if (!(p.serverLevel().getEntity(source.entityId()) instanceof BladeSpiritEntity loaded) || !loaded.active()
                || !quests(p)) return false;
        spirit = loaded;
        sword = source.sword().copy();
        check(history(p).tasted().size() == 4 && history(p).cup() == MilkshakeVariant.GOLD
                && history(p).game() == SpiritGameType.GOMOKU && spirit.tea.secondsLeft(p) == 0
                && done(p, FOUR) && done(p, GAME) && record.affection().orElseThrow() == 1D, "reopen lost notes or replayed tea");
        finish(p, start(p, spirit, SpiritGameType.REVERSI));
        check(history(p).cup() == MilkshakeVariant.GOLD && p.getInventory().countItem(Items.BUCKET) == 5,
                "replayed invitation after reopening");
        p.closeContainer();
        p.getInventory().selected = 1;
        p.gameMode.useItem(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        return true;
    }

    void recall(ServerPlayer p) {
        p.closeContainer();
        p.getInventory().selected = 0;
        SpiritTransformationService.recall(p, spirit, 0);
        check(ItemStack.matches(sword, p.getMainHandItem()) && history(p).tasted().size() == 4,
                "recall did not restore exact sword or destroyed journal");
    }
}
