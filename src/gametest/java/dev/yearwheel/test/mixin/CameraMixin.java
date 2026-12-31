package dev.yearwheel.test.mixin;

import dev.yearwheel.test.FilmCamera;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Puts the camera where the film wants it; the player is drawn as in third person. */
@Mixin(Camera.class)
abstract class CameraMixin {
	@Shadow
	private boolean detached;

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Inject(method = "alignWithEntity", at = @At("RETURN"))
	private void yearwheel$film(CallbackInfo info) {
		FilmCamera.View view = FilmCamera.view;

		if (view != null) {
			this.setPosition(view.eye().x, view.eye().y, view.eye().z);
			this.setRotation(view.yaw(), view.pitch());
			this.detached = true;
		}
	}
}
