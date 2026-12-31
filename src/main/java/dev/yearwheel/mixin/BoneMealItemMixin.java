package dev.yearwheel.mixin;

import dev.yearwheel.nature.Growth;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BoneMealItem.class)
abstract class BoneMealItemMixin {
	@Inject(method = "growCrop", at = @At("HEAD"), cancellable = true)
	private static void yearwheel$tooCold(ItemStack stack, Level level, BlockPos pos, CallbackInfoReturnable<Boolean> info) {
		if (!Growth.boneMealWorks(level, pos, level.getBlockState(pos))) {
			info.setReturnValue(false);
		}
	}
}
