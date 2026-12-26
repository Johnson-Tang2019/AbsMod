package com.abyssredemption.absmod.mixin;

import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.MeowBladeItem;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Both menus keep the left item, so never sacrifice a soul or a tracked weapon on the right. */
@Mixin({AnvilMenu.class,GrindstoneMenu.class})
public abstract class BladeCombineMenuMixin {
    @Inject(method="createResult",at=@At("TAIL"))
    private void preserveSecondSoul(CallbackInfo callback) {
        var menu=(AbstractContainerMenu)(Object)this;
        var second = menu.getSlot(1).getItem();
        if (!menu.getSlot(0).getItem().isEmpty()
                && (second.getItem() instanceof MeowBladeItem || WeaponMastery.hasHistory(second)))
            menu.getSlot(2).set(ItemStack.EMPTY);
    }
}
