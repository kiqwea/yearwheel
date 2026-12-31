package dev.yearwheel.mixin;

import dev.yearwheel.body.Lining;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Grinding two pieces into one keeps only the lining of the first. */
@Mixin(GrindstoneMenu.class)
abstract class GrindstoneMenuMixin {
	@Inject(method = "computeResult", at = @At("HEAD"), cancellable = true)
	private void yearwheel$keepLining(ItemStack input, ItemStack additional, CallbackInfoReturnable<ItemStack> cir) {
		if (!input.isEmpty() && additional.has(Lining.COMPONENT)) {
			cir.setReturnValue(ItemStack.EMPTY);
		}
	}
}
