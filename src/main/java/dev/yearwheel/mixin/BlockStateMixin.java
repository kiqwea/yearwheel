package dev.yearwheel.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.yearwheel.SidedSeason;
import dev.yearwheel.nature.Growth;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.nature.SeasonIce;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/** One place for the random ticks of all crops, saplings and fields, of this mod's and of others. */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class BlockStateMixin {
	@WrapMethod(method = "randomTick")
	private void yearwheel$growByTemperature(ServerLevel level, BlockPos pos, RandomSource random, Operation<Void> original) {
		BlockState state = level.getBlockState(pos);

		// Vanilla has no random tick for these at all, see BlockBehaviourMixin.
		if (SeasonIce.lasts(state)) {
			if (NatureService.active(level)) {
				SeasonIce.tick(level, pos, 0, SidedSeason.ticks(level), random, SidedSeason.config(level));
			}

			return;
		}

		int runs = Growth.runs(level, pos, state, random);

		if (runs > 0) {
			original.call(level, pos, random);
		}

		// The first run has changed the block: the second one has to start from what is there now.
		BlockState next = runs > 1 ? level.getBlockState(pos) : null;

		if (next != null && next.getBlock() == state.getBlock() && next.isRandomlyTicking()) {
			((BlockBehaviourAccessor) next.getBlock()).yearwheel$randomTick(next, level, pos, random);
		}
	}
}
