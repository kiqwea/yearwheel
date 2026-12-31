package dev.yearwheel.mixin;

import dev.yearwheel.nature.SeasonIce;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BrittleIceBlock;
import net.minecraft.world.level.block.CrackingIceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BrittleIceBlock.class)
abstract class BrittleIceBlockMixin extends CrackingIceBlock {
	private BrittleIceBlockMixin(Properties properties) {
		super(properties);
	}

	/** Vanilla gives it none; seasonal thin ice has to thicken and thaw. */
	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		return true;
	}

	@Inject(method = "melt", at = @At("HEAD"), cancellable = true)
	private void yearwheel$backToWater(BlockState state, Level level, BlockPos pos, CallbackInfo info) {
		if (level instanceof ServerLevel server && SeasonIce.breakThin(server, pos, state)) {
			info.cancel();
		}
	}
}
