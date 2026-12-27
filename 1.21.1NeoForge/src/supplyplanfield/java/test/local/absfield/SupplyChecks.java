package test.local.absfield;

import static test.local.absfield.SupplyPlanField.check;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.SupplyPlanMenu;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.util.DefaultGunAttachments;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;

/** Production data are only read. The expected shopping lists are independent of UpgradePlan. */
final class SupplyChecks {
    enum Bill {
        NONE(null, false, 0, 0, ""),
        BLADE(Role.BLADE, false, 3, 25, "amethyst_shard=8 copper_ingot=8 diamond=2 lapis_lazuli=16"),
        NINE(Role.BLADE, false, 9, 250, "amethyst_shard=8 copper_ingot=8 diamond=10 lapis_lazuli=16 amethyst_block=28 "
                + "ender_pearl=4 blaze_rod=4 ghast_tear=2 phantom_membrane=4 chorus_fruit=16 shulker_shell=2 "
                + "nether_star=1 heart_of_the_sea=1"),
        BOW(Role.BOW, true, 2, 0, "echo_shard=1 crying_obsidian=1 pink_petals=1 obsidian=1"),
        STAFF(Role.STAFF, false, 3, 0, "pink_petals=2 copper_ingot=1 amethyst_block=1"),
        GUN(Role.GUN, true, 2, 0, "echo_shard=1 crying_obsidian=1 pink_petals=1 obsidian=1");

        final Role role;
        final boolean convert;
        final int target, bond;
        final String prices;

        Bill(Role role, boolean convert, int target, int bond, String prices) {
            this.role = role;
            this.convert = convert;
            this.target = target;
            this.bond = bond;
            this.prices = prices;
        }
    }

    private final List<ItemStack> original = new ArrayList<>();
    private boolean ready, upgraded;
    private ItemStack initial, advanced;
    private int oldSave, oldClear;
    private SupplyPlanMenu closed;
    private int closedAction;

