package test.local.absfield.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Let MouseHandler track its own state without warping or capturing the operating system cursor. */
@Mixin(InputConstants.class)
abstract class LocalCursorMixin {
    @Inject(method = "grabOrReleaseMouse", at = @At("HEAD"), cancellable = true)
    private static void localCursor(long window, int mode, double x, double y, CallbackInfo callback) {
        callback.cancel();
    }
}
