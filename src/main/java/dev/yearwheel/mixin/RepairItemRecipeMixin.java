package dev.yearwheel.mixin;

import dev.yearwheel.body.Lining;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Repairing in the crafting grid makes a new item, the linings would be gone. */
@Mixin(RepairItemRecipe.class)
abstract class RepairItemRecipeMixin {
	@Inject(method = "canCombine", at = @At("HEAD"), cancellable = true)
	private static void yearwheel$keepLining(ItemStack first, ItemStack second, CallbackInfoReturnable<Boolean> cir) {
		if (first.has(Lining.COMPONENT) || second.has(Lining.COMPONENT)) {
			cir.setReturnValue(false);
		}
	}
}
