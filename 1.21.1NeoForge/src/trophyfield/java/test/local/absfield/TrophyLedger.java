package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Observe the real player-tick subscriber on both sides of its NORMAL priority. */
final class TrophyLedger {
    static final BlockPos ALTAR = new BlockPos(0, 99, 0);
    static final String BLADE = "meow_blade_stage_9";
    private static final GuardianKind HARE = GuardianKind.BELL_HARE;
    private static final String QUEUE = "absmod:pending_guardian_trophies";
    private static final String INBOX = "absmod:guardian_inbox";
    private final boolean conflict = Boolean.getBoolean("absmod.trophyConflict");
    private ServerPlayer original;
    private GuardianEncounter guardian;
    private UUID owner;
    private int spawns, delivered, blocked, malformed;
    private String error;
    private int before, held, slot;
    private Tag marker;
    private boolean observed;

    record Fight(int number, boolean alive, Vec3 aim, Stance stance) {}

    TrophyLedger(IEventBus bus) {
        bus.addListener(this::joined);
        bus.addListener(EventPriority.HIGHEST, this::before);
        bus.addListener(EventPriority.LOWEST, this::after);
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static Item item(String key) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", key)).orElseThrow();
    }

    private static CompoundTag saved(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    private static int held(ServerPlayer p) {
        return p.getInventory().countItem(item(HARE.trophy()));
    }

    private void joined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || owner == null) return;
        if (event.getEntity() instanceof ItemEntity drop && drop.getItem().is(item(HARE.trophy())))
            error = "a crest reached the ground";
        if (event.getEntity() instanceof GuardianEncounter next) {
            if (++spawns > 2 || next.isNoAi() || next.getMaxHealth() != 96
                    || (guardian != null && !guardian.isRemoved())) error = "unexpected guardian";
            guardian = next;
            System.out.println("TROPHY_SPAWN round=" + spawns + " id=" + guardian.getUUID());
        }
    }

    private void before(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.getUUID().equals(owner)
                || p.tickCount % 20 != 0 || !p.isAlive()) return;
        observed = true;
        before = GuardianRewards.pending(p, HARE);
        held = held(p);
        slot = p.getInventory().getFreeSlot();
    }

    private void after(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !observed || !p.getUUID().equals(owner)) return;
        observed = false;
        int left = GuardianRewards.pending(p, HARE);
        int count = held(p);
        if (conflict) {
            if (!marker.equals(saved(p).get(QUEUE))) error = "previous record changed in recovery";
            ++malformed;
        }
        if (!conflict && marker != null) {
            if (!marker.equals(saved(p).get(QUEUE)) || left != 0 || count != held) error = "invalid tag was consumed";
            malformed++;
        } else if (before > 0 && slot >= 0) {
            if (left != before - 1 || count != held + 1 || !p.getInventory().getItem(slot).is(item(HARE.trophy())))
                error = "wrong automatic retry";
            ++delivered;
            System.out.println("TROPHY_RETRY tick=" + p.tickCount + " before=" + before + " after=" + left
                    + " slot=" + slot + " held=" + count);
        } else {
            if (before != left || held != count) error = "unexpected reward change";
            if (before > 0) ++blocked;
        }
    }

    static void place(ServerPlayer p, double x, double z) {
        p.teleportTo(p.serverLevel(), x, 100.125, z, Set.of(), 180, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    void start(ServerPlayer p, String mode) {
        owner = p.getUUID();
        original = p;
        check(p.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY), "keepInventory missing");
        if (mode.equals("proof") || (conflict && mode.equals("drain"))) {
            // The world loader can normalize a list of IntTags to a single IntArrayTag.
            Tag actual = saved(p).get(QUEUE);
            Tag expected = actual instanceof IntArrayTag ? new IntArrayTag(new int[] {431, 432}) : badList();
            check(expected.equals(actual), "missing, reordered or changed synthetic values on reopening");
            marker = expected;
            System.out.println("TROPHY_REOPEN type=" + marker.getId() + " values=431,432");
        }
        if (!mode.equals("fresh")) {
            audit(p, "open", 2, mode.equals("proof") ? 2 : 0);
            return;
        }
        var bag = p.getInventory();
        check(bag.countItem(item(HARE.trophy())) == 0 && !saved(p).contains(QUEUE)
                && GuardianReviews.snapshot(p, HARE).wins() == 0, "not a fresh world");
        for (var pos : BlockPos.betweenClosed(-11, 99, -11, 11, 99, 11))
            p.serverLevel().setBlockAndUpdate(pos, pos.equals(ALTAR) ? Blocks.CHERRY_PLANKS.defaultBlockState()
                    : Blocks.SMOOTH_QUARTZ.defaultBlockState());
        bag.clearContent();
        bag.setItem(0, new ItemStack(item("cherry_crystal"), 3));
        bag.setItem(1, item(BLADE).getDefaultInstance());
        for (int i = 2; i < 36; ++i) bag.setItem(i, Items.WOODEN_SHOVEL.getDefaultInstance());
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.CARROT, 3));
        p.setItemSlot(EquipmentSlot.HEAD, Items.NETHERITE_HELMET.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.LEGS, Items.NETHERITE_LEGGINGS.getDefaultInstance());
        p.setItemSlot(EquipmentSlot.FEET, Items.NETHERITE_BOOTS.getDefaultInstance());
        var protection = p.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.PROTECTION);
        for (var armor : p.getArmorSlots()) armor.enchant(protection, 4);
        p.inventoryMenu.broadcastFullState();
        place(p, .5, 2.85);
        if (conflict) {
            var data = saved(p);
            check(!data.contains(QUEUE) && !p.getPersistentData().contains(INBOX), "unexpected starting data");
            marker = badList();
            data.put(QUEUE, marker.copy());
            p.getPersistentData().put(Player.PERSISTED_NBT_TAG, data);
            System.out.println("TROPHY_CONFLICT values=431,432");
        }
        audit(p, "open", 0, 0);
    }

    Fight fight(ServerPlayer p) {
        check(error == null && p == original && p.isAlive(), "fight control " + error);
        return guardian == null ? null : new Fight(spawns, guardian.isAlive(),
                guardian.getBoundingBox().getCenter(), guardian.stance());
    }

    void audit(ServerPlayer p, String label, int wins, int count) {
        check(error == null, error);
        check(owner.equals(p.getUUID()) && p.isAlive() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && !p.getAbilities().invulnerable, "wrong player state");
        var data = saved(p);
        var bag = p.getInventory();
        int left = wins - count;
        check(GuardianReviews.snapshot(p, HARE).wins() == wins, "outcome " + label);
        check(held(p) == count && GuardianRewards.pending(p, HARE) == left, "incorrect payments " + label);
        check(bag.getFreeSlot() == -1 && bag.countItem(Items.WOODEN_SHOVEL) == 34 - count
                && bag.countItem(item(BLADE)) == 1 && bag.countItem(item("cherry_crystal")) == 3 - wins
                && bag.countItem(Items.CARROT) == 3 - wins, "inventory mismatch " + label);
        if (conflict) {
            check(marker.equals(data.get(QUEUE)), "previous data was overwritten");
            var extra = p.getPersistentData().getList(INBOX, Tag.TAG_STRING);
            check(extra.size() == left && extra.stream().allMatch(t -> t.getAsString().equals(HARE.trophy()))
                    && (left > 0) == p.getPersistentData().contains(INBOX), "wrong inbox");
        } else if (marker != null) check(marker.equals(data.get(QUEUE)), "wrong test tag");
        else if (left == 0) check(!data.contains(QUEUE), "queue not removed");
        else {
            var values = data.getList(QUEUE, Tag.TAG_STRING);
            check(values.size() == left && values.stream().allMatch(t -> t.getAsString().equals(HARE.trophy())),
                    "bad queue " + label);
        }
        System.out.println("TROPHY_STATE label=" + label + " wins=" + wins + " pending=" + left
                + " held=" + count + " blocked=" + blocked + " delivered=" + delivered + " malformed=" + malformed);
    }

    boolean ready(int required) {
        check(error == null, error);
        return delivered == required;
    }

    void die(ServerPlayer p) {
        audit(p, "before_death", 2, 0);
        check(blocked >= 2 && p == original, "queue never retried while full");
        p.kill();
        check(p.isDeadOrDying(), "death was canceled");
    }

    void respawned(ServerPlayer p) {
        check(p != original && p.getUUID().equals(owner), "the player was not replaced");
        audit(p, "after_death", 2, 0);
    }

    private static ListTag badList() {
        var list = new ListTag();
        list.add(IntTag.valueOf(431));
        list.add(IntTag.valueOf(432));
        return list;
    }

    // Never edit a real claim. Insert the two synthetic shapes only after the original queue was drained.
    void inject(ServerPlayer p, boolean list) {
        audit(p, list ? "text_retained" : "drained", 2, 2);
        var data = saved(p);
        if (conflict) {
            check(delivered == 2 && malformed >= 2, "old queue not checked");
            malformed = 0;
            return;
        }
        check(delivered == 2 && (list ? malformed >= 2 && marker != null && marker.getId() == Tag.TAG_STRING
                : marker == null && !data.contains(QUEUE)), "bad injection point");
        marker = list ? badList() : net.minecraft.nbt.StringTag.valueOf("trophy-field-only");
        data.put(QUEUE, marker.copy());
        malformed = 0;
    }

    void removeFixture(ServerPlayer p) {
        audit(p, "list_reopened", 2, 2);
        check(malformed >= 2 && (badList().equals(marker)
                || new IntArrayTag(new int[] {431, 432}).equals(marker)), "untested numeric fixture");
        if (conflict) return;
        saved(p).remove(QUEUE);
        marker = null;
    }
}
