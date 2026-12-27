package test.local.absfield;

import static test.local.absfield.BladeColorField.check;

import com.abyssredemption.absmod.growth.BladeColor;
import com.abyssredemption.absmod.growth.BladeColorMenu;
import com.abyssredemption.absmod.growth.BladeColors;
import com.abyssredemption.absmod.item.Petalweaver;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Only the test arena, inventory and target are assisted. The server owns every unlock and selection. */
final class ColorChecks {
    static final BlockPos HOME = new BlockPos(8, 112, 8);
    static final String[] FUEL = {"dawn_opal", "ember_silver_ingot", "star_tide_crystal"};
    private static final String[] GOALS = {"dawn", "ember", "star", "aurora"};
    private static final String COLOR = "absmod:blade_color", READY = "absmod:aurora_geode_ready";
    private static final String GEODE = "aurora_geode";
    private long ready;
    private BladeColorMenu closed;
    private int past;
    private List<ItemStack> before;
    private Husk target;
    private int damageEvents;

    static ItemStack item(String path) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(path)).orElseThrow().getDefaultInstance();
    }

    private static CompoundTag saved(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    static boolean ready(ServerPlayer p) {
        return p.server.overworld().getGameTime() >= saved(p).getLong(READY);
    }

    void setup(ServerPlayer p, boolean reopen) {
        var level = p.serverLevel();
        if (!reopen) {
            for (var pos : BlockPos.betweenClosed(HOME.offset(-13, -1, -13), HOME.offset(13, -1, 13))) {
                boolean rim = Math.abs(pos.getX() - HOME.getX()) >= 11 || Math.abs(pos.getZ() - HOME.getZ()) >= 11;
                level.setBlockAndUpdate(pos, (rim ? Blocks.CHERRY_PLANKS : Blocks.SMOOTH_QUARTZ).defaultBlockState());
            }
            level.setDayTime(9400);
            var inv = p.getInventory();
            for (int i = 0; i < 12; i++) if (!inv.getItem(i).isEmpty()) {
                check(inv.getItem(20 + i).isEmpty(), "Starter item collision");
                inv.setItem(20 + i, inv.removeItemNoUpdate(i));
            }
            check(p.getOffhandItem().isEmpty() && inv.selected == 0 && !saved(p).contains(COLOR)
                    && !saved(p).contains(READY) && inv.countItem(item(GEODE).getItem()) == 0, "Fresh profile required");
            inv.setItem(0, item("field_guide"));
            inv.setItem(1, item("meow_blade"));
            inv.setItem(2, item("dark_meow_blade"));
            for (int i = 0; i < 3; i++) inv.setItem(3 + i, item(FUEL[i]).copyWithCount(2));
            inv.setItem(6, new ItemStack(Items.AMETHYST_BLOCK));
            inv.setItem(7, item("cherry_crystal"));
            inv.setItem(8, item("rose_gold_ingot"));
        }
        p.teleportTo(level, HOME.getX() + .5, HOME.getY(), HOME.getZ() + .5, Set.of(), 0, -16);
        p.inventoryMenu.broadcastFullState();
        ready = saved(p).getLong(READY);
        check(!reopen || ready > 0, "Missing geode timestamp after restart");
        System.out.println("COLOR_OWNER " + p.getUUID());
    }

    void craft(ServerPlayer p) {
        var table = HOME.west(2);
        var pos = Vec3.atCenterOf(table).add(.49, 0, 0);
        p.serverLevel().setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState());
        p.gameMode.useItemOn(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(pos, Direction.EAST, table, false));
        check(p.containerMenu instanceof CraftingMenu && p.containerMenu.stillValid(p), "Table inaccessible");
        var grid = new ArrayList<ItemStack>();
        for (int slot : new int[]{6, 7, 8, 3, 4, 5}) {
            var one = p.getInventory().removeItem(slot, 1);
            check(one.getCount() == 1, "Missing ingredient " + slot);
            grid.add(one);
            p.containerMenu.getSlot(grid.size()).set(one);
        }
        var input = CraftingInput.of(3, 2, grid);
        var recipe = p.server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, p.level()).orElseThrow();
        check(recipe.id().equals(Petalweaver.id(GEODE)) && recipe.value() instanceof ShapelessRecipe
                && ItemStack.matches(p.containerMenu.getSlot(0).getItem(), item(GEODE)), "Wrong geode recipe");
        p.containerMenu.clicked(0, 0, ClickType.PICKUP, p);
        check(ItemStack.matches(p.containerMenu.getCarried(), item(GEODE)), "Missing crafted geode");
        p.setItemInHand(InteractionHand.OFF_HAND, p.containerMenu.getCarried());
        p.containerMenu.setCarried(ItemStack.EMPTY);
        for (int i = 0; i <= 9; i++) check(!p.containerMenu.getSlot(i).hasItem(), "Unspent ingredient");
        p.closeContainer();
        p.serverLevel().setBlockAndUpdate(table, Blocks.AIR.defaultBlockState());
        p.inventoryMenu.broadcastFullState();
        System.out.println("COLOR_CRAFT absmod:aurora_geode inputs=6 output=1");
    }

    void checkState(ServerPlayer p, String label, BladeColor expected, int mask, boolean attuned) {
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(p).orElseThrow();
        int personal = 0, ftb = 0;
        for (int i = 0; i < GOALS.length; i++) {
            var entry = p.server.getAdvancements().get(Petalweaver.id("progression/survey/" + GOALS[i]));
            var quest = file.getQuest(0x56D0715C11000071L + i);
            check(entry != null && quest != null, "Missing personal or FTB definition");
            if (p.getAdvancements().getOrStartProgress(entry).isDone()) personal |= 1 << i;
            if (team.isCompleted(quest)) ftb |= 1 << i;
        }
        var inv = p.getInventory();
        check(personal == mask && ftb == mask && inv.countItem(item(GEODE).getItem()) == 1
                && ItemStack.matches(p.getOffhandItem(), item(GEODE))
                && ItemStack.matches(inv.getItem(0), item("field_guide")), "Incorrect credit or tools " + personal + "/" + ftb);
        for (int i = 0; i < 3; i++) {
            int count = (mask & (1 << i)) == 0 ? 1 : 0;
            check(inv.countItem(item(FUEL[i]).getItem()) == count, "Unexpected cost of " + FUEL[i]);
        }
        var tag = saved(p);
        if (attuned) {
            check(tag.getLong(READY) > ready, "Geode cooldown was not renewed");
            ready = tag.getLong(READY);
        }
        check(ready == tag.getLong(READY) && BladeColors.selected(p) == expected && (expected.id() == 0
                ? !tag.contains(COLOR) : expected.key().equals(tag.getString(COLOR))), "Wrong saved color or cooldown");
        System.out.println("COLOR_STATE " + label + " color=" + expected.key() + " mask=" + personal
                + " ftb=" + ftb + " ready=" + ready + " geodes=1");
    }

    private static List<ItemStack> inventory(ServerPlayer p) {
        var result = new ArrayList<ItemStack>();
        for (int i = 0; i < p.getInventory().getContainerSize(); ++i) result.add(p.getInventory().getItem(i).copy());
        return result;
    }

    void before(ServerPlayer p, BladeColor color) {
        var menu = (BladeColorMenu)p.containerMenu;
        if (closed != null) check(!closed.clickMenuButton(p, closed.action(color)), "Old menu accepted");
        closed = menu;
        before = inventory(p);
        past = menu.action(menu.selected());
        check(!menu.clickMenuButton(p, past) && !menu.clickMenuButton(p, -1)
                && !menu.clickMenuButton(p, menu.action(BladeColor.ORIGINAL) | 7), "Current or malformed action accepted");
        if (!menu.unlocked(BladeColor.AURORA))
            check(!menu.clickMenuButton(p, menu.action(BladeColor.AURORA)), "Locked color accepted");
    }

    void after(ServerPlayer p, BladeColor expected, boolean changed) {
        var menu = (BladeColorMenu)p.containerMenu;
        check(closed == menu && menu.selected() == expected && !menu.clickMenuButton(p, menu.action(expected)),
                "Wrong selection or accepted replay");
        if (changed) check(past != menu.action(expected) && !menu.clickMenuButton(p, past), "Stale action accepted");
        var items = inventory(p);
        for (int i = 0; i < before.size(); ++i) check(ItemStack.matches(before.get(i), items.get(i)), "Changed slot " + i);
        System.out.println("COLOR_PROTECTED " + expected.key() + " change=" + changed + " unchanged=" + items.size());
    }

    void target(ServerPlayer p) {
        check(target == null && p.onGround(), "Expected a single target");
        target = EntityType.HUSK.create(p.level());
        target.setBaby(false);
        target.setNoAi(true);
        target.setSilent(true);
        target.setPersistenceRequired();
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(500);
        target.moveTo(p.getX(), p.getY(), p.getZ() + 2.45, 180, 0);
        check(p.serverLevel().addFreshEntity(target), "Cannot spawn training target");
        p.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), Set.of(), 0, 0);
        damageEvents = 0;
    }

    void damage(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        if (event.getEntity() == target && event.getNewDamage() > 0
                && event.getSource().getDirectEntity() instanceof ServerPlayer) damageEvents++;
    }

    void retire(ServerPlayer p, String name, int count) {
        check(target.isAlive() && damageEvents == count, "Unexpected damage count " + damageEvents + "/" + count);
        target.discard();
        target = null;
        p.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), Set.of(), 0, -16);
        System.out.println("COLOR_TARGET " + name + " hits=" + damageEvents);
    }
}
