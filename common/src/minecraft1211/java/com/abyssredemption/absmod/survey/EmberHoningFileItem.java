package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.garden.CherryAxeItem;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.spirit.BladeMaintenance;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

/** Pay for a single in-place durability repair. No anvil output or replacement weapon is created. */
public final class EmberHoningFileItem extends Item {
    private static final ResourceLocation INGOT = ResourceLocation.fromNamespaceAndPath("absmod", "ember_silver_ingot");
    private static final String READY = "absmod:ember_honing_file_ready";
    private static final int COOLDOWN = 20;
    private static final int PARTS = 4;
    private static final Set<Class<? extends Item>> EQUIPMENT = Set.of(
            PickaxeItem.class, AxeItem.class, ShovelItem.class, HoeItem.class, SwordItem.class, ArmorItem.class,
            CherryAxeItem.class, MeowBladeItem.class, BlossomBowItem.class, BlossomStaffItem.class);

    public EmberHoningFileItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("survey.absmod.hone.use").withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.translatable("survey.absmod.hone.cost").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity user) {
        return 72000;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        // A block that already handled the click keeps its normal behavior.
        return context.getHand() == InteractionHand.MAIN_HAND ? InteractionResult.FAIL : InteractionResult.PASS;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        var file = user.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || !file.is(this)) return InteractionResultHolder.pass(file);
        // Latch the press until release. A vanilla item cooldown would return PASS and use the offhand staff.
        if (user.isAlive() && !user.isSpectator() && !user.isUsingItem()) {
            user.startUsingItem(hand);
            if (user instanceof ServerPlayer player && player.connection != null
                    && player.server.getPlayerList().getPlayer(player.getUUID()) == player
                    && player.getUseItem() == file && player.getMainHandItem() == file && file.getCount() == 1)
                inspect(player);
        }
        return InteractionResultHolder.consume(file);
    }

    private static boolean supported(ItemStack stack) {
        if (stack.getCount() != 1 || stack.getMaxStackSize() != 1 || !stack.isDamageableItem() || !stack.isRepairable())
            return false;
        var type = stack.getItem();
        if (stack.has(BladeSoulComponents.REFERENCE) && !(type instanceof MeowBladeItem)) return false;
        if (stack.is(Items.SHEARS) || stack.is(Items.FLINT_AND_STEEL) || stack.is(Items.BRUSH)
                || stack.is(Items.FISHING_ROD)) return true;
        var source = BuiltInRegistries.ITEM.getKey(type).getNamespace();
        return ("minecraft".equals(source) || "absmod".equals(source)) && EQUIPMENT.contains(type.getClass())
                && (!(type instanceof ArmorItem armor) || armor.getType() != ArmorItem.Type.BODY);
    }

    private static ItemStack payment(ServerPlayer player) {
        var ingot = BuiltInRegistries.ITEM.getOptional(INGOT).map(Item::getDefaultInstance).orElse(ItemStack.EMPTY);
        if (!ingot.isEmpty()) for (var stack : player.getInventory().items)
            if (ItemStack.isSameItemSameComponents(stack, ingot)) return stack;
        return ItemStack.EMPTY;
    }

    private static void tell(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("survey.absmod.hone." + key, args), true);
    }

    private static void inspect(ServerPlayer player) {
        if (player.containerMenu != player.inventoryMenu || !player.inventoryMenu.getCarried().isEmpty()
                || WeaponPaths.busy(player)) {
            tell(player, "busy");
            return;
        }
        if (player.pick(player.blockInteractionRange(), 1, false).getType() != HitResult.Type.MISS) {
            tell(player, "air");
            return;
        }
        boolean pay = player.isShiftKeyDown();
        var data = player.getPersistentData();
        long now = player.server.overworld().getGameTime();
        long remaining = data.getLong(READY) - now;
        if (pay && remaining > 0 && remaining <= COOLDOWN) {
            tell(player, "wait");
            return;
        }
        var gear = player.getOffhandItem();
        if (!supported(gear)) {
            tell(player, "unsupported");
            return;
        }
        int max = gear.getMaxDamage(), damage = gear.getDamageValue();
        if (max < PARTS || damage < 0 || damage > max || damage != gear.getOrDefault(DataComponents.DAMAGE, -1)) {
            tell(player, "unsupported");
            return;
        }
        if (damage == 0) {
            tell(player, "full");
            return;
        }
        if (gear.getItem() instanceof MeowBladeItem && !BladeMaintenance.allows(player, gear)) {
            tell(player, "soul");
            return;
        }
        int restore = Math.min(damage, max / PARTS);
        var ingot = payment(player);
        if (!pay) {
            tell(player, ingot.isEmpty() ? "short" : "preview", max - damage, max - damage + restore, max);
            return;
        }
        if (!Expedition.eligible(player)) {
            tell(player, "mode");
            return;
        }
        if (ingot.isEmpty()) {
            tell(player, "missing");
            return;
        }
        // The whitelist is deliberately limited to items backed by the standard damage component.
        gear.set(DataComponents.DAMAGE, damage - restore);
        ingot.shrink(1);
        data.putLong(READY, now + COOLDOWN);
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        BladeAdvancements.award(player, "survey/hone");
        player.playNotifySound(SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, .45F, 1.3F);
        tell(player, "done", restore, max - damage + restore, max);
    }
}
