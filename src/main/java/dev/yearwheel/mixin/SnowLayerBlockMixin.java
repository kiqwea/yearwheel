package dev.yearwheel.mixin;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.nature.LooseSnow;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.nature.RoofSnow;
import dev.yearwheel.nature.SeasonSnow;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Runs after vanilla's own rule about strong block light. */
@Mixin(SnowLayerBlock.class)
abstract class SnowLayerBlockMixin {
	@Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
	private void yearwheel$sink(BlockState state, BlockGetter getter, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> info) {
		if (getter instanceof Level level && context instanceof EntityCollisionContext entity && entity.getEntity() instanceof Player player) {
			VoxelShape shape = LooseSnow.shape(level, pos, state, player);

			if (shape != null) {
				info.setReturnValue(shape);
			}
		}
	}

	@Inject(method = "randomTick", at = @At("TAIL"))
	private void yearwheel$thaw(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo info) {
		if (NatureService.active(level)) {
			SeasonSnow.melt(level, pos, Temperatures.underSnow(level, pos), random, SidedSeason.config(level));
			RoofSnow.look(level, pos, random);
		}
	}
}
