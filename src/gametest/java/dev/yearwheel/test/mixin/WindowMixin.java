package dev.yearwheel.test.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.Window;
import org.lwjgl.sdl.SDLHints;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The window of a test game is made hidden, as every window of the game, and then never shown: it cannot take the focus
 * from or cover what somebody does at this computer, unless they asked to watch (-Pshow=true). Pictures are taken from what the game draws, not from the screen.
 */
@Mixin(Window.class)
abstract class WindowMixin {
	@WrapOperation(method = "show", at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLVideo;SDL_ShowWindow(J)Z", remap = false))
	private boolean yearwheel$stayHidden(long window, Operation<Boolean> original) {
		if (Boolean.getBoolean("yearwheel.test.show")) {
			// Somebody wants to watch: on the screen, but whatever they are typing into stays in front of the keyboard.
			SDLHints.SDL_SetHint("SDL_WINDOW_ACTIVATE_WHEN_SHOWN", "0");
			return original.call(window);
		}

		return true;
	}
}
