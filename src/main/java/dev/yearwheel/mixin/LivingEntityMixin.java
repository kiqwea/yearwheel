package dev.yearwheel.mixin;

import dev.yearwheel.body.Clothes;
import dev.yearwheel.body.Lining;
import dev.yearwheel.nature.SnowPaths;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class LivingEntityMixin {
	/** A lining protects from powder snow like leather that is worn. */
	@Inject(method = "isWearingFreezeImmuneWearables", at = @At("HEAD"), cancellable = true)
	private void yearwheel$lined(CallbackInfoReturnable<Boolean> cir) {
		if (Clothes.lined((LivingEntity) (Object) this)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "onChangedBlock", at = @At("TAIL"))
	private void yearwheel$treadSnow(ServerLevel level, BlockPos pos, CallbackInfo ci) {
		SnowPaths.step(level, (LivingEntity) (Object) this, pos);
	}

	/** Players get it back from the breaking stack; anybody else drops it. */
	@Inject(method = "onEquippedItemBroken", at = @At("HEAD"))
	private void yearwheel$dropLining(ItemStack brokenItem, EquipmentSlot inSlot, CallbackInfo ci) {
		ItemStackTemplate inside = brokenItem.get(Lining.COMPONENT);
		LivingEntity self = (LivingEntity) (Object) this;

		if (inside != null && self.level() instanceof ServerLevel level && !(self instanceof net.minecraft.server.level.ServerPlayer)) {
			self.spawnAtLocation(level, inside.create());
		}
	}
}
