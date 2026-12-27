package test.local.absfield;

import com.abyssredemption.absmod.cat.CatGenetics;
import com.abyssredemption.absmod.cat.CatGenome;
import com.abyssredemption.absmod.cat.CatHomeGoal;
import com.abyssredemption.absmod.cat.CatJournalMenu;
import com.abyssredemption.absmod.cat.CatLife;
import com.abyssredemption.absmod.cat.CatNestBlock;
import com.abyssredemption.absmod.item.GentleBrushItem;
import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.landmark.LandmarkPiece;
import com.abyssredemption.absmod.landmark.LandmarkSearch;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Driver for two real players and three tame cats. Movement between surveyed sites is assisted.
 * All marks, orders, rest goals, postcard receipts and quest progress come from the installed mod. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class OutingField {
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final String[] NAMES = {"Aster", "Birch", "Cove"};
    private static final int[] ROUTE = {1, 0, 2, 3, 4, 5, 1};
    private final boolean quests = "quests".equals(System.getProperty("absfield.matrix"));
    private final Cat[] cats = new Cat[3];
    private final UUID[] ids = new UUID[3];
    private final CatGenome[] genes = new CatGenome[3];
    private final BlockPos[] beds = new BlockPos[3];
    private int stage, index, next, started, readyAt;
    private BlockPos destination;
    private ServerPlayer a, b;
    private List<String> survey;

    public OutingField() {
        if ("outing".equals(System.getProperty("absfield.profile"))) NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("absmod", name);
    }

    private static void hold(ServerPlayer player, String name) {
        player.setItemInHand(MAIN, BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow().getDefaultInstance());
        player.inventoryMenu.broadcastFullState();
    }

    private static boolean done(ServerPlayer p, String key) {
        var goal = p.server.getAdvancements().get(id("progression/outings/" + key));
        check(goal != null, "Missing personal goal " + key);
        return p.getAdvancements().getOrStartProgress(goal).isDone();
    }

    private static CompoundTag books(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("absmod:cat_outings");
    }

    private ServerPlayer owner(int i) { return i == 2 ? b : a; }

    private void expect(int i, int waiting, int saved) {
        var name = ids[i].toString();
        var p = owner(i);
        var row = books(p).getCompound(name);
        check(row.getCompound("pending").size() == waiting && row.getCompound("album").size() == saved,
                NAMES[i] + " expected " + waiting + "/" + saved + " got " + row);
        check(!books(p == a ? b : a).contains(name), "Owner leak");
        var cat = cats[i];
        check(cat.isOwnedBy(p) && cat.isAlive() && cat.getUUID().equals(ids[i])
                && genes[i].equals(((CatGenetics)cat).absmod$getGenome()), "Owner, entity or genome changed");
    }

    private static void move(ServerPlayer p, BlockPos pos) {
        p.teleportTo(p.serverLevel(), pos.getX() + .5, pos.getY(), pos.getZ() + .5, Set.of(), 180, 18);
        p.fallDistance = 0;
    }

    private static void place(Cat cat, BlockPos pos) {
        cat.teleportTo(pos.getX() + .5, pos.getY(), pos.getZ() + .5);
        cat.setDeltaMovement(Vec3.ZERO);
        cat.fallDistance = 0;
    }

    private BlockPos stop(ServerLevel level, int which) {
        var row = survey.get(which).split("\t");
        var site = Landmark.values()[which];
        var xyz = row[1].split(", ");
        var center = new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(LandmarkSearch.key(site));
        var start = level.getChunkAt(center).getStartForStructure(structure.value());
        check(row[0].equals(site.getSerializedName()) && start != null && start.isValid(), "Survey " + site);
        var piece = (LandmarkPiece)start.getPieces().getFirst();
        var entrance = piece.entrance(site);
        level.getChunkAt(entrance);
        var box = piece.getBoundingBox();
        for (var pos : BlockPos.withinManhattan(entrance, 5, 4, 5)) {
            var other = pos.east();
            if (box.isInside(pos) && box.isInside(other) && clear(level, pos) && clear(level, other)) return pos.immutable();
        }
        throw new AssertionError("No walkable survey floor at " + site);
    }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && level.getFluidState(pos).isEmpty() && level.getFluidState(pos.above()).isEmpty();
    }

    private void prepare(ServerLevel world) {
        var mill = stop(world, 1);
        var center = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, mill.south(30)).above(3);
        // Build a fenced, lit test yard in the disposable copy. No exposed edge or other dimension.
        for (var pos : BlockPos.betweenClosed(center.offset(-7, -1, -5), center.offset(7, 3, 6))) {
            int x = Math.abs(pos.getX() - center.getX()), z = pos.getZ() - center.getZ();
            boolean wall = x == 7 || z == -5 || z == 6;
            var block = pos.getY() < center.getY() ? Blocks.CHERRY_PLANKS
                    : wall ? pos.getY() == center.getY() ? Blocks.SEA_LANTERN : Blocks.GLASS : Blocks.AIR;
            world.setBlockAndUpdate(pos, block.defaultBlockState());
        }
        for (int i = 0; i < cats.length; i++) {
            var p = owner(i);
            var bed = beds[i] = center.offset((i - 1) * 4, 0, 0);
            move(p, bed.south(3));
            hold(p, i == 1 ? "cherry_cat_cushion" : "cat_nest");
            var floor = bed.below();
            var hit = new BlockHitResult(Vec3.atBottomCenterOf(bed), Direction.UP, floor, false);
            check(p.gameMode.useItemOn(p, world, p.getMainHandItem(), MAIN, hit).consumesAction()
                    && world.getBlockState(bed).getBlock() instanceof CatNestBlock, "Place " + i);
            var cat = cats[i] = EntityType.CAT.create(world);
            check(cat != null, "Cat creation");
            cat.tame(p);
            cat.setOrderedToSit(true);
            cat.setCustomName(Component.literal(NAMES[i]));
            cat.moveTo(Vec3.atBottomCenterOf(bed.south()), 180, 0);
            check(world.addFreshEntity(cat), "Add cat");
            ids[i] = cat.getUUID();
            genes[i] = ((CatGenetics)cat).absmod$getGenome();
            expect(i, 0, 0);
        }
        hold(a, "gentle_brush");
        hold(b, "gentle_brush");
        move(a, beds[0].south(3));
        move(b, beds[1].south(3));
        check(!b.interactOn(cats[1], MAIN).consumesAction(), "Brush someone else's cat");
        move(b, beds[2].south(3));
        brush(0);
        expect(0, 0, 0);
        System.out.println("OUTING_CONTROLS outside=true foreign=true");
    }

    private void brush(int i) {
        var cat = cats[i];
        var p = owner(i);
        System.out.println("OUTING_BRUSH cat=" + NAMES[i] + " age=" + cat.tickCount
                + " position=" + cat.blockPosition().toShortString() + " visible=" + (p.serverLevel().getEntity(ids[i]) == cat));
        check(p.interactOn(cat, MAIN).consumesAction() && cat.isOrderedToSit()
                && p.getMainHandItem().getCount() == 1, "Brush, order or brush count " + i);
        if (i == 0) readyAt = cat.tickCount + GentleBrushItem.RESPONSE_TICKS + 2;
    }

    private void travel(ServerLevel world) {
        int which = ROUTE[index];
        var at = stop(world, which);
        if (index == 0) {
            for (int i = 1; i < cats.length; i++) {
                move(owner(i), at);
                place(cats[i], at.east());
                brush(i);
                expect(i, 1, 0);
                move(owner(i), beds[i].south(3));
                place(cats[i], beds[i].south());
            }
        }
        move(a, at);
        place(cats[0], at.east());
        destination = at;
    }

    private void visit() {
        var old = books(a).copy();
        brush(0);
        expect(0, Math.min(index + 1, 6), 0);
        if (index == 6) check(old.equals(books(a)), "Duplicate visit changed original stamp");
        check(!done(a, "first") && !done(b, "first"), "Premature outing");
        System.out.println("OUTING_SITE " + Landmark.values()[ROUTE[index]] + " at=" + destination.toShortString());
        destination = null;
    }

    private void bind(int i) {
        var p = owner(i);
        var bed = beds[i];
        move(p, bed.south(3));
        hold(p, "bond_bell");
        check(p.interactOn(cats[i], MAIN).consumesAction(), "Select cat " + i);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(bed), Direction.UP, bed, false);
        check(p.gameMode.useItemOn(p, p.level(), p.getMainHandItem(), MAIN, hit).consumesAction()
                && !cats[i].isOrderedToSit() && CatLife.store(p).home(ids[i]) != null, "Bind cat " + i);
    }

    private boolean rested(int i) {
        var visit = CatLife.store(owner(i)).visit(owner(i).getUUID(), ids[i]);
        return visit != null && visit.spot().pos().equals(beds[i]) && cats[i].isLying()
                && ((CatHomeGoal.Carrier)cats[i]).absmod$homeGoal().isResting();
    }

    private static void bell(ServerPlayer p) {
        hold(p, "bond_bell");
        check(p.gameMode.useItem(p, p.level(), p.getMainHandItem(), MAIN).consumesAction()
                && p.containerMenu instanceof CatJournalMenu, "Open bell");
    }

    private static boolean read(String stage) {
        return Files.exists(Path.of("../PetalAlpha/" + stage + ".done"))
                && Files.exists(Path.of("../PetalBeta/" + stage + ".done"));
    }

    private boolean clients(MinecraftServer server) {
        var first = server.getPlayerList().getPlayerByName("PetalAlpha");
        var second = server.getPlayerList().getPlayerByName("PetalBeta");
        if (first == null || second == null || first == a || second == b || first.tickCount < 80 || second.tickCount < 80)
            return false;
        a = first;
        b = second;
        return true;
    }

    private void restoreCats(MinecraftServer server) {
        for (int i = 0; i < cats.length; i++) {
            cats[i] = (Cat)server.overworld().getEntity(ids[i]);
            check(cats[i] != null, "Missing cat on rejoin");
        }
    }

    private void quit() {
        for (var p : List.of(a, b)) p.connection.disconnect(Component.literal("OUTING_REJOIN"));
    }

    private void progress(MinecraftServer server, int tick) throws Exception {
        var level = server.overworld();
        switch (stage) {
            case 0 -> {
                if (!clients(server)) return;
                survey = Files.readAllLines(Path.of("landmarks.tsv"));
                var team = (PartyTeam)FTBTeamsAPI.api().getManager().createPartyTeam(a, "Postcards", "", Color4I.WHITE);
                team.invite(a, List.of(b.getGameProfile()));
                team.join(b);
                for (var p : List.of(a, b)) {
                    p.setGameMode(GameType.SURVIVAL);
                    p.getInventory().clearContent();
                    check(books(p).isEmpty(), "Not a fresh player");
                }
                prepare(level);
                next = tick + 45;
            }
            case 1 -> {
                if (destination == null) {
                    travel(level);
                    started = tick;
                    return;
                }
                // The brush cooldown follows the cat's entity age, which pauses in unready chunks.
                check(tick - started < 420, "Unready cat age=" + cats[0].tickCount + " need=" + readyAt);
                if (cats[0].tickCount < readyAt || tick - started < 8 || level.getEntity(ids[0]) != cats[0]) return;
                visit();
                next = tick + 8;
                if (++index < ROUTE.length) return;
                move(a, beds[0].south(3));
                place(cats[0], beds[0].south());
            }
            case 2 -> {
                expect(0, 6, 0);
                expect(1, 1, 0);
                expect(2, 1, 0);
                bell(a);
                bell(b);
            }
            case 3 -> {
                if (!read("waiting")) return;
                quit();
            }
            case 4 -> {
                if (!clients(server)) return;
                restoreCats(server);
                expect(0, 6, 0);
                expect(1, 1, 0);
                expect(2, 1, 0);
                bind(1);
                bind(2);
                started = tick;
            }
            case 5 -> {
                check(tick - started < 240, "First two cats did not settle");
                if (!rested(1) || !rested(2)) return;
                expect(0, 6, 0);
                expect(1, 0, 1);
                expect(2, 0, 1);
                check(done(a, "first") && done(b, "first") && !done(a, "album") && !done(b, "album"), "First goals");
                System.out.println("OUTING_REST cushion=1 nest=1 other=0");
                bind(0);
                started = tick;
            }
            case 6 -> {
                check(tick - started < 240, "Aster did not settle");
                if (!rested(0)) return;
                expect(0, 0, 6);
                expect(1, 0, 1);
                expect(2, 0, 1);
                check(done(a, "album") && !done(b, "album"), "Shared party leaked personal album");
                System.out.println("OUTING_REST nest=6 other=1 peer=1");
                next = tick + 40;
            }
            case 7 -> {
                quit();
            }
            case 8 -> {
                if (!clients(server)) return;
                restoreCats(server);
                expect(0, 0, 6);
                expect(1, 0, 1);
                expect(2, 0, 1);
                bell(a);
                bell(b);
            }
            case 9 -> {
                if (!read("album")) return;
                if (quests) {
                    var file = ServerQuestFile.INSTANCE;
                    for (var p : List.of(a, b)) {
                        var data = file.getTeamData(p).orElseThrow();
                        for (int id : new int[]{0x62, 0x63}) check(data.isCompleted(
                                file.getQuest(0x56D0715C11000000L + id)), "Shared FTB " + id);
                    }
                }
                check(books(a).size() == 2 && books(b).size() == 1, "Unexpected records");
                for (var p : List.of(a, b)) check(p.getInventory().countItem(
                        BuiltInRegistries.ITEM.getOptional(id("bond_bell")).orElseThrow()) == 1
                        && p.getInventory().getFreeSlot() == 1, "Unexpected reward");
                System.out.println("OUTING_PASS quests=" + quests + " players=2 cats=3 albums=6/1/1 reconnects=2");
                server.halt(false);
            }
        }
        stage++;
    }

    private void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        int tick = server.getTickCount();
        if (stage >= 10 || tick < next) return;
        try {
            var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            check(server.isDedicatedServer() && server.getPort() == Integer.getInteger("absfield.port", -1)
                    && root.getFileName().toString().equals("absmod-party-" + System.getProperty("absfield.session"))
                    && root.getParent().equals(Path.of("").toAbsolutePath().normalize()), "Isolated survey copy only");
            check(tick < 8200, "Stage timeout");
            progress(server, tick);
        } catch (Throwable error) {
            System.out.println("OUTING_FAIL stage=" + stage + " site=" + index + " " + error);
            error.printStackTrace();
            stage = 10;
            server.halt(false);
        }
    }
}
