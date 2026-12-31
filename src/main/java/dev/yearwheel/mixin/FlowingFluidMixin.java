package dev.yearwheel.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.yearwheel.nature.Waters;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.WaterFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A pond that is drying does not fill itself up from what is left of it. */
@Mixin(FlowingFluid.class)
abstract class FlowingFluidMixin {
	@WrapOperation(method = "getNewLiquid", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/material/FlowingFluid;canConvertToSource(Lnet/minecraft/server/level/ServerLevel;)Z"))
	private boolean yearwheel$notWhileDrying(FlowingFluid fluid, ServerLevel level, Operation<Boolean> original, @Local(argsOnly = true) BlockPos pos) {
		return original.call(fluid, level) && !(fluid instanceof WaterFluid && Waters.staysLow(level, pos));
	}
}
