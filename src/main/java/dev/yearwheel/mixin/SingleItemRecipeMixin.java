package dev.yearwheel.mixin;

import dev.yearwheel.body.Lining;
import net.minecraft.world.item.crafting.SingleItemRecipe;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A furnace would melt lined armor into a nugget, lining and all. */
@Mixin(SingleItemRecipe.class)
abstract class SingleItemRecipeMixin {
	@Inject(method = "matches", at = @At("HEAD"), cancellable = true)
	private void yearwheel$keepLining(SingleRecipeInput input, Level level, CallbackInfoReturnable<Boolean> cir) {
		if (input.item().has(Lining.COMPONENT)) {
			cir.setReturnValue(false);
		}
	}
}
