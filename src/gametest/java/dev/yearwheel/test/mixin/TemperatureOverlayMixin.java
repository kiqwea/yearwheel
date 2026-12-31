package dev.yearwheel.test.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.yearwheel.client.heat.TemperatureOverlay;
import dev.yearwheel.test.FilmCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Pictures without the hotbar still show the numbers in the air. */
@Mixin(value = TemperatureOverlay.class, remap = false)
abstract class TemperatureOverlayMixin {
	@ModifyExpressionValue(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Hud;isHidden()Z"))
	private static boolean yearwheel$show(boolean hidden) {
		return hidden && !Boolean.getBoolean("yearwheel.test.numbers");
	}

	/** Numbers fade with the distance from the eyes of the player, also when the picture is taken from somewhere else. */
	@WrapOperation(method = "submit", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;distanceTo(Lnet/minecraft/world/phys/Vec3;)D"))
	private static double yearwheel$fromPlayer(Vec3 label, Vec3 camera, Operation<Double> original) {
		var slice = FilmCamera.slice;

		if (slice != null) {
			// Too near to be drawn, or near enough to be drawn in full.
			return slice.test(label) ? 1 : 0;
		}

		var player = Minecraft.getInstance().player;
		return original.call(label, FilmCamera.view == null || player == null ? camera : player.getEyePosition());
	}

	/** The film is watched small and from farther away: its numbers are larger. */
	@WrapOperation(method = "submit", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;scale(FFF)V"))
	private static void yearwheel$large(PoseStack pose, float x, float y, float z, Operation<Void> original) {
		float size = FilmCamera.view == null ? 1 : 1.9F;
		original.call(pose, x * size, y * size, z * size);
	}
}
