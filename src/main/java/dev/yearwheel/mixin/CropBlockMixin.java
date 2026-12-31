package dev.yearwheel.mixin;

import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ripe crops need random ticks too: the first frost takes what was not harvested. */
@Mixin(CropBlock.class)
abstract class CropBlockMixin {
	@Inject(method = "isRandomlyTicking", at = @At("HEAD"), cancellable = true)
	private void yearwheel$ripeCanFreeze(BlockState state, CallbackInfoReturnable<Boolean> info) {
		info.setReturnValue(true);
	}
}
