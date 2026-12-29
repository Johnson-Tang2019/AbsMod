package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.portal.PortalShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Observe the real player-tick subscriber on both sides of its NORMAL priority. */
final class PortalLedger {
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
    private static final BlockPos HOME = new BlockPos(16, 100, 32);
    private static final BlockPos HELL = new BlockPos(2, 100, 4);
    private final boolean outbound = System.getProperty("absmod.trophyMode").equals("fresh");
    private int changes, charge;
    private final List<ItemStack> originals = new ArrayList<>();
    private final Set<String> existing = Set.of(System.getProperty("absmod.portalExisting", "").split(","));
    private String error;
    private int before, held, slot;
    private Tag marker;
    private boolean observed;

    record Fight(int number, boolean alive, Vec3 aim, Stance stance) {}

    PortalLedger(IEventBus bus) {
        bus.addListener(this::joined);
        bus.addListener(this::changed);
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

    private static boolean trophy(ItemStack stack) {
        for (var kind : GuardianKind.values())
            if (stack.is(item(kind.trophy()))) return true;
        return false;
    }

    private void joined(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof ItemEntity drop && trophy(drop.getItem()))
            error = "a guardian trophy reached the ground";
        if (owner == null) return;
        if (event.getEntity() instanceof GuardianEncounter next) {
            if (++spawns > 2 || next.isNoAi() || next.getMaxHealth() != 96
                    || (guardian != null && !guardian.isRemoved())) error = "unexpected guardian";
            guardian = next;
            System.out.println("TROPHY_SPAWN round=" + spawns + " id=" + guardian.getUUID());
        }
    }

    private void before(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.getUUID().equals(owner)
                || !p.isAlive()) return;
        if (p.portalProcess != null && p.portalProcess.isSamePortal((Portal) Blocks.NETHER_PORTAL)
                && p.level().getBlockState(p.blockPosition()).is(Blocks.NETHER_PORTAL))
            charge = Math.max(charge, p.portalProcess.getPortalTime());
        if (p.tickCount % 20 != 0) return;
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
        if (before > 0 && slot >= 0) {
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
        check(!p.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY), "death must drop items");
        check(p.level().dimension() == (mode.equals("return") ? Level.NETHER : Level.OVERWORLD), "wrong start");
        if (conflict && !mode.equals("fresh")) {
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
        if (count > 0) {
            check(bag.getFreeSlot() == 2, "wrong next free slot");
            for (int i = 0; i < bag.getContainerSize(); i++)
                check(i < 2 ? bag.getItem(i).is(item(HARE.trophy())) : bag.getItem(i).isEmpty(), "unexpected slot " + i);
        } else check(bag.getFreeSlot() == -1 && bag.countItem(Items.WOODEN_SHOVEL) == 34
                && bag.countItem(item(BLADE)) == 1 && bag.countItem(item("cherry_crystal")) == 3 - wins
                && bag.countItem(Items.CARROT) == 3 - wins, "inventory mismatch " + label);
        if (conflict) {
            check(marker.equals(data.get(QUEUE)), "previous data was overwritten");
            var extra = p.getPersistentData().getList(INBOX, Tag.TAG_STRING);
            check(extra.size() == left && extra.stream().allMatch(t -> t.getAsString().equals(HARE.trophy()))
                    && (left > 0) == p.getPersistentData().contains(INBOX), "wrong inbox");
        } else if (left == 0) check(!data.contains(QUEUE), "queue not removed");
        else {
            var values = data.getList(QUEUE, Tag.TAG_STRING);
            check(values.size() == left && values.stream().allMatch(t -> t.getAsString().equals(HARE.trophy())),
                    "bad queue " + label);
        }
        System.out.println("TROPHY_STATE label=" + label + " wins=" + wins + " pending=" + left
                + " held=" + count + " blocked=" + blocked + " delivered=" + delivered + " malformed=" + malformed);
    }

    BlockPos source() {
        return outbound ? HOME : HELL;
    }

    ResourceKey<Level> destination() {
        return outbound ? Level.NETHER : Level.OVERWORLD;
    }

    private static void gate(ServerLevel level, BlockPos foot) {
        var light = level.dimension() == Level.NETHER ? Blocks.GLOWSTONE : Blocks.SEA_LANTERN;
        var wall = level.dimension() == Level.NETHER ? Blocks.CRIMSON_PLANKS : Blocks.CHERRY_PLANKS;
        for (var pos : BlockPos.betweenClosed(foot.offset(-5, -1, -5), foot.offset(5, 5, 5))) {
            boolean shell = Math.abs(pos.getX() - foot.getX()) == 5 || Math.abs(pos.getZ() - foot.getZ()) == 5
                    || pos.getY() == 99 || pos.getY() == 105;
            var block = pos.getY() == 105 || pos.getY() == 99 ? light : wall;
            level.setBlockAndUpdate(pos, (shell ? block : Blocks.AIR).defaultBlockState());
        }
        for (int x = -1; x <= 2; x++) for (int y = -1; y <= 3; y++)
            if (x == -1 || x == 2 || y == -1 || y == 3)
                level.setBlockAndUpdate(foot.offset(x, y, 0), Blocks.OBSIDIAN.defaultBlockState());
        PortalShape.findEmptyPortalShape(level, foot, Direction.Axis.X).orElseThrow().createPortalBlocks();
    }

