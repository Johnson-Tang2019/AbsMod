package test.local.absfield;

import static test.local.absfield.UpgradeChecks.*;

import com.abyssredemption.absmod.command.SoulCommands;
import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.SpectralBladeItem;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulRecord;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.abyssredemption.absmod.spirit.ResonanceEscrow;
import com.abyssredemption.absmod.spirit.ResonanceMenu;
import com.abyssredemption.absmod.spirit.SpiritTransformationService;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;

/** Follow the same two fought weapons through the existing transactions, with test-supplied gate conditions. */
final class ResonanceChecks {
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final InteractionHand OFF = InteractionHand.OFF_HAND;
    private int step;
    private BladeSpiritEntity spirit;
    private ItemStack original;

    static ItemStack craftDark(ServerPlayer p) {
        var input = CraftingInput.of(3, 2, List.of(new ItemStack(Items.NETHERITE_SWORD), new ItemStack(Items.PURPLE_DYE),
                new ItemStack(Items.CRYING_OBSIDIAN), new ItemStack(Items.CRYING_OBSIDIAN),
                new ItemStack(Items.CRYING_OBSIDIAN), new ItemStack(Items.CRYING_OBSIDIAN)));
        var blade = p.server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, p.level())
                .orElseThrow().value().assemble(input, p.registryAccess());
        check(blade.is(item("dark_meow_blade").getItem()) && !WeaponMastery.hasHistory(blade), "dark entry recipe");
        return blade;
    }

    static void temperDark(ServerPlayer p, ItemStack blade) {
        expect(blade, 4, 4, 0, 0);
        p.setItemInHand(OFF, item("resonance_heart"));
        var price = WeaponPaths.price(1);
        p.giveExperienceLevels(price.levels());
        for (var cost : price.items())
            check(p.getInventory().add(new ItemStack(cost.item(), cost.count())), "dark materials");
        TemperingMenu.open(p);
        var menu = (TemperingMenu)p.containerMenu;
        check(menu.weapon() == blade && menu.clickMenuButton(p, menu.action(false, 3)), "dark first temper");
        p.closeContainer();
        expect(blade, 4, 4, 1, 3);
    }

    private static void move(ResonanceMenu menu, ServerPlayer p, int index) {
        menu.clicked(menu.findSlot(p.getInventory(), index).orElseThrow(), 0, ClickType.QUICK_MOVE, p);
        check(p.getInventory().getItem(index).isEmpty() && menu.getCarried().isEmpty(), "input transfer " + index);
    }

    private static void rejected(ResonanceMenu menu, ServerPlayer p, String reason, boolean bind) {
        var before = java.util.stream.IntStream.range(0, 9).mapToObj(i -> menu.getSlot(i).getItem().copy()).toList();
        check(menu.clickMenuButton(p, ResonanceMenu.CONFIRM_BUTTON) && !menu.isComplete(), "gate accepted " + reason);
        if (bind) {
            var id = menu.getSlot(0).getItem().get(BladeSoulComponents.REFERENCE);
            check(id != null && menu.currentAffection() == 0, "first confirmation did not bind");
            before.getFirst().set(BladeSoulComponents.REFERENCE, id);
        }
        for (int i = 0; i < 9; i++)
            check(ItemStack.matches(before.get(i), menu.getSlot(i).getItem()), "gate spent " + reason + " slot=" + i);
        System.out.println("FIELD_RESULT gate=" + reason + " rejected=true debit=0");
    }

    private static void mirror(ServerPlayer p, ResonanceMenu menu, BladeSoulStore store) {
        check(!menu.mirrorCleared() && menu.currentAffection() == 250 && menu.getSlot(1).getItem().getCount() == 16,
                "mirror gate setup");
        rejected(menu, p, "mirror_missing", false);
        menu.clicked(0, 0, ClickType.PICKUP, p);
        menu.clicked(menu.findSlot(p.getInventory(), 0).orElseThrow(), 0, ClickType.PICKUP, p);
        var sword = p.getMainHandItem();
        var soul = BladeSoulService.requireRecord(store, sword).soulId();
        check(BladeSoulService.winMirror(p, soul), "test mirror condition");
        BladeSoulService.setTestAffection(store, sword, 249);
        move(menu, p, 0);
        menu.broadcastChanges();
        check(menu.mirrorCleared() && menu.currentAffection() == 249, "bond gate setup");
        rejected(menu, p, "bond_249", false);
        BladeSoulService.setTestAffection(store, menu.getSlot(0).getItem(), 250);
        menu.clicked(1, 0, ClickType.PICKUP, p);
        menu.clicked(menu.findSlot(p.getInventory(), 31).orElseThrow(), 1, ClickType.PICKUP, p);
        menu.clicked(1, 0, ClickType.PICKUP, p);
        menu.broadcastChanges();
        check(menu.currentAffection() == 250 && menu.getSlot(1).getItem().getCount() == 15, "payment gate setup");
        rejected(menu, p, "amethyst_15", false);
        move(menu, p, 31);
    }

    private static void upgrade(ServerPlayer p, BladeRoute route, int target) {
        int index = route == BladeRoute.NORMAL ? 0 : 1;
        var bag = p.getInventory();
        var store = BladeSoulStore.forInitialization(p.server);
        var before = bag.getItem(index).copy();
        int bond = ResonanceMenu.affection(route, target);
        if (target > 2) BladeSoulService.setTestAffection(store, bag.getItem(index), bond);
        var costs = ResonanceMenu.costs(route, target);
        int extra = target == 2 && index == 0 ? 1 : 0;
        for (int i = 0; i < costs.size(); i++) {
            var cost = costs.get(i);
            check(bag.getItem(27 + i).isEmpty(), "occupied cost slot");
            bag.setItem(27 + i, new ItemStack(cost.item(), cost.count() + (i == 0 ? extra : 0)));
        }
        p.gameMode.useItem(p, p.level(), p.getOffhandItem(), OFF);
        check(p.containerMenu instanceof ResonanceMenu, "open resonance heart");
        var menu = (ResonanceMenu)p.containerMenu;
        move(menu, p, index);
        for (int i = 0; i < costs.size(); i++) move(menu, p, 27 + i);
        menu.broadcastChanges();
        check(menu.hasMaterials(costs), "cost slots");
        if (target == 2) {
            rejected(menu, p, route + "_unbound", true);
            BladeSoulService.setTestAffection(store, menu.getSlot(0).getItem(), bond);
        }
        if (target == 9) mirror(p, menu, store);
        menu.broadcastChanges();
        var input = BladeSoulService.requireRecord(store, menu.getSlot(0).getItem());
        check(menu.currentAffection() == bond && menu.hasMaterials(costs)
                && (target == 2 || input.soulId().equals(before.get(BladeSoulComponents.REFERENCE).soulId())), "source");
        check(menu.clickMenuButton(p, ResonanceMenu.CONFIRM_BUTTON) && menu.isComplete()
                && !menu.clickMenuButton(p, ResonanceMenu.CONFIRM_BUTTON), "payment or replay " + route + target);
        var output = menu.getSlot(0).getItem().copy();
        int damage = (int)Math.ceil((double)before.getDamageValue() * output.getMaxDamage() / before.getMaxDamage());
        check(output.is(item(BladeStage.of(route, target).itemId()).getItem())
                && output.getDamageValue() == damage && before.getHoverName().equals(output.getHoverName())
                && before.getEnchantments().equals(output.getEnchantments())
                && before.get(WeaponMastery.COMPONENT).equals(output.get(WeaponMastery.COMPONENT))
                && input.withStage(target).equals(BladeSoulService.requireRecord(store, output)), "transfer " + target);
        for (int i = 1; i < 9; i++)
            check(menu.getSlot(i).getItem().getCount() == (i == 1 ? extra : 0), "wrong debit " + target);
        p.closeContainer();
        check(ItemStack.matches(output, bag.getItem(index)), "upgrade not returned " + target);
        if (extra != 0) {
            check(bag.getItem(2).is(Items.AMETHYST_SHARD) && bag.getItem(2).getCount() == 1, "surplus not returned");
            bag.setItem(15, bag.removeItemNoUpdate(2));
        }
        single(p, output);
        System.out.println("FIELD_RESULT resonanceStage=" + route + "_" + target + " bond=" + bond
                + " materials=" + costs.size() + " surplus=" + extra + " wear=" + damage + " replay=blocked");
    }

    private static BladeSoulRecord single(ServerPlayer p, ItemStack sword) {
        var record = BladeSoulService.requireRecord(BladeSoulStore.find(p.server).orElseThrow(), sword);
        var id = record.soulId();
        check(record.ownerId().orElseThrow().equals(p.getUUID()) && record.carrier().isEmpty()
                && SoulCommands.findLoadedCopies(p.server, id).size() == 1
                && ((ResonanceEscrow.Holder)p).absmod$resonance().save(p) == null, "duplicate or retained " + id);
        int copies = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            var stack = p.getInventory().getItem(i);
            check(!SpectralBladeItem.represents(stack, id), "lingering projection");
            var history = stack.get(WeaponMastery.COMPONENT);
            if (history != null && history.id().equals(sword.get(WeaponMastery.COMPONENT).id())) copies++;
        }
        check(copies == 1, "duplicate mastery");
        return record;
    }

    private void manifest(ServerPlayer p) {
        original = p.getMainHandItem().copy();
        var soul = single(p, original).soulId();
        p.setShiftKeyDown(true);
        try {
            p.gameMode.useItem(p, p.level(), p.getMainHandItem(), MAIN);
        } finally {
            p.setShiftKeyDown(false);
        }
        var record = BladeSoulStore.find(p.server).orElseThrow().find(soul).orElseThrow();
        var carrier = record.carrier().orElseThrow();
        spirit = (BladeSpiritEntity)p.serverLevel().getEntity(carrier.entityId());
        check(spirit != null && spirit.isAlive() && record.form().equals("spirit")
                && SpectralBladeItem.represents(p.getMainHandItem(), soul)
                && !WeaponMastery.supports(p.getMainHandItem()) && !p.getMainHandItem().has(WeaponMastery.COMPONENT)
                && SoulCommands.findLoadedCopies(p.server, soul).isEmpty()
                && ItemStack.matches(original, carrier.sword()), "spirit did not retain the sole original");
    }

    private void recall(ServerPlayer p, boolean attack) {
        check(spirit.active() && spirit.isAlive(), "inactive spirit");
        if (attack) check(SpiritTransformationService.recallForAttack(p), "attack recall");
        else {
            p.setShiftKeyDown(true);
            try {
                p.interactOn(spirit, MAIN);
            } finally {
                p.setShiftKeyDown(false);
            }
        }
        check(spirit.isRemoved() && ItemStack.matches(original, p.getMainHandItem())
                && !SpiritTransformationService.recallForAttack(p), "recall changed or duplicated weapon");
        var record = single(p, p.getMainHandItem());
        check(record.soulId().equals(spirit.soulId()), "recalled a different soul");
        System.out.println("FIELD_RESULT handoff=" + record.route() + " attackRecall=" + attack + " usable=1 links=0");
    }

    private static void swap(ServerPlayer p) {
        var bag = p.getInventory();
        var temporary = bag.removeItemNoUpdate(1);
        bag.setItem(1, bag.removeItemNoUpdate(0));
        bag.setItem(0, temporary);
        p.inventoryMenu.broadcastChanges();
    }

    boolean step(ServerPlayer p, ItemStack ordinary, ItemStack dark) {
        int n = step++;
        if (n == 0) {
            expect(ordinary, 32, 32, 3, 1);
            expect(dark, 4, 4, 1, 3);
            var bag = p.getInventory();
            bag.clearContent();
            int index = 0;
            for (var blade : List.of(ordinary, dark)) {
                check(!blade.has(BladeSoulComponents.REFERENCE) && blade.getDamageValue() != 0, "fresh combat blade");
                blade.set(DataComponents.CUSTOM_NAME, Component.literal(index == 0 ? "Daybreak" : "Nightfall"));
                blade.enchant(p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING), 2);
                bag.setItem(index++, blade);
            }
            p.setItemInHand(OFF, item("resonance_heart"));
            p.inventoryMenu.broadcastFullState();
        } else if (n <= 8) upgrade(p, BladeRoute.NORMAL, n + 1);
        else if (n <= 15) upgrade(p, BladeRoute.DARK, n - 7);
        else if (n == 16 || n == 21) manifest(p);
        else if (n == 19 || n == 24) {
            recall(p, n == 24);
            swap(p);
            if (n == 24) {
                check(p.getInventory().getItem(5).isEmpty(), "dark save slot occupied");
                p.getInventory().setItem(5, p.getInventory().removeItemNoUpdate(1));
                return true;
            }
        }
        return false;
    }

    static String snapshot(ServerPlayer p) {
        var result = new StringBuilder();
        for (int index : new int[]{0, 5}) {
            var sword = p.getInventory().getItem(index);
            var record = single(p, sword);
            boolean day = index == 0;
            expect(sword, day ? 32 : 4, day ? 32 : 4, day ? 3 : 1, day ? 1 : 3);
            check(record.stage() == (day ? 9 : 8) && record.route() == (day ? BladeRoute.NORMAL : BladeRoute.DARK)
                    && record.mirrorCleared() == day && record.affection().orElseThrow() == (day ? 250 : 100)
                    && sword.isEnchanted() && p.serverLevel().getEntitiesOfClass(BladeSpiritEntity.class,
                    p.getBoundingBox().inflate(32), spirit -> record.soulId().equals(spirit.soulId())).isEmpty(),
                    "wrong final blade or active spirit");
            result.append(record).append('/').append(sword.save(p.registryAccess())).append('\n');
        }
        System.out.println("FIELD_RESULT resonance=normal_IX+dark_VIII unique=2");
        return result.toString();
    }
}
