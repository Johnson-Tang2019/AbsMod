package com.abyssredemption.absmod.spirit;

import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import java.util.*;

/** Server-owned input escrow with read-only preview slots and one commit per opening. */
public final class ResonanceMenu extends AbstractContainerMenu {
    public static final MenuType<ResonanceMenu> TYPE = new MenuType<>(ResonanceMenu::new,
            net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS);
    public static final int CONFIRM_BUTTON = 0;
    public static final int TEMPER_BUTTON = 1;
    public static final int WIDTH = 216;
    public static final int HEIGHT = 226;
    private static final int INPUT_SLOTS = ResonanceEscrow.INPUT_SLOTS;
    private static final int PREVIEW_SLOT = 10;
    private static final int FIRST_COST_SLOT = 12;
    private static final int MAX_COST_SLOTS = 3;

    private final DataSlot affectionTenths = DataSlot.standalone();
    private final DataSlot mirror = DataSlot.standalone();
    public boolean mirrorCleared() { return mirror.get() != 0; }
    private final DataSlot completed = DataSlot.standalone();
    private final SimpleContainerData guidance = new SimpleContainerData(4);
    private final SimpleContainer contents;
    private final ResonanceEscrow escrow;
    private final Player viewer;
    private static final int[] AFFECTION={0,0,10,25,45,70,100,140,190,250};
    public record Cost(Item item,int count){}
    public static List<Cost> costs(int target) {
        return switch(target) {
            case 2 -> List.of(new Cost(Items.AMETHYST_SHARD,8),new Cost(Items.COPPER_INGOT,8));
            case 3 -> List.of(new Cost(Items.DIAMOND,2),new Cost(Items.LAPIS_LAZULI,16));
            case 4 -> List.of(new Cost(Items.AMETHYST_BLOCK,4),new Cost(Items.ENDER_PEARL,4));
            case 5 -> List.of(new Cost(Items.DIAMOND,4),new Cost(Items.BLAZE_ROD,4));
            case 6 -> List.of(new Cost(Items.GHAST_TEAR,2),new Cost(Items.PHANTOM_MEMBRANE,4),new Cost(Items.AMETHYST_BLOCK,8));
            case 7 -> List.of(new Cost(Items.CHORUS_FRUIT,16),new Cost(Items.SHULKER_SHELL,2),new Cost(Items.DIAMOND,4));
            case 8 -> List.of(new Cost(Items.NETHER_STAR,1),new Cost(Items.HEART_OF_THE_SEA,1));
            case 9 -> List.of(new Cost(Items.AMETHYST_BLOCK,16));
            default -> List.of();
        };
    }
    public static List<Cost> costs(BladeRoute route,int target) {
        if(route==BladeRoute.NORMAL)return costs(target);
        return switch(target) {
            case 2 -> List.of(new Cost(Items.OBSIDIAN,8));
            case 3 -> List.of(new Cost(Items.GOLD_INGOT,8),new Cost(Items.BLAZE_ROD,2));
            case 4 -> List.of(new Cost(Items.CRYING_OBSIDIAN,8));
            case 5 -> List.of(new Cost(Items.GHAST_TEAR,2));
            case 6 -> List.of(new Cost(Items.NETHERITE_SCRAP,2));
            case 7 -> List.of(new Cost(Items.BLAZE_ROD,8),new Cost(Items.ENDER_PEARL,8));
            case 8 -> List.of(new Cost(Items.NETHERITE_INGOT,1));
            default -> List.of();
        };
    }
    public static int affection(BladeRoute route,int target) {
        return route==BladeRoute.NORMAL?AFFECTION[target]:new int[]{0,0,5,12,22,35,50,70,100}[target];
    }
    public ResonanceMenu(int id,Inventory inventory) {
        super(TYPE, id);
        viewer = inventory.player;
        escrow = viewer instanceof ServerPlayer player ? ResonanceEscrow.of(player) : null;
        contents = escrow == null ? new SimpleContainer(ResonanceEscrow.MENU_SLOTS) : escrow;
        if (escrow != null && !escrow.locked()) {
            setCarried(escrow.takeCursor());
        }
        addDataSlot(affectionTenths);
        addDataSlot(completed);
        addDataSlot(mirror);
        addDataSlots(guidance);
        for (int i = 0; i < contents.getContainerSize(); i++) {
            final int position = i;
            boolean material = i > 0 && i < INPUT_SLOTS;
            boolean cost = i >= FIRST_COST_SLOT && i < FIRST_COST_SLOT + MAX_COST_SLOTS;
            int x = material ? 53 + (i - 1) * 18 : cost ? 53 + (i - FIRST_COST_SLOT) * 18 : 16;
            int y = i < INPUT_SLOTS ? 48 : 89;
            addSlot(new Slot(contents, i, x, y) {
                @Override public boolean isActive() {
                    return position < INPUT_SLOTS || position == PREVIEW_SLOT || cost;
                }
                @Override public boolean mayPlace(ItemStack stack) {
                    return position < INPUT_SLOTS && (position != 0 || stack.getItem() instanceof MeowBladeItem);
                }
                @Override public boolean mayPickup(Player player) {
                    return position < INPUT_SLOTS;
                }
                @Override public int getMaxStackSize() {
                    return position == 0 ? 1 : super.getMaxStackSize();
                }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, column + row * 9 + 9, 28 + column * 18, 146 + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, 28 + column * 18, 204));
        }
    }

