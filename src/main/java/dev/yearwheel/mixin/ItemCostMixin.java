package dev.yearwheel.mixin;

import dev.yearwheel.body.Lining;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A villager who takes armor as payment does not take a lined piece. */
@Mixin(ItemCost.class)
abstract class ItemCostMixin {
	@Inject(method = "test", at = @At("HEAD"), cancellable = true)
	private void yearwheel$keepLining(ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
		if (stack.has(Lining.COMPONENT)) {
			cir.setReturnValue(false);
		}
	}
}
