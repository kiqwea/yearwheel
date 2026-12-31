package dev.yearwheel.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.yearwheel.SidedSeason;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.nature.Waters;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SpreadingSnowyBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Grass does not spread in the cold, and the deep snow of a winter does not turn it into dirt. */
@Mixin(SpreadingSnowyBlock.class)
abstract class SpreadingSnowyBlockMixin {
	@WrapOperation(method = "randomTick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/block/SpreadingSnowyBlock;canPropagate(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z"))
	private boolean yearwheel$notInTheCold(BlockState state, LevelReader level, BlockPos pos, Operation<Boolean> original) {
		if (level instanceof ServerLevel server && NatureService.active(server)
			&& Temperatures.at(server, pos.above()) < SidedSeason.config(server).plants.noSpreadBelow) {
			return false;
		}

		return original.call(state, level, pos);
	}

	/** Vanilla kills grass under two layers of snow and under water, which would spoil the world in a few winters and rains. */
	@WrapOperation(method = "randomTick", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/block/SpreadingSnowyBlock;canStayAlive(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;)Z"))
	private boolean yearwheel$aliveUnderSnow(BlockState state, LevelReader level, BlockPos pos, Operation<Boolean> original) {
		return level.getBlockState(pos.above()).is(Blocks.SNOW) || level instanceof ServerLevel server && Waters.isPuddle(server, pos.above()) || original.call(state, level, pos);
	}
}