    public double currentAffection() {
        return affectionTenths.get() < 0 ? -1 : affectionTenths.get() / 10.0;
    }

    public boolean isComplete() {
        return completed.get() != 0;
    }

    public boolean hasMaterials(List<Cost> costs) {
        for (var cost : costs) {
            if (materialCount(cost.item()) < cost.count()) {
                return false;
            }
        }
        return true;
    }

    private int materialCount(Item material) {
        int count = 0;
        for (int slot = 1; slot < INPUT_SLOTS; slot++) {
            var stack = contents.getItem(slot);
            if (stack.is(material)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static ItemStack label(Item item,String key,Object... args) {
        var stack=new ItemStack(item);stack.set(DataComponents.CUSTOM_NAME,Component.translatable(key,args));return stack;
    }
    @Override public void broadcastChanges() {
        if (viewer instanceof ServerPlayer player) {
            updatePreview(player);
        }
        super.broadcastChanges();
    }

    public BondAdvice advice() {
        return new BondAdvice(guidance.get(0), guidance.get(1), guidance.get(2), guidance.get(3));
    }

    private void setAdvice(BondAdvice value) {
        guidance.set(0, value.flags());
        guidance.set(1, value.followTicks());
        guidance.set(2, value.combatHits());
        guidance.set(3, value.secondsLeft());
    }

    private static BondAdvice adviceFor(ServerPlayer player, BladeSoulRecord record) {
        var day = BladeAffection.dailyStatus(player, record).orElse(null);
        if (day == null) return BondAdvice.UNKNOWN;
        var world = player.server.overworld();
        boolean cycle = world.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DAYLIGHT);
        boolean peaceful = world.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL;
        boolean cod = !day.gifted() && player.getInventory().items.stream().anyMatch(s -> s.is(Items.COD));
        return BondAdvice.daily(world.getDayTime(), day.day(), cycle, peaceful, cod,
                day.talked(), day.gifted(), day.bathed(), day.follow(), day.walking(), day.combat(), day.hits());
    }

    private void updatePreview(ServerPlayer player) {
        setAdvice(BondAdvice.NONE);
        affectionTenths.set(0);
        mirror.set(0);
        contents.setItem(PREVIEW_SLOT, ItemStack.EMPTY);
        for (int i = FIRST_COST_SLOT; i < FIRST_COST_SLOT + MAX_COST_SLOTS; i++) {
            contents.setItem(i, ItemStack.EMPTY);
        }
        var sword = contents.getItem(0);
        if (!(sword.getItem() instanceof MeowBladeItem blade)) {
            return;
        }
        BladeSoulRecord owned = null;
        if (sword.has(BladeSoulComponents.REFERENCE)) {
            try {
                var store = BladeSoulStore.find(player.level().getServer());
                owned = store.map(saved -> BladeSoulService.requireRecord(saved, sword))
                        .filter(r -> r.ownerId().filter(player.getUUID()::equals).isPresent()).orElse(null);
                mirror.set(owned != null && owned.mirrorCleared() ? 1 : 0);
                int value = owned == null ? -1 : (int) Math.floor(owned.affection().orElse(0D) * 10);
                affectionTenths.set(Math.clamp(value, -1, Short.MAX_VALUE));
            } catch (IllegalStateException error) {
                affectionTenths.set(-1);
            }
        }
        int target = blade.stage().number() + 1;
        var route = blade.stage().route();
        if (!route.accepts(target)) {
            contents.setItem(PREVIEW_SLOT, label(Items.BARRIER, "resonance.absmod.max_stage"));
            return;
        }
        if (!escrow.locked() && BondAdvice.needed(isComplete(), target == 9 && !mirrorCleared(),
                affectionTenths.get(), affection(route, target))) {
            setAdvice(owned == null ? BondAdvice.FIRST : adviceFor(player, owned));
        }
        var stage = BladeStage.of(route, target);
        var next = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("absmod", stage.itemId()));
        contents.setItem(PREVIEW_SLOT, label(next, "resonance.absmod.preview", target,
                stage.attackDamage(), stage.baseAttackSpeed(), affection(route, target)));
        int slot = FIRST_COST_SLOT;
        for (var cost : costs(route, target)) {
            int inserted = materialCount(cost.item());
            int missing = Math.max(0, cost.count() - inserted);
            var preview = new ItemStack(cost.item(), cost.count());
            preview.set(DataComponents.LORE, new ItemLore(List.of(
                    Component.translatable("screen.absmod.resonance.material_progress", inserted, cost.count()),
                    Component.translatable("screen.absmod.resonance.material_missing", missing))));
            contents.setItem(slot++, preview);
        }
    }

    public boolean canOpenTempering() {
        if (!getCarried().isEmpty() || isComplete() || (escrow != null && escrow.locked())) return false;
        if (!(viewer.getMainHandItem().getItem() instanceof ResonanceHeartItem)
                && !(viewer.getOffhandItem().getItem() instanceof ResonanceHeartItem)) return false;
        for (int i = 0; i < INPUT_SLOTS; i++) if (!contents.getItem(i).isEmpty()) return false;
        return true;
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (button == TEMPER_BUTTON && player == viewer && player instanceof ServerPlayer server
                && player.containerMenu == this && canOpenTempering()) {
            com.abyssredemption.absmod.growth.TemperingMenu.open(server);
            return true;
        }
        if (button != CONFIRM_BUTTON || player != viewer || !(player instanceof ServerPlayer serverPlayer) || isComplete()) {
            return false;
        }
        upgrade(serverPlayer);
        broadcastChanges();
        broadcastFullState();
        return true;
    }

    @Override public void clicked(int slot, int button, ClickType type, Player player) {
        if ((escrow != null && escrow.locked()) || type == ClickType.THROW
                || (slot == -999 && type == ClickType.PICKUP)
                || (slot >= INPUT_SLOTS && slot < contents.getContainerSize())) {
            return;
        }
        super.clicked(slot, button, type, player);
    }

    private void upgrade(ServerPlayer player) {
        if (escrow.locked()) {
            ResonanceEscrow.notify(player, "recovery_blocked");
            return;
        }
        try {
            var sword=contents.getItem(0);
            if(sword.getCount()!=1 || !(sword.getItem() instanceof MeowBladeItem blade))throw new IllegalStateException("not_blade");
            int target=blade.stage().number()+1;
            if (!blade.stage().route().accepts(target)) {
                throw new IllegalStateException("max_stage");
            }
            var server = player.level().getServer();
            var store = BladeSoulStore.forInitialization(server);
            BladeSoulRecord before;
            if (sword.has(BladeSoulComponents.REFERENCE)) {
                before = BladeSoulService.requireRecord(store, sword);
            } else {
                sword = sword.copy();
                before = BladeSoulService.initialize(store, sword, player.getUUID());
                SpiritTransferJournal.write(server, before);
                contents.setItem(0, sword);
            }
            if(!before.ownerId().filter(player.getUUID()::equals).isPresent())throw new IllegalStateException("not_owner");
            if (target == 9 && !before.mirrorCleared()) throw new IllegalStateException("boss_locked");
            if(before.affection().orElse(0D)<affection(blade.stage().route(),target))throw new IllegalStateException("affection");
            var costs = costs(blade.stage().route(), target);
            if (!hasMaterials(costs)) {
                throw new IllegalStateException("materials");
            }
            var next=(MeowBladeItem)BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("absmod",BladeStage.of(blade.stage().route(),target).itemId()));
            var output = new ArrayList<>(escrow.copyInputs());
            output.set(0, BladeComponentTransfer.transfer(sword, next));
            for (var cost : costs) {
                int remaining = cost.count();
                for (int slot = 1; slot < INPUT_SLOTS && remaining > 0; slot++) {
                    var stack = output.get(slot);
                    if (stack.is(cost.item())) {
                        int used = Math.min(remaining, stack.getCount());
                        stack.shrink(used);
                        remaining -= used;
                    }
                }
            }
            escrow.prepare(player, before, List.copyOf(output));
            escrow.settle(player);
            completed.set(1);
            ResonanceEscrow.notify(player, "success");
        } catch(IllegalStateException error) {
            ResonanceEscrow.notify(player, escrow.locked() ? "recovery_blocked" : error.getMessage());
        }
    }
    @Override public boolean stillValid(Player player){return player.isAlive();}
    @Override public ItemStack quickMoveStack(Player player,int slot) {
        if((escrow != null && escrow.locked()) || slot<0 || slot>=slots.size() || slot>=9 && slot<27)return ItemStack.EMPTY;
        var source=slots.get(slot);if(!source.hasItem())return ItemStack.EMPTY;
        var stack=source.getItem();var copy=stack.copy();
        boolean moved=slot<9?moveItemStackTo(stack,27,slots.size(),true):
            stack.getItem() instanceof MeowBladeItem?moveItemStackTo(stack,0,1,false):moveItemStackTo(stack,1,9,false);
        if(!moved)return ItemStack.EMPTY;
        source.setChanged();return copy;
    }
    @Override public void removed(Player player) {
        if (escrow != null) {
            escrow.retainCursor(getCarried());
            setCarried(ItemStack.EMPTY);
        }
        super.removed(player);
        if (escrow != null && escrow.returnItems(player.getInventory())) {
            ResonanceEscrow.notify((ServerPlayer) player, "recovery_retained");
        }
    }
}
