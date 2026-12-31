package dev.yearwheel.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The frost of powder snow is drawn by {@code FrostOverlay}, so both kinds of cold look the same. */
@Mixin(Hud.class)
abstract class HudMixin {
	@ModifyExpressionValue(method = "extractCameraOverlays",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getTicksFrozen()I"))
	private int yearwheel$noSnowflakes(int ticks) {
		return 0;
	}
}
