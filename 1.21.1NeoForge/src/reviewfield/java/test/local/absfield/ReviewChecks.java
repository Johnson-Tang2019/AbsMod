package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.item.Petalweaver;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.task.AdvancementTask;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Server-thread evidence. Only the arena, normal equipment and player positioning are assisted. */
final class ReviewChecks {
    static final BlockPos ALTAR = new BlockPos(0, 99, 0);
    static final List<String> GOALS = List.of("clear", "again", "clean", "overworld", "nether", "end");
    private static final String ROOT = "absmod:guardian_reviews";
    private static final GuardianKind HARE = GuardianKind.BELL_HARE;
    private static final String VICTORY = "progression/bell_hare_victory";
    private UUID owner;
    private GuardianEncounter hare;
    private int gestures, rounds, deaths, hits, losses, firstTicks, lastTicks;
    private float previous;
    private String problem;

    record Battle(int round, boolean alive, boolean gone, int ticks, int hits, int losses, float hp,
                  boolean awake, double x, double z, float absorption) {}
    record Record(int wins, int best, int last, int hits, int losses, int clean) {}

    static void check(boolean condition, String detail) {
        if (!condition) throw new AssertionError(detail);
    }

    static Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(name)).orElseThrow();
    }

    void listen(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, true, PlayerInteractEvent.RightClickBlock.class, event -> {
            if (event.getEntity() instanceof ServerPlayer p && p.getUUID().equals(owner)
                    && event.getHand() == InteractionHand.MAIN_HAND && event.getPos().equals(ALTAR)
                    && event.getFace() == Direction.UP && p.isShiftKeyDown()) gestures++;
        });
        bus.addListener((EntityJoinLevelEvent event) -> {
            if (event.getLevel().isClientSide() || !(event.getEntity() instanceof GuardianEncounter guardian)) return;
            if (guardian.kind() != HARE || guardian.isNoAi() || guardian.awakened()
                    || guardian.getHealth() != HARE.health() || guardian.getMaxHealth() != HARE.health()
                    || guardian.level().dimension() != Level.OVERWORLD || hare != null && !hare.isRemoved())
                problem = "not a fresh full-health Bell Hare";
            hare = guardian;
            hits = losses = lastTicks = 0;
            previous = guardian.getHealth();
            System.out.println("REVIEW_SPAWN round=" + ++rounds + " id=" + guardian.getUUID()
                    + " hp=" + previous + " ai=" + !guardian.isNoAi());
        });
        bus.addListener(this::damage);
        bus.addListener((LivingDeathEvent event) -> {
            if (event.getEntity() != hare) return;
            if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !p.getUUID().equals(owner)
                    || !hare.awakened() || previous != 0 || hits < 2) problem = "not a real player victory";
            ++deaths;
            lastTicks = hare.tickCount;
            if (deaths == 1) firstTicks = lastTicks;
            System.out.println("REVIEW_DEATH round=" + rounds + " tick=" + lastTicks
                    + " hits=" + hits + " losses=" + losses);
        });
        bus.addListener((AdvancementProgressEvent event) -> {
            if (event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                    || !(event.getEntity() instanceof ServerPlayer p) || !event.getAdvancementProgress().isDone()) return;
            var id = event.getAdvancement().id();
            if (id.getNamespace().equals("absmod") && (id.getPath().equals(VICTORY)
                    || id.getPath().startsWith("progression/review/")))
                System.out.println("REVIEW_EARN " + id + " owner=" + p.getUUID() + " round=" + rounds);
        });
    }

    private void damage(LivingDamageEvent.Post event) {
        if (hare == null) return;
        if (event.getEntity() == hare) {
            float after = hare.getHealth();
            if (after >= previous) return;
            if (!(event.getSource().getDirectEntity() instanceof ServerPlayer p) || !p.getUUID().equals(owner)
                    || !p.getMainHandItem().is(item(rounds == 3 ? "dark_meow_blade_stage_7" : "meow_blade_stage_9"))
                    || hare.isNoAi()) problem = "untracked damage";
            System.out.println("REVIEW_HIT round=" + rounds + " n=" + ++hits + " tick=" + hare.tickCount
                    + " from=" + previous + " to=" + after + " awake=" + hare.awakened());
            previous = after;
        } else if (event.getEntity() instanceof ServerPlayer p && p.getUUID().equals(owner)
                && event.getSource().getDirectEntity() == hare) {
            float absorbed = event.getReduction(DamageContainer.Reduction.ABSORPTION);
            if (event.getNewDamage() <= 0 && absorbed <= 0) return;
            if (absorbed <= 0 || event.getNewDamage() != 0 || p.getHealth() != p.getMaxHealth())
                problem = "the apple did not fully absorb the hit";
            System.out.println("REVIEW_LOSS round=" + rounds + " n=" + ++losses + " tick=" + hare.tickCount
                    + " absorbed=" + absorbed + " hpLoss=" + event.getNewDamage() + " remaining=" + p.getAbsorptionAmount());
        }
    }

    void setup(ServerPlayer p, boolean reopen) {
        owner = p.getUUID();
        if (reopen) return;
        var level = p.serverLevel();
        for (var pos : BlockPos.betweenClosed(-10, 99, -10, 10, 99, 40))
            level.setBlockAndUpdate(pos, pos.equals(ALTAR) ? Blocks.CHERRY_PLANKS.defaultBlockState()
                    : Blocks.SMOOTH_QUARTZ.defaultBlockState());
        var bag = p.getInventory();
        bag.clearContent();
        bag.setItem(0, new ItemStack(item("cherry_crystal"), 4));
        bag.setItem(1, item("meow_blade_stage_9").getDefaultInstance());
        bag.setItem(2, item("field_guide").getDefaultInstance());
        bag.setItem(3, Items.GOLDEN_APPLE.getDefaultInstance());
        bag.setItem(4, item("dark_meow_blade_stage_7").getDefaultInstance());
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CARROT, 3));
        p.setItemSlot(EquipmentSlot.HEAD, Items.DIAMOND_HELMET.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.CHEST, Items.DIAMOND_CHESTPLATE.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.LEGS, Items.DIAMOND_LEGGINGS.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.FEET, Items.DIAMOND_BOOTS.getDefaultInstance());
        p.inventoryMenu.broadcastFullState();
        place(p, .5, 2.85);
    }

    static void place(ServerPlayer p, double x, double z) {
        p.teleportTo(p.serverLevel(), x, 100.125, z, Set.of(), 180, 0);
        p.setDeltaMovement(Vec3.ZERO);
    }

    Battle sample(ServerPlayer p) {
        check(problem == null, problem);
        if (hare == null) return new Battle(0, false, true, 0, 0, 0, 0, false, 0, 0, p.getAbsorptionAmount());
        check(gestures == rounds && !hare.isNoAi(), "missing ritual or disabled combat");
        return new Battle(rounds, hare.isAlive(), hare.isRemoved(), hare.tickCount, hits, losses, hare.getHealth(),
                hare.awakened(), hare.getX(), hare.getZ(), p.getAbsorptionAmount());
    }

    private static boolean earned(ServerPlayer p, String path) {
        var advancement = p.server.getAdvancements().get(Petalweaver.id(path));
        check(advancement != null, "missing " + path);
        return p.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static boolean task(ServerPlayer p, int suffix, String path) {
        var file = ServerQuestFile.INSTANCE;
        var quest = file.getQuest(0x56D0715C11000000L + suffix);
        check(quest != null && quest.getTasks().size() == 1 && quest.getRewards().isEmpty(), "unexpected quest " + path);
        var action = quest.getTasks().iterator().next();
        check(action instanceof AdvancementTask && action.getId() == 0x56D0715C22000000L + suffix, "task id " + path);
        var data = new CompoundTag();
        action.writeData(data, p.registryAccess());
        check(data.getString("advancement").equals("absmod:" + path), "task binding " + path);
        return file.getTeamData(p).orElseThrow().isCompleted(quest);
    }

    Record verify(ServerPlayer p, String phase, int attempts, int wins, boolean reopened) {
        check(problem == null, problem);
        check(p.getUUID().equals(owner) && p.isAlive() && p.level().dimension() == Level.OVERWORLD
                && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !p.getAbilities().invulnerable
                && p.serverLevel().getBlockState(ALTAR).is(Blocks.CHERRY_PLANKS), "not a survival duel");
        check(p.level().getEntitiesOfClass(GuardianEncounter.class, new AABB(ALTAR).inflate(48),
                GuardianEncounter::isAlive).isEmpty(), "encounter still running");
        check(reopened ? gestures == 0 && rounds == 0 && deaths == 0
                : rounds == attempts && gestures == attempts && deaths == wins, "unexpected encounter count");
        var bag = p.getInventory();
        int crests = bag.countItem(item(HARE.trophy()));
        int crystals = bag.countItem(item("cherry_crystal")), carrots = bag.countItem(Items.CARROT);
        check(GuardianRewards.pending(p, HARE) == 0 && crests == wins && crystals == 4 - attempts
                && carrots == 3 - attempts, "wrong rewards or offerings " + crests + "/" + crystals + "/" + carrots);
        check(p.getStats().getValue(Stats.ITEM_USED.get(Items.GOLDEN_APPLE)) == (wins > 0 ? 1 : 0),
                "wrong number of golden apples");
        check(earned(p, VICTORY) == (wins > 0) && task(p, 0x1E, VICTORY) == (wins > 0), "ordinary trophy quest");
        int flags = 0;
        for (int i = 0; i < GOALS.size(); i++) {
            String path = "progression/review/" + GOALS.get(i);
            boolean done = earned(p, path);
            check(task(p, 0x7B + i, path) == done, "FTB mismatch " + path);
            if (done) flags |= 1 << i;
        }
        check(flags == (wins == 0 ? 0 : wins == 1 ? 1 : 7), "bad progression flags " + flags);
        var root = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(ROOT);
        var row = root.getCompound(HARE.id());
        check(root.getAllKeys().equals(wins == 0 ? Set.of() : Set.of(HARE.id())), "wrong personal records " + root);
        var result = new Record(row.getInt("wins"), row.getInt("best"), row.getInt("last"),
                row.getInt("hits"), row.getInt("losses"), row.getInt("clean"));
        if (wins > 0) {
            for (String name : List.of("wins", "best", "last", "hits", "losses", "clean"))
                check(row.contains(name, Tag.TAG_INT), "missing integer " + name);
            check(result.wins == wins && result.clean == wins - 1 && result.hits >= 2 && result.best > 0
                    && result.last >= result.best, "invalid result " + result);
            if (!reopened) {
                check(result.last == lastTicks && result.best == Math.min(firstTicks, lastTicks)
                        && result.hits == hits && result.losses == losses && (wins == 1 ? losses > 0 : losses == 0),
                        "record differs from observed events " + result);
            }
        }
        System.out.println("REVIEW_ROW " + phase + " owner=" + owner + " wins=" + result.wins + " best=" + result.best
                + " last=" + result.last + " hits=" + result.hits + " losses=" + result.losses + " clean=" + result.clean
                + " crests=" + crests + " crystal=" + crystals + " carrot=" + carrots + " flags=" + flags);
        return result;
    }
}
