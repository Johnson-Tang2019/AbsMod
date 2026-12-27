package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.landmark.LandmarkEchoes;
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
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** A disposable copy of the survey world. Never inject a site mark or the final reward. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class EchoField {
    private static final long QUEST = 0x56D0715C11000050L;
    private static final int[] TIERS = {4, 1, 2, 4, 1, 3};
    private static final String COMPLETE = "echoes/complete";
    private final boolean quests = "quests".equals(System.getProperty("absfield.matrix"));
    private int stage, next, index;
    private List<String> survey;
    private ServerPlayer first, second;

    public EchoField() {
        if ("echo".equals(System.getProperty("absfield.profile"))) NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean condition, String details) {
        if (!condition) throw new AssertionError(details);
    }

    private static ResourceLocation id(String key) {
        return ResourceLocation.fromNamespaceAndPath("absmod", key);
    }

    private static ItemStack item(String key) {
        return BuiltInRegistries.ITEM.getOptional(id(key)).orElseThrow().getDefaultInstance();
    }

    private static AdvancementHolder goal(ServerPlayer player, String path) {
        var result = player.server.getAdvancements().get(id("progression/" + path));
        check(result != null, "Missing " + path);
        return result;
    }

    private static boolean done(ServerPlayer player, String path) {
        return player.getAdvancements().getOrStartProgress(goal(player, path)).isDone();
    }

    private static boolean quest(ServerPlayer player, int offset) {
        var file = ServerQuestFile.INSTANCE;
        var quest = file.getQuest(QUEST + offset);
        check(quest != null, "Missing quest " + (QUEST + offset));
        return file.getTeamData(player).orElseThrow().isCompleted(quest);
    }

    private static boolean read(String view) {
        return Files.exists(Path.of("../PetalAlpha/book-" + view + ".done"))
                && Files.exists(Path.of("../PetalBeta/book-" + view + ".done"));
    }

    private static void book(ServerPlayer p) {
        p.setItemInHand(InteractionHand.MAIN_HAND, item("field_guide"));
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COMPASS));
        p.inventoryMenu.broadcastFullState();
        p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        var content = p.getMainHandItem().get(DataComponents.WRITTEN_BOOK_CONTENT);
        check(content != null && content.pages().size() == 15, "Server book");
    }

    private static void ready(ServerPlayer p, GuardianKind kind) {
        p.removeAllEffects();
        p.setItemInHand(InteractionHand.MAIN_HAND, item(kind.trophy()));
        p.getCooldowns().removeCooldown(p.getMainHandItem().getItem());
    }

    private static void use(ServerPlayer p, boolean success) {
        var held = p.getMainHandItem();
        var result = p.gameMode.useItem(p, p.level(), held, InteractionHand.MAIN_HAND);
        check(result.consumesAction() == success && p.getMainHandItem().is(held.getItem())
                && p.getMainHandItem().getCount() == 1, "Unexpected trophy use " + result);
        if (success) check(p.getCooldowns().isOnCooldown(held.getItem()), "Cooldown missing");
    }

    private static void move(ServerPlayer p, BlockPos at) {
        p.teleportTo(p.serverLevel(), at.getX() + .5, at.getY() + .05, at.getZ() + .5, Set.of(), 0, 0);
        check(p.blockPosition().equals(at), "Teleport " + at);
    }

    private static BlockPos parse(String value) {
        var parts = value.split(", ");
        return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
    }

    private static void pack(ServerPlayer p, boolean stackable) {
        var inventory = p.getInventory();
        for (int i = 0; i < inventory.items.size(); i++) inventory.setItem(i, new ItemStack(Items.STONE, 64));
        for (var site : Landmark.values()) inventory.setItem(10 + site.ordinal(), item(site.keepsake()));
        var shards = new ItemStack(Items.ECHO_SHARD, 63);
        if (!stackable) shards.set(DataComponents.CUSTOM_NAME, Component.literal("Different stack"));
        inventory.setItem(35, shards);
        check(inventory.getFreeSlot() == -1, "Inventory should be full");
    }

    private static void prizes(ServerPlayer p, int count, boolean completed) {
        check(p.getInventory().countItem(Items.ECHO_SHARD) == count && done(p, COMPLETE) == completed,
                p.getScoreboardName() + " shards=" + p.getInventory().countItem(Items.ECHO_SHARD)
                        + " complete=" + done(p, COMPLETE));
        check(p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(8),
                drop -> drop.getItem().is(Items.ECHO_SHARD)).isEmpty(), "Shard on floor");
    }

    private void controls(GuardianKind kind, String mark, BlockPos outside, BlockPos entrance) {
        move(first, outside);
        ready(first, kind);
        use(first, true);
        check(!done(first, mark), "Outside counted");
        move(first, entrance);
        ready(first, GuardianKind.BELL_HARE);
        use(first, true);
        check(!done(first, mark), "Wrong crest counted");
        ready(first, kind);
        first.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200));
        use(first, false);
        check(!done(first, mark), "Existing effect counted");
        ready(first, kind);
        first.getCooldowns().addCooldown(first.getMainHandItem().getItem(), 50);
        use(first, false);
        check(!done(first, mark), "Cooldown counted");
        ready(first, kind);
        first.setGameMode(GameType.CREATIVE);
        use(first, true);
        first.setGameMode(GameType.SURVIVAL);
        check(!done(first, mark), "Creative counted");
        System.out.println("ECHO_CONTROLS outside wrong effect cooldown creative");
    }

    private void visit(MinecraftServer server) {
        var site = Landmark.values()[index];
        var row = survey.get(index).split("\t");
        var level = server.overworld();
        var center = parse(row[1]);
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(LandmarkSearch.key(site));
        var start = level.getChunkAt(center).getStartForStructure(structure.value());
        check(row[0].equals(site.getSerializedName()) && start != null && start.isValid(), "Survey " + site);
        var piece = (LandmarkPiece)start.getPieces().getFirst();
        var entrance = piece.entrance(site);
        var outside = entrance.relative(piece.getRotation().rotate(Direction.SOUTH));
        check(piece.getRotation().name().equals(row[2]) && !piece.getBoundingBox().isInside(outside), "Rotation");
        var chest = (ChestBlockEntity)level.getBlockEntity(parse(row[3]));
        check(chest != null && chest.getLootTable() == null, "Expected settled survey chest");
        var saved = chest.saveWithFullMetadata(level.registryAccess());
        var kind = GuardianKind.values()[TIERS[index] - 1];
        var mark = "echoes/" + row[0];
        check(kind == site.guardian() && !done(first, mark) && !done(second, mark), "Fresh site");
        if (!done(first, kind.advancement())) first.getAdvancements().award(goal(first, kind.advancement()), "complete");
        if (index == 0) controls(kind, mark, outside, entrance);
        if (index == 5) {
            pack(first, false);
            pack(second, true);
        }
        move(first, entrance);
        ready(first, kind);
        use(first, true);
        check(done(first, mark) && !done(second, mark), "Personal mark leaked");
        move(second, entrance);
        if (!done(second, kind.advancement())) {
            ready(second, kind);
            use(second, true);
            check(!done(second, mark), "Borrowed trophy or teammate victory counted");
            second.getAdvancements().award(goal(second, kind.advancement()), "complete");
        }
        ready(second, kind);
        use(second, true);
        check(done(second, mark) && saved.equals(chest.saveWithFullMetadata(level.registryAccess())), "Second mark or chest");
        ready(first, kind);
        use(first, true);
        ready(second, kind);
        use(second, true);
        prizes(first, index == 5 ? 63 : 0, false);
        prizes(second, index == 5 ? 64 : 0, index == 5);
        System.out.println("ECHO_SITE " + site + " entrance=" + entrance.toShortString() + " personal=2 chest=unchanged");
    }

    private void advance(MinecraftServer server, int tick) throws Exception {
        var a = server.getPlayerList().getPlayerByName("PetalAlpha");
        var b = server.getPlayerList().getPlayerByName("PetalBeta");
        if (stage == 0 || stage == 4) {
            if (a == null || b == null || a == first || b == second || a.tickCount < 90 || b.tickCount < 90) return;
            first = a;
            second = b;
        }
        switch (stage) {
            case 0 -> {
                survey = Files.readAllLines(Path.of("landmarks.tsv"));
                check(survey.size() == 6, "Survey count");
                var team = (PartyTeam)FTBTeamsAPI.api().getManager().createPartyTeam(a, "Echoes", "", Color4I.WHITE);
                team.invite(a, List.of(b.getGameProfile()));
                team.join(b);
                for (var p : List.of(a, b)) {
                    p.setGameMode(p == a ? GameType.SURVIVAL : GameType.ADVENTURE);
                    p.getInventory().clearContent();
                    prizes(p, 0, false);
                    book(p);
                }
                stage++;
            }
            case 1 -> {
                if (read("before")) stage++;
            }
            case 2 -> {
                visit(server);
                if (++index == 6) stage++;
                next = tick + 18;
            }
            case 3 -> {
                if (index == 6) {
                    if (quests) {
                        for (int i = 0; i < 7; i++) check(quest(a, i) && quest(b, i), "FTB " + i);
                    }
                    book(a);
                    book(b);
                    prizes(a, 63, false);
                    prizes(b, 64, true);
                    index++;
                } else if (read("full")) {
                    System.out.println("ECHO_FULL pending=1 stacked=1 shards=63/64");
                    stage++;
                    a.connection.disconnect(Component.literal("ECHO_REJOIN"));
                    b.connection.disconnect(Component.literal("ECHO_REJOIN"));
                }
            }
            case 4 -> {
                prizes(a, 63, false);
                prizes(b, 64, true);
                check(a.getInventory().getItem(35).has(DataComponents.CUSTOM_NAME), "Renamed shard overwritten");
                for (var p : List.of(a, b)) {
                    p.getInventory().setItem(35, ItemStack.EMPTY);
                    book(p);
                }
                prizes(a, 1, true);
                prizes(b, 0, true);
                System.out.println("ECHO_RECONNECTED deferred=1 spent=0");
                stage++;
            }
            case 5 -> {
                if (!read("after")) return;
                check(b.getAdvancements().revoke(goal(b, COMPLETE), "complete"), "Revoke failed");
                for (int i = 0; i < 3; ++i) {
                    LandmarkEchoes.claim(a);
                    LandmarkEchoes.claim(b);
                }
                prizes(a, 1, true);
                prizes(b, 0, false);
                System.out.println("ECHO_PASS quests=" + quests + " claims=2 duplicates=0");
                stage++;
                server.halt(false);
            }
        }
    }

    private void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        int tick = server.getTickCount();
        if (stage >= 6 || tick < next) return;
        try {
            var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            check(server.isDedicatedServer() && server.getPort() == Integer.getInteger("absfield.port", -1)
                    && root.getFileName().toString().equals("absmod-party-" + System.getProperty("absfield.session"))
                    && root.getParent().equals(Path.of("").toAbsolutePath().normalize()), "Isolated survey copy only");
            check(tick < 8400, "Stage timeout");
            advance(server, tick);
        } catch (Throwable error) {
            System.out.println("ECHO_FAIL stage=" + stage + " site=" + index + " " + error);
            error.printStackTrace();
            stage = 6;
            server.halt(false);
        }
    }
}
