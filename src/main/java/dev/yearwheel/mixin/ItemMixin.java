package dev.yearwheel.mixin;

import dev.yearwheel.body.Lining;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Right clicks on armor put a lining in and take it out. */
@Mixin(Item.class)
abstract class ItemMixin {
	@Inject(method = "overrideOtherStackedOnMe", at = @At("HEAD"), cancellable = true)
	private void yearwheel$lining(ItemStack self, ItemStack other, Slot slot, ClickAction clickAction, Player player, SlotAccess carriedItem,
		CallbackInfoReturnable<Boolean> cir) {
		if (Lining.click(self, other, slot, clickAction, player, carriedItem)) {
			cir.setReturnValue(true);
		}
	}
}
