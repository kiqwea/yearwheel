package dev.yearwheel.client.mixin;

import dev.yearwheel.client.body.LiningLook;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Fur over the icon of lined armor, everywhere the item is drawn: slots, hands, frames, the ground. */
@Mixin(ItemModelResolver.class)
abstract class ItemModelResolverMixin {
	@Inject(method = "appendItemLayers", at = @At("TAIL"))
	private void yearwheel$lining(ItemStackRenderState output, ItemStack item, ItemDisplayContext context, @Nullable Level level,
		@Nullable ItemOwner owner, int seed, CallbackInfo ci) {
		ItemStack fur = LiningLook.icon(item);

		if (fur != null) {
			((ItemModelResolver) (Object) this).appendItemLayers(output, fur, context, level, owner, seed);
		}
	}
}
