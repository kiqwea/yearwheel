package dev.yearwheel.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.yearwheel.foliage.DeciduousLeaves;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * With "see-through leaves" off the game, and Sodium after it, paints whole leaf blocks solid by their block alone, bare branches included.
 * For leaves that follow the seasons {@code LeavesModel} decides, it knows which of them are bare.
 */
@Mixin(ModelBlockRenderer.class)
abstract class ModelBlockRendererMixin {
	@ModifyReturnValue(method = "forceOpaque", at = @At("RETURN"))
	private static boolean yearwheel$leaveToModel(boolean opaque, boolean cutoutLeaves, BlockState state) {
		return opaque && !DeciduousLeaves.follows(state);
	}
}
