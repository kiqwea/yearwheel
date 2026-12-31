package dev.yearwheel.mixin;

import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PitcherCropBlock.class)
abstract class PitcherCropBlockMixin {
	@Inject(method = "isRandomlyTicking", at = @At("HEAD"), cancellable = true)
	private void yearwheel$ripeCanFreeze(BlockState state, CallbackInfoReturnable<Boolean> info) {
		info.setReturnValue(state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.LOWER);
	}
}
