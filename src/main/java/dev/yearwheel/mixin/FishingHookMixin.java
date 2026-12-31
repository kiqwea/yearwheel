package dev.yearwheel.mixin;

import dev.yearwheel.nature.Fishing;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FishingHook.class)
abstract class FishingHookMixin {
	@Shadow
	private int timeUntilLured;

	@Unique
	private int yearwheel$before;

	@Inject(method = "catchingFish", at = @At("HEAD"))
	private void yearwheel$remember(BlockPos pos, CallbackInfo info) {
		this.yearwheel$before = this.timeUntilLured;
	}

	/** A new wait for a bite has just been drawn: the season makes it longer or shorter. */
	@Inject(method = "catchingFish", at = @At("TAIL"))
	private void yearwheel$biteSpeed(BlockPos pos, CallbackInfo info) {
		FishingHook hook = (FishingHook) (Object) this;

		if (this.yearwheel$before <= 0 && this.timeUntilLured > 0 && hook.level() instanceof ServerLevel level) {
			this.timeUntilLured = Math.max(1, (int) (this.timeUntilLured / Fishing.biteSpeed(level, pos)));
		}
	}

	/** A hole in the ice of winter counts as open water, so treasure can come out of it. */
	@Inject(method = "calculateOpenWater", at = @At("HEAD"), cancellable = true)
	private void yearwheel$iceHole(BlockPos pos, CallbackInfoReturnable<Boolean> info) {
		FishingHook hook = (FishingHook) (Object) this;

		if (hook.level() instanceof ServerLevel level && Fishing.iceHole(level, pos)) {
			info.setReturnValue(true);
		}
	}
}
