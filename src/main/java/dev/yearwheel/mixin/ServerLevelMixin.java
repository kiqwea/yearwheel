package dev.yearwheel.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.SeasonService;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.NatureService;
import dev.yearwheel.weather.Drought;
import dev.yearwheel.weather.WeatherSchedule;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.level.saveddata.WeatherData;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
abstract class ServerLevelMixin {
	@Shadow
	@Final
	public static IntProvider RAIN_DELAY;
	@Shadow
	@Final
	public static IntProvider RAIN_DURATION;

	/** Longer than any dry spell: the next rain sets the thunder timer anew before this runs out. */
	@Unique
	private static final int CALM = 24000 * 30;

	/** Set when a rain has just been given its length: the storm is decided with it. */
	@Unique
	private boolean yearwheel$newRain;

	@Inject(method = "tickPrecipitation", at = @At("HEAD"), cancellable = true)
	private void yearwheel$precipitate(BlockPos pos, CallbackInfo info) {
		ServerLevel level = (ServerLevel) (Object) this;

		if (NatureService.active(level) && Yearwheel.config().weather.enabled) {
			NatureService.precipitate(level, pos);
			info.cancel();
		}
	}

	@WrapOperation(method = "advanceWeatherCycle", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/util/valueproviders/IntProvider;sample(Lnet/minecraft/util/RandomSource;)I"))
	private int yearwheel$seasonalWeather(IntProvider provider, RandomSource random, Operation<Integer> original) {
		YearwheelConfig config = Yearwheel.config();
		ServerLevel level = (ServerLevel) (Object) this;

		if (config.weather.enabled && (provider == RAIN_DELAY || provider == RAIN_DURATION)) {
			long ticks = SeasonService.ticks(level.getServer());

			int drought = Drought.left(ticks, SeasonService.windSalt(level.getServer()), config);

			if (provider == RAIN_DELAY) {
				return drought + WeatherSchedule.dryTicks(ticks, config, random);
			}

			// A rain that was due before the drought began: a few drops, and it is over.
			if (drought > 0) {
				return 1;
			}

			this.yearwheel$newRain = true;
			return WeatherSchedule.rainTicks(ticks, config, random);
		}

		return original.call(provider, random);
	}

	@Inject(method = "advanceWeatherCycle", at = @At("TAIL"))
	private void yearwheel$storm(CallbackInfo info) {
		if (!this.yearwheel$newRain) {
			return;
		}

		this.yearwheel$newRain = false;
		ServerLevel level = (ServerLevel) (Object) this;
		WeatherData weather = level.getWeatherData();
		boolean storm = WeatherSchedule.storm(SeasonService.ticks(level.getServer()), level.getOverworldClockTime(), Yearwheel.config(), level.getRandom());
		weather.setThundering(storm);
		// The thunder timer flips the state when it runs out: a storm ends with its rain, a calm rain must never start one.
		weather.setThunderTime(weather.getRainTime() + (storm ? 1 : CALM));
	}
}
