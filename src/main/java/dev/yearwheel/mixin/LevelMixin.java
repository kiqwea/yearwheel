package dev.yearwheel.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.yearwheel.weather.Precipitation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Level.class)
abstract class LevelMixin {
	@WrapOperation(method = "precipitationAt", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/level/biome/Biome;getPrecipitationAt(Lnet/minecraft/core/BlockPos;I)Lnet/minecraft/world/level/biome/Biome$Precipitation;"))
	private Biome.Precipitation yearwheel$byTemperature(Biome biome, BlockPos pos, int seaLevel, Operation<Biome.Precipitation> original) {
		Biome.Precipitation seasonal = Precipitation.at((Level) (Object) this, pos);
		return seasonal != null ? seasonal : original.call(biome, pos, seaLevel);
	}
}
