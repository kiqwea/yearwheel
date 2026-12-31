package dev.yearwheel.mixin;

import dev.yearwheel.Yearwheel;
import dev.yearwheel.body.BodyService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Hunger goes faster in the heat. */
@Mixin(Player.class)
abstract class PlayerMixin {
	@ModifyVariable(method = "causeFoodExhaustion", at = @At("HEAD"), argsOnly = true)
	private float yearwheel$heatWearsOut(float amount) {
		return (Object) this instanceof ServerPlayer player && BodyService.overheated(player)
			? (float) (amount * Yearwheel.config().body.hotExhaustion) : amount;
	}
}
