package dev.yearwheel.mixin;

import dev.yearwheel.body.Lining;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.BrewingRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A turtle helmet is also a reagent; a lined one is not used up. */
@Mixin(BrewingRecipe.class)
abstract class BrewingRecipeMixin {
	@Inject(method = "matches(Lnet/minecraft/world/item/crafting/BrewingInput;)Z", at = @At("HEAD"), cancellable = true)
	private void yearwheel$keepLining(BrewingInput input, CallbackInfoReturnable<Boolean> cir) {
		if (input.reagent().has(Lining.COMPONENT)) {
			cir.setReturnValue(false);
		}
	}
}
