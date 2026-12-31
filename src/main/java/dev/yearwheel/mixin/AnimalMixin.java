package dev.yearwheel.mixin;

import dev.yearwheel.mobs.AnimalService;
import dev.yearwheel.mobs.Animals;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Animal.class)
abstract class AnimalMixin {
	@Inject(method = "canFallInLove", at = @At("HEAD"), cancellable = true)
	private void yearwheel$noLoveInTheCold(CallbackInfoReturnable<Boolean> result) {
		if (Animals.cold((Animal) (Object) this)) {
			result.setReturnValue(false);
		}
	}

	@Inject(method = "setInLove", at = @At("TAIL"))
	private void yearwheel$fedByAPlayer(Player player, CallbackInfo info) {
		if (player != null) {
			AnimalService.tame((Animal) (Object) this);
		}
	}

	/** An autumn meal counts even when the animal cannot breed just then. */
	@Inject(method = "mobInteract", at = @At("HEAD"), cancellable = true)
	private void yearwheel$fatten(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> result) {
		Animal animal = (Animal) (Object) this;
		ItemStack stack = player.getItemInHand(hand);

		if (animal.level() instanceof ServerLevel && animal.isFood(stack) && AnimalService.fatten(animal, player)
			&& !(animal.getAge() == 0 && animal.canFallInLove())) {
			stack.consume(1, player);
			result.setReturnValue(InteractionResult.SUCCESS_SERVER);
		}
	}

	@Inject(method = "finalizeSpawnChildFromBreeding", at = @At("TAIL"))
	private void yearwheel$springLitter(ServerLevel level, Animal partner, AgeableMob offspring, CallbackInfo info) {
		AnimalService.afterBreeding(level, (Animal) (Object) this, partner, offspring);
	}
}
