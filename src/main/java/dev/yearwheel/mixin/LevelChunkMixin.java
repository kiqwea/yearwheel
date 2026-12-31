package dev.yearwheel.mixin;

import dev.yearwheel.nature.NatureService;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** One place for everybody who has to know that a block changes. */
@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
	@Shadow
	public abstract Level getLevel();

	@Inject(method = "setBlockState", at = @At("HEAD"))
	private void yearwheel$forgetReplaced(BlockPos pos, BlockState state, int flags, CallbackInfoReturnable<BlockState> info) {
		if (this.getLevel() instanceof ServerLevel level) {
			NatureService.beforeChange(level, (LevelChunk) (Object) this, pos, state);
		}
	}
}