    private static ItemStack local(String name) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(name)).orElseThrow().getDefaultInstance();
    }

    private static ItemStack box(boolean empty) {
        var box = new ItemStack(Items.PINK_SHULKER_BOX);
        var contents = new ArrayList<ItemStack>();
        contents.add(new ItemStack(Items.ECHO_SHARD));
        if (!empty) {
            contents.add(new ItemStack(Items.AMETHYST_SHARD));
            contents.add(new ItemStack(Items.LAPIS_LAZULI));
        }
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents));
        return box;
    }

    static void setup(ServerPlayer p) {
        var bag = p.getInventory();
        check(bag.countItem(Items.AMETHYST_SHARD) == 0 && p.getOffhandItem().isEmpty(), "Expected a fresh player");
        for (int i = 0; i < 17; ++i) {
            if (bag.getItem(i).isEmpty()) continue;
            check(bag.getItem(19 + i).isEmpty(), "Occupied starter pocket");
            bag.setItem(19 + i, bag.removeItemNoUpdate(i));
        }
        bag.setItem(0, local("resonance_heart"));
        bag.setItem(1, local("meow_blade"));
        bag.setItem(2, local("blossom_bow"));
        bag.setItem(3, local("blossom_staff"));
        var id = Petalweaver.id("blossom_gun");
        bag.setItem(4, GunItemBuilder.create().setId(id).setCount(1)
                .putAllVirtualAttachment(DefaultGunAttachments.defaults(id))
                .setFireMode(FireMode.SEMI).setAmmoCount(13).build(p.registryAccess()));
        bag.setItem(5, local("field_guide"));
        bag.setItem(6, new ItemStack(Items.PAPER));
        bag.setItem(7, new ItemStack(Items.AMETHYST_SHARD, 3));
        bag.setItem(8, new ItemStack(Items.COPPER_INGOT, 3));
        bag.setItem(9, new ItemStack(Items.COPPER_INGOT, 5));
        bag.setItem(10, new ItemStack(Items.AMETHYST_SHARD, 4));
        bag.setItem(11, new ItemStack(Items.DIAMOND, 2));
        bag.setItem(12, new ItemStack(Items.LAPIS_LAZULI, 15));
        bag.setItem(13, new ItemStack(Items.PINK_PETALS));
        bag.setItem(14, new ItemStack(Items.OBSIDIAN));
        bag.setItem(15, box(false));
        bag.setItem(16, new ItemStack(Items.CRYING_OBSIDIAN));
        p.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.AMETHYST_SHARD));
        p.setExperienceLevels(12);
        p.inventoryMenu.broadcastFullState();
    }

    void remember(ServerPlayer p) {
        var bag = p.getInventory();
        check(original.isEmpty() && p.getOffhandItem().is(Items.AMETHYST_SHARD) && p.experienceLevel == 12
                && bag.getItem(1).is(local("meow_blade").getItem())
                && ItemStack.matches(bag.getItem(15), box(false)), "Wrong inventory at login");
        for (int i = 0; i < bag.getContainerSize(); ++i) original.add(bag.getItem(i).copy());
        System.out.println("SUP_LIST_OWNER " + p.getUUID());
    }

    /** Equipment controls move existing items in a disposable loadout, never edit the saved plan. */
    void refill(ServerPlayer p, boolean fill) {
        unchanged(p);
        var bag = p.getInventory();
        check(ready != fill && p.containerMenu instanceof SupplyPlanMenu, "Out-of-order shulker transfer");
        bag.setItem(15, box(fill));
        bag.setItem(17, fill ? new ItemStack(Items.AMETHYST_SHARD) : ItemStack.EMPTY);
        bag.setItem(18, fill ? new ItemStack(Items.LAPIS_LAZULI) : ItemStack.EMPTY);
        ready = fill;
        bag.setChanged();
        p.containerMenu.broadcastChanges();
        unchanged(p);
        System.out.println("SUP_LIST_TRANSFER filled=" + ready);
    }

    void replace(ServerPlayer p, boolean next) {
        unchanged(p);
        var bag = p.getInventory();
        check(next != upgraded && p.containerMenu == p.inventoryMenu, "Unexpected weapon swap");
        if (next) {
            initial = bag.getItem(1);
            advanced = local("meow_blade_stage_2");
        }
        bag.setItem(1, next ? advanced : initial);
        upgraded = next;
        p.inventoryMenu.broadcastChanges();
        unchanged(p);
        System.out.println("SUP_LIST_SUBSTITUTE tier=" + (next ? 2 : 1));
    }

    private void unchanged(ServerPlayer p) {
        var bag = p.getInventory();
        for (int i = 0; i < original.size(); ++i) {
            var expected = original.get(i);
            if (upgraded && i == 1) expected = local("meow_blade_stage_2");
            if (ready && i == 15) expected = box(true);
            if (ready && i == 17) expected = new ItemStack(Items.AMETHYST_SHARD);
            if (ready && i == 18) expected = new ItemStack(Items.LAPIS_LAZULI);
            check(ItemStack.matches(expected, bag.getItem(i)), "Changed item at " + i + " " + bag.getItem(i));
        }
        for (int i = 1; i <= 4; ++i) {
            var stack = bag.getItem(i);
            check(!stack.has(WeaponMastery.COMPONENT) && !stack.has(BladeSoulComponents.REFERENCE),
                    "Identity added in slot " + i);
        }
        var gun = bag.getItem(4);
        check(p.experienceLevel == 12 && p.containerMenu.getCarried().isEmpty()
                && IGun.getIGunOrNull(gun).getCurrentAmmoCount(gun) == 13, "Unexpected cost or ammo change");
        if (p.containerMenu instanceof TemperingMenu m) check(!m.done(), "Unexpected payment");
    }

    void checkPlan(ServerPlayer p, String label, Bill expected, boolean viewed, boolean pin) {
        unchanged(p);
        var saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var data = saved.getCompound("absmod:supply_plan");
        var plain = new CompoundTag();
        if (expected != Bill.NONE) {
            plain.putString("role", expected.role.name().toLowerCase(Locale.ROOT));
            plain.putString("route", "normal");
            plain.putInt("stage", 1);
            plain.putBoolean("convert", expected.convert);
            plain.putInt("target", expected.target);
        }
        check((expected != Bill.NONE) == saved.contains("absmod:supply_plan") && data.equals(plain), "Wrong personal plan " + data);
        check(pin ? saved.getString("absmod:journey_pin").equals("absmod:progression/survey/signal")
                : !saved.contains("absmod:journey_pin"), "Wrong journey target");
        var snap = SupplyPlan.snapshot(p);
        inspect(snap, expected, ready);
        var entry = p.server.getAdvancements().get(Petalweaver.id("progression/tempering/plan"));
        var file = ServerQuestFile.INSTANCE;
        var quest = file.getQuest(0x56D0715C1100004CL);
        check(entry != null && p.getAdvancements().getOrStartProgress(entry).isDone() == viewed
                && quest != null && file.getTeamData(p).orElseThrow().isCompleted(quest) == viewed, "Wrong 4C at " + label);
        System.out.println("SUP_LIST_STATE " + label + " bill=" + expected + " status=" + snap.status()
                + " lines=" + snap.lines().size() + " missing=" + snap.missingKinds() + " bond=" + snap.requiredBond()
                + " mirror=" + snap.needsMirror() + " viewed=" + viewed + " pinned=" + pin + " level=12 ammo=13 ids=0");
    }

    static void inspect(SupplyPlan.Snapshot snap, Bill expected, boolean full) {
        check(snap.requiredBond() == expected.bond && snap.needsMirror() == (expected == Bill.NINE), "Wrong bond/mirror");
        var choice = snap.selection();
        if (expected == Bill.NONE) {
            check(snap.status() == SupplyPlan.Status.NONE && choice == null && snap.lines().isEmpty(), "Unexpected saved bill");
            return;
        }
        check(choice != null && choice.source().role() == expected.role && choice.source().route() == BladeRoute.NORMAL
                && choice.source().stage() == 1 && choice.convert() == expected.convert && choice.target() == expected.target,
                "Wrong source or route " + choice);
        int count = 0;
        var actual = new ArrayList<String>();
        for (var line : snap.lines()) {
            var item = BuiltInRegistries.ITEM.getKey(line.item());
            check(item.getNamespace().equals("minecraft"), "Unexpected material " + item);
            String id = item.getPath();
            actual.add(id + "=" + line.required());
            int have = switch (id) {
                case "amethyst_shard" -> full ? 8 : 7;
                case "lapis_lazuli" -> full ? 16 : 15;
                case "copper_ingot" -> 8;
                case "diamond" -> 2;
                case "pink_petals", "obsidian", "crying_obsidian" -> 1;
                default -> 0;
            };
            check(line.available() == have && line.missing() == Math.max(0, line.required() - have), "Wrong holdings " + line);
            if (line.missing() > 0) ++count;
        }
        check(expected.prices.equals(String.join(" ", actual)) && snap.missingKinds() == count
                && snap.status() == (count > 0 ? SupplyPlan.Status.ACTIVE : SupplyPlan.Status.READY), "Incorrect total " + snap);
    }

    void unopened(ServerPlayer p) {
        var m = (TemperingMenu)p.containerMenu;
        check(m.position() == 1 && !m.clickMenuButton(p, m.supplyAction(false, 3))
                && !m.clickMenuButton(p, m.planAction(true, 0)) && !m.clickMenuButton(p, m.supplyAction(true, 2)),
                "Unopened or invalid conversion");
        System.out.println("SUP_LIST_REJECT unopened conversion");
    }

    void original(ServerPlayer p) {
        var m = (TemperingMenu)p.containerMenu;
        int save = m.supplyAction(false, 3);
        check(!m.clickMenuButton(p, m.supplyAction(false, 10)) && !m.clickMenuButton(p, m.supplyAction(false, 1)),
                "Out of range accepted");
        var blade = m.weapon();
        p.getInventory().setItem(1, blade.copy());
        check(!m.clickMenuButton(p, save), "Substituted original");
        p.getInventory().setItem(1, blade);
        m.broadcastChanges();
        check(!m.clickMenuButton(p, save), "Substitution did not invalidate preview");
        oldSave = save;
        System.out.println("SUP_LIST_REJECT range substituted invalidated");
    }

    void replay(ServerPlayer p) {
        var m = (TemperingMenu)p.containerMenu;
        check(m.tracks(false, 3) && !m.clickMenuButton(p, oldSave) && !m.clickMenuButton(p, m.supplyAction(false, 3)),
                "Repeated save");
        oldClear = m.clearSupplyAction();
        System.out.println("SUP_LIST_REJECT repeated oldSave");
    }

    void rememberClear(ServerPlayer p) {
        closed = (SupplyPlanMenu)p.containerMenu;
        closedAction = closed.clearSupplyAction();
        check(closedAction > 0 && !closed.clickMenuButton(p, closedAction + 1), "Wrong overview code");
        var shard = p.getOffhandItem();
        p.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        check(!closed.clickMenuButton(p, closedAction), "No shard still accepted");
        p.setItemSlot(EquipmentSlot.OFFHAND, shard);
        System.out.println("SUP_LIST_REJECT incorrect missingShard");
    }

    void stale(ServerPlayer p) {
        var m = (TemperingMenu)p.containerMenu;
        check(m.tracks(false, 9) && !m.clickMenuButton(p, oldClear) && !closed.clickMenuButton(p, closedAction),
                "A stale clear removed a new goal");
        oldSave = m.supplyAction(false, 3);
        System.out.println("SUP_LIST_REJECT staleClear closedMenu");
    }

    void switched(ServerPlayer p) {
        var m = (TemperingMenu)p.containerMenu;
        check(m.position() == 2 && !m.clickMenuButton(p, oldSave) && !m.clickMenuButton(p, m.supplyAction(false, 3)),
                "Old plan survived a weapon change");
        System.out.println("SUP_LIST_REJECT changedWeapon staleVersion");
    }
}
