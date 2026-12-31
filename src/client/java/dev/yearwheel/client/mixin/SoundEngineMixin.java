package dev.yearwheel.client.mixin;

import dev.yearwheel.client.season.SeasonalWeather;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Snow swallows the sounds of the world. */
@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
	@Inject(method = "calculateVolume(FLnet/minecraft/sounds/SoundSource;)F", at = @At("RETURN"), cancellable = true)
	private void yearwheel$muffle(float volume, SoundSource source, CallbackInfoReturnable<Float> info) {
		if (source == SoundSource.AMBIENT || source == SoundSource.NEUTRAL || source == SoundSource.BLOCKS) {
			info.setReturnValue(info.getReturnValueF() * SeasonalWeather.volume());
		}
	}
}
