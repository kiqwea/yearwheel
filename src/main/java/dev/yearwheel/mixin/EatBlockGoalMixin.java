package dev.yearwheel.mixin;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.nature.CatchUp;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.EatBlockGoal;
import net.minecraft.world.level.block.Blocks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Sheep find nothing under snow and on dry grass, so their wool does not grow back in winter. */
@Mixin(EatBlockGoal.class)
abstract class EatBlockGoalMixin {
	@Shadow
	@Final
	private Mob mob;

	@Inject(method = "canUse", at = @At("RETURN"), cancellable = true)
	private void yearwheel$noGrassInWinter(CallbackInfoReturnable<Boolean> result) {
		// Asked for every sheep all the time, and nearly always the game itself says no.
		if (result.getReturnValueZ() && Yearwheel.config().mobs.enabled && this.mob.level() instanceof ServerLevel level) {
			BlockPos pos = this.mob.blockPosition();

			if (level.getBlockState(pos).is(Blocks.SNOW) || level.getBlockState(pos.below()).is(Blocks.SNOW_BLOCK)
				|| CatchUp.mean(level, pos, SeasonService.ticks(level.getServer()), Yearwheel.config()) < Yearwheel.config().plants.grassDriesBelow) {
				result.setReturnValue(false);
			}
		}
	}
}