    private static void verifyGate(ServerPlayer p, BlockPos foot) {
        for (var pos : BlockPos.betweenClosed(foot, foot.offset(1, 2, 0)))
            check(p.level().getBlockState(pos).is(Blocks.NETHER_PORTAL), "portal missing at " + pos);
    }

    void prepare(ServerPlayer p) {
        gate(p.serverLevel(), HOME);
        gate(p.serverLevel().getServer().getLevel(Level.NETHER), HELL);
        place(p, HOME.getX() + .5, HOME.getZ() + 3.5);
    }

    void ready(ServerPlayer p) {
        verifyGate(p, source());
        check(changes == 0 && charge == 0 && p == original && blocked >= 1 && !p.isOnPortalCooldown(), "wrong approach");
        check(p.blockPosition().equals(source().south(3)), "not on approach pad " + p.blockPosition());
        audit(p, "gate", 2, 0);
    }

    int contact() {
        return charge;
    }

    private void changed(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !p.getUUID().equals(owner)) return;
        if (++changes != 1 || event.getFrom() != (outbound ? Level.OVERWORLD : Level.NETHER)
                || event.getTo() != destination() || charge != 80 || GuardianRewards.pending(p, HARE) != 2 || held(p) != 0)
            error = "unverified crossing";
        System.out.println("TROPHY_GATE from=" + event.getFrom().location() + " to=" + event.getTo().location()
                + " charge=" + charge + " pending=" + GuardianRewards.pending(p, HARE) + " held=" + held(p));
    }

    void arrive(ServerPlayer p) {
        check(changes == 1 && p.level().dimension() == destination(), "missing portal event");
        BlockPos foot = outbound ? HELL : HOME;
        verifyGate(p, foot);
        check(foot.closerToCenterThan(p.position(), 3.0), "wrong exit " + p.position());
        audit(p, "landing", 2, 0);
        place(p, foot.getX() + .5, foot.getZ() + 3.5);
    }

    void beforeDeath(ServerPlayer p) {
        // Keep randomly scattered gear inside the death chunk and outside the respawn pickup radius.
        for (var pos : BlockPos.betweenClosed(2, 100, 2, 8, 103, 8))
            if (pos.getX() == 2 || pos.getX() == 8 || pos.getZ() == 2 || pos.getZ() == 8)
                p.serverLevel().setBlockAndUpdate(pos, Blocks.GLASS.defaultBlockState());
        place(p, 5.5, 5.5);
        p.setRespawnPosition(Level.OVERWORLD, new BlockPos(0, 100, 5), 0, true, false);
    }

    void die(ServerPlayer p) {
        audit(p, "before_death", 2, 0);
        check(blocked >= 2 && p == original && p.level().dimension() == Level.OVERWORLD
                && !p.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY), "wrong death conditions");
        var bag = p.getInventory();
        for (int i = 0; i < bag.getContainerSize(); i++) originals.add(bag.getItem(i).copy());
        check(originals.size() == 41 && originals.stream().allMatch(i -> i.getCount() == 1), "incomplete gear");
        // Existing unrelated loot is identified by the first closed world's entity UUIDs.
        for (var level : p.serverLevel().getServer().getAllLevels()) {
            for (var entity : level.getAllEntities()) {
                if (!(entity instanceof ItemEntity drop) || !drop.isAlive()) continue;
                check(existing.contains(drop.getUUID().toString()) && !trophy(drop.getItem())
                        && originals.stream().noneMatch(i -> i.is(drop.getItem().getItem())), "unaccounted prior loot");
            }
        }
        System.out.println("TROPHY_EXISTING ids=" + System.getProperty("absmod.portalExisting", ""));
        p.kill();
        check(p.isDeadOrDying(), "death was canceled");
        drops(p);
    }

    void respawned(ServerPlayer p) {
        check(p != original && p.getUUID().equals(owner) && delivered == 2, "missing respawn or claims");
        audit(p, "after_death", 2, 2);
    }

    void drops(ServerPlayer p) {
        Map<UUID, String> seen = new TreeMap<>();
        List<ItemStack> left = new ArrayList<>(originals);
        for (var level : p.serverLevel().getServer().getAllLevels()) {
            for (var entity : level.getAllEntities()) {
                if (!(entity instanceof ItemEntity drop) || !drop.isAlive()) continue;
                var stack = drop.getItem();
                check(!trophy(stack), "trophy drop " + stack);
                if (existing.contains(drop.getUUID().toString())) continue;
                check(level == p.serverLevel() && stack.getCount() == 1, "wrong drop " + stack);
                if (!originals.isEmpty()) {
                    var exact = left.stream().filter(i -> ItemStack.isSameItemSameComponents(i, stack)).findFirst();
                    check(exact.isPresent(), "foreign or altered drop " + stack);
                    left.remove(exact.orElseThrow());
                }
                check(seen.put(drop.getUUID(), BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()) == null,
                        "duplicate drop");
            }
        }
        check(seen.size() == 41 && left.isEmpty(), "missing gear " + seen.size() + " remaining=" + left);
        System.out.println("TROPHY_DROPS " + seen);
    }

    private static ListTag badList() {
        var list = new ListTag();
        list.add(IntTag.valueOf(431));
        list.add(IntTag.valueOf(432));
        return list;
    }
}
