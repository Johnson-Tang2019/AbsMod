package test.local.absfield.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import test.local.absfield.HeavyInputField;

/** Only the optional modifier profile emulates GLFW's state read while dispatching a chord. */
@Mixin(InputConstants.class)
abstract class ModifierStateMixin {
    @Inject(method = "isKeyDown", at = @At("HEAD"), cancellable = true)
    private static void held(long window, int code, CallbackInfoReturnable<Boolean> result) {
        if ((code == GLFW.GLFW_KEY_LEFT_CONTROL || code == GLFW.GLFW_KEY_LEFT_SHIFT)
                && code == HeavyInputField.heldModifier) result.setReturnValue(true);
    }
}
