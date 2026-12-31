package dev.yearwheel.mixin;

import dev.yearwheel.body.Lining;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.DataSlot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** An anvil would use up the second item together with its lining. */
@Mixin(AnvilMenu.class)
abstract class AnvilMenuMixin {
	@Shadow
	@Final
	private DataSlot cost;

	@Inject(method = "createResult", at = @At("RETURN"))
	private void yearwheel$keepLining(CallbackInfo ci) {
		AnvilMenu menu = (AnvilMenu) (Object) this;

		if (menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem().has(Lining.COMPONENT)) {
			menu.getSlot(AnvilMenu.RESULT_SLOT).set(net.minecraft.world.item.ItemStack.EMPTY);
			this.cost.set(0);
		}
	}
}
