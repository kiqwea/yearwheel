package dev.yearwheel.test.mixin;

import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.CatchUp;
import dev.yearwheel.test.CatchUpHook;
import dev.yearwheel.weather.FallHistory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = CatchUp.class, remap = false)
abstract class CatchUpMixin {
	@Inject(method = "run", at = @At("HEAD"))
	private static void yearwheel$during(ServerLevel level, LevelChunk chunk, long ticks, long lastSeen, FallHistory history, YearwheelConfig config, CallbackInfo info) {
		if (CatchUpHook.during != null) {
			CatchUpHook.during.accept(chunk);
		}
	}
}
