package dev.yearwheel.mixin;

import dev.yearwheel.body.Lining;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The lining of armor that breaks goes back to its owner. */
@Mixin(ItemStack.class)
abstract class ItemStackMixin {
	@Inject(method = "applyDamage", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"))
	private void yearwheel$returnLining(int newDamage, @Nullable ServerPlayer player, Consumer<ItemStack> onBreak, CallbackInfo ci) {
		ItemStackTemplate inside = ((ItemStack) (Object) this).get(Lining.COMPONENT);

		if (inside != null && player != null && ((ItemStack) (Object) this).getCount() == 1) {
			// Taken off first, so it cannot be handed out twice whatever happens with the broken stack.
			((ItemStack) (Object) this).remove(Lining.COMPONENT);
			player.getInventory().placeItemBackInInventory(inside.create(), Prediction.SERVER_ONLY);
		}
	}
}
