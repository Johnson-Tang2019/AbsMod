package test.local.absfield;

import static test.local.absfield.TrekField.check;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Helpers for controlled samples. Players still pay real tool wear and receive real block drops. */
final class TrekChecks {
    static final BlockPos CAMP = new BlockPos(1000, 174, 1000);
    static final BlockPos LOCKER = CAMP.north(3);
    static final String NEEDLE = "rose_wayfinder", LENS = "vein_lens";
    static final String DAWN = "dawn_opal_ore", DEEP = "deepslate_dawn_opal_ore", SILVER = "ember_silver_ore",
            TIDE = "star_tide_ore", OTHER = "cherry_ore";
    static final List<String> GOALS = List.of("opal", "silver", "tide");
    private static final long QUEST = 0x56D0715C11000078L;
    private static final long TASK = 0x56D0715C22000078L;
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND, OFF = InteractionHand.OFF_HAND;

    private TrekChecks() {}

    static ResourceLocation key(String id) {
        return ResourceLocation.fromNamespaceAndPath("absmod", id);
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(key(id)).orElseThrow();
    }

    static long clock(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    static void seed(ServerPlayer player) {
        var inv = player.getInventory();
        check(inv.countItem(item(NEEDLE)) + inv.countItem(item(LENS)) + inv.countItem(item("dawn_opal"))
                + inv.countItem(item("raw_ember_silver")) + inv.countItem(item("star_tide_crystal"))
                + inv.countItem(item(DAWN)) + inv.countItem(item(DEEP)) + inv.countItem(item(SILVER))
                + inv.countItem(item(TIDE)) + inv.countItem(Items.NETHERITE_PICKAXE)
                + inv.countItem(Items.DIAMOND_PICKAXE) == 0, "Expected a fresh player");
        var silk = Items.NETHERITE_PICKAXE.getDefaultInstance();
        silk.enchant(player.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.SILK_TOUCH), 1);
        for (var tool : List.of(item(NEEDLE).getDefaultInstance(), item(LENS).getDefaultInstance(),
                Items.DIAMOND_PICKAXE.getDefaultInstance(), silk)) give(player, tool);
    }

    static void give(ServerPlayer player, ItemStack stack) {
        check(player.getInventory().add(stack) && stack.isEmpty(), "Unstored item " + stack);
    }

