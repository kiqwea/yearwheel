package dev.yearwheel.mixin;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.nature.SeasonIce;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(IceBlock.class)
abstract class IceBlockMixin {
	@Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
	private void yearwheel$season(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo info) {
		if (NatureService.active(level)) {
			SeasonIce.tick(level, pos, Temperatures.surface(level, pos.above()), SidedSeason.ticks(level), random, SidedSeason.config(level));
		}

		// Brittle ice never melted by light in vanilla, and a block the season has changed is done for this tick.
		if (state.is(Blocks.BRITTLE_ICE) || level.getBlockState(pos) != state) {
			info.cancel();
		}
	}
}
