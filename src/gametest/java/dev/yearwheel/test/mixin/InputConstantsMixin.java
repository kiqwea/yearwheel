package dev.yearwheel.test.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A test game leaves the real mouse alone. */
@Mixin(InputConstants.class)
abstract class InputConstantsMixin {
	@Inject(method = {"grabMouse", "releaseMouse"}, at = @At("HEAD"), cancellable = true)
	private static void yearwheel$leaveMouse(Window window, double x, double y, CallbackInfo info) {
		info.cancel();
	}
}
