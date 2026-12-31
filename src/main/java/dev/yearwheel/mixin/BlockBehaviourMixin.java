package dev.yearwheel.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.yearwheel.nature.SeasonIce;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Packed and blue ice get random ticks, so that they can melt. The game asks once for every state and remembers. */
@Mixin(BlockBehaviour.class)
abstract class BlockBehaviourMixin {
	@ModifyReturnValue(method = "isRandomlyTicking", at = @At("RETURN"))
	private boolean yearwheel$iceMelts(boolean original, BlockState state) {
		return original || SeasonIce.lasts(state);
	}
}
