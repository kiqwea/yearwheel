package dev.yearwheel.mixin;

import dev.yearwheel.nature.DroughtFire;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FireBlock.class)
abstract class FireBlockMixin {
	@Inject(method = "tick", at = @At("HEAD"))
	private void yearwheel$driveByWind(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo info) {
		DroughtFire.drive(level, pos, random);
	}
}