    static int slot(ServerPlayer player, Item wanted) {
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            if (player.getInventory().getItem(i).is(wanted)) return i;
        }
        throw new AssertionError("Missing item " + wanted);
    }

    static void stow(ServerPlayer player) {
        var held = player.getOffhandItem();
        if (held.isEmpty()) return;
        player.setItemInHand(OFF, ItemStack.EMPTY);
        give(player, held);
    }

    static void hold(ServerPlayer player, Item wanted) {
        var inv = player.getInventory();
        int found = slot(player, wanted);
        if (found != inv.selected) {
            var old = player.getMainHandItem();
            player.setItemInHand(MAIN, inv.getItem(found));
            inv.setItem(found, old);
        }
        player.inventoryMenu.broadcastChanges();
    }

    static void locker(ServerPlayer player, boolean deposit) {
        if (deposit) player.level().setBlockAndUpdate(LOCKER, Blocks.CHEST.defaultBlockState());
        check(player.level().getBlockEntity(LOCKER) instanceof ChestBlockEntity, "Missing test chest");
        var chest = (ChestBlockEntity) player.level().getBlockEntity(LOCKER);
        var raw = item("raw_ember_silver");
        if (deposit) {
            check(chest.isEmpty(), "Not an empty test chest");
            chest.setItem(0, player.getInventory().removeItem(slot(player, raw), 64));
            check(player.getInventory().countItem(raw) == 0 && chest.getItem(0).is(raw), "Silver not deposited");
        } else {
            check(player.getOffhandItem().isEmpty() && chest.getItem(0).is(raw), "Saved silver not found");
            player.setItemInHand(OFF, chest.removeItem(0, 64));
        }
        chest.setChanged();
        System.out.println("TREK_LOCKER deposit=" + deposit + " saved=" + chest.getItem(0).getCount()
                + " offhand=" + player.getOffhandItem().getCount());
    }

    static void use(ServerPlayer player, boolean sneak) {
        check(!player.isUsingItem() && !player.getCooldowns().isOnCooldown(player.getMainHandItem().getItem()),
                "Busy before interaction");
        player.setShiftKeyDown(sneak);
        try {
            check(player.gameMode.useItem(player, player.level(), player.getMainHandItem(), MAIN).consumesAction(),
                    "Main hand interaction rejected");
        } finally {
            player.setShiftKeyDown(false);
        }
    }

    static void mark(ServerPlayer player, boolean explore) {
        stow(player);
        hold(player, item(NEEDLE));
        if (explore) player.setItemInHand(OFF, player.getInventory().removeItem(slot(player, item(LENS)), 1));
        use(player, true);
        var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getCompound("absmod:waypoints").getCompound("stops");
        String dimension = player.level().dimension().location().toString();
        check(data.getLong(dimension) == player.blockPosition().asLong(), "Wrong mark " + data);
        if (explore) check(player.getOffhandItem().is(item(LENS)), "Lens was lost");
        stow(player);
        System.out.println("TREK_MARK " + dimension + " explore=" + explore + " at=" + player.blockPosition().toShortString());
    }

    static void move(ServerPlayer player, ServerLevel level, BlockPos pos, float yaw, float pitch) {
        check(level.isInWorldBounds(pos) && level.isInWorldBounds(pos.above(2)), "Fixture outside build height");
        level.getChunkAt(pos);
        for (var floor : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, -1, 1))) {
            if (level.getBlockState(floor).isAir()) level.setBlockAndUpdate(floor.immutable(), Blocks.CHERRY_PLANKS.defaultBlockState());
        }
        check(level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir(), "Blocked test footing");
        player.teleportTo(level, pos.getX() + .5, pos.getY() + .125, pos.getZ() + .5, yaw, pitch);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
    }

    static void sample(ServerPlayer player, BlockPos pos, String ore, boolean placed) {
        var level = player.serverLevel();
        var state = BuiltInRegistries.BLOCK.getOptional(key(ore)).orElseThrow().defaultBlockState();
        if (!level.getBlockState(pos).isAir()) {
            check(!placed && level.getBlockState(pos) == state, "Would replace an existing target");
            return;
        }
        for (var floor : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, -1, 1))) {
            if (level.getBlockState(floor).isAir()) level.setBlockAndUpdate(floor.immutable(), Blocks.CHERRY_PLANKS.defaultBlockState());
        }
        if (placed) {
            give(player, item(ore).getDefaultInstance());
            hold(player, item(ore));
            var hit = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
            check(player.canInteractWithBlock(pos.below(), 0) && player.gameMode.useItemOn(player, level,
                    player.getMainHandItem(), MAIN, hit).consumesAction(), "Failed player placement");
        } else {
            check(level.setBlockAndUpdate(pos, state), "Controlled sample missing");
        }
        var actual = level.getBlockState(pos);
        var natural = actual.getBlock().getStateDefinition().getProperty("natural");
        check(actual.getBlock() == state.getBlock() && (ore.equals(OTHER) || natural != null
                && Boolean.valueOf(!placed).equals(actual.getValues().get(natural))), "Wrong sample " + actual);
    }

    record Dig(BlockPos pos, Direction face, Item drop, int before, long stop, String ore, boolean placed, boolean silk) {}

    static Dig start(ServerPlayer player, BlockPos pos, String ore, boolean placed, boolean silk) {
        var level = player.serverLevel();
        hold(player, silk ? Items.NETHERITE_PICKAXE : Items.DIAMOND_PICKAXE);
        var ray = level.clip(new ClipContext(player.getEyePosition(), Vec3.atCenterOf(pos), ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player));
        var state = level.getBlockState(pos);
        check(player.onGround() && ray.getType() == HitResult.Type.BLOCK && ray.getBlockPos().equals(pos)
                && player.canInteractWithBlock(pos, 0) && player.hasCorrectToolForDrops(state, level, pos),
                "Unreachable sample " + state + " at " + pos + " from " + player.position());
        var drop = item(silk ? ore : switch (ore) {
            case DAWN, DEEP -> "dawn_opal";
            case SILVER -> "raw_ember_silver";
            case TIDE -> "star_tide_crystal";
            case OTHER -> "cherry_crystal";
            default -> throw new AssertionError(ore);
        });
        int before = player.getInventory().countItem(drop);
        float speed = state.getDestroyProgress(player, level, pos);
        check(speed > 0 && Float.isFinite(speed), "Invalid mining speed");
        player.gameMode.handleBlockBreakAction(pos, Action.START_DESTROY_BLOCK, ray.getDirection(),
                level.getMaxBuildHeight(), 0);
        return new Dig(pos, ray.getDirection(), drop, before, clock(player) + (int) Math.ceil(1.0 / speed) + 1,
                ore, placed, silk);
    }

    static boolean finish(ServerPlayer player, Dig dig) {
        if (clock(player) < dig.stop) return false;
        var level = player.serverLevel();
        if (!level.getBlockState(dig.pos).isAir()) player.gameMode.handleBlockBreakAction(dig.pos,
                Action.STOP_DESTROY_BLOCK, dig.face, level.getMaxBuildHeight(), 0);
        check(level.getBlockState(dig.pos).isAir(), "Break rejected");
        for (var drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(dig.pos).inflate(2))) {
            if (!drop.getItem().is(dig.drop)) continue;
            drop.setNoPickUpDelay();
            drop.playerTouch(player);
        }
        check(player.getInventory().countItem(dig.drop) == dig.before + 1, "Wrong harvest " + dig.ore);
        System.out.println("TREK_MINED " + dig.ore + " placed=" + dig.placed + " silk=" + dig.silk
                + " distance2=" + (long) CAMP.distSqr(dig.pos) + " drop=" + BuiltInRegistries.ITEM.getKey(dig.drop));
        return true;
    }

    static int goals(ServerPlayer player) {
        int result = 0;
        for (int i = 0; i < GOALS.size(); i++) {
            var id = key("progression/trek/" + GOALS.get(i));
            var holder = player.server.getAdvancements().get(id);
            check(holder != null, "Missing goal " + id);
            if (player.getAdvancements().getOrStartProgress(holder).isDone()) result |= 1 << i;
        }
        return result;
    }

    static boolean quests(ServerPlayer player, boolean done) {
        var file = ServerQuestFile.INSTANCE;
        var record = file.getTeamData(player).orElseThrow();
        for (int i = 0; i < GOALS.size(); i++) {
            var quest = file.getQuest(QUEST + i);
            check(quest != null && quest.streamDependencies().findAny().isEmpty() && quest.getTasks().size() == 1,
                    "Wrong trek dependencies or tasks " + i);
            var task = quest.getTasks().iterator().next();
            check(task.getCodeString().equals("%016X".formatted(TASK + i)), "Wrong task ID " + i);
            if (record.isCompleted(quest) != done || record.isCompleted(task) != done) return false;
        }
        return true;
    }

    static void report(ServerPlayer player, String label, int expected) {
        hold(player, item(NEEDLE));
        var inv = player.getInventory();
        List<ItemStack> copy = new ArrayList<>();
        for (int i = 0; i < inv.getContainerSize(); i++) copy.add(inv.getItem(i).copy());
        int before = goals(player);
        use(player, false);
        int after = goals(player);
        check(after == expected, "Wrong personal progress " + label + " got " + after + " expected " + expected);
        for (int i = 0; i < copy.size(); i++) {
            check(ItemStack.matches(copy.get(i), inv.getItem(i)), "Report changed slot " + i + " during " + label);
        }
        System.out.println("TREK_REPORT " + label + " before=" + before + " after=" + after + " unchanged=true"
                + " at=" + player.blockPosition().toShortString());
    }
}
