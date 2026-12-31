package dev.yearwheel.weather;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.config.YearwheelConfig;
import net.minecraft.util.RandomSource;

/** How long dry spells and rains last in each season, and whether a rain is a storm. */
public final class WeatherSchedule {
	private WeatherSchedule() {
	}

	public static YearwheelConfig.SeasonWeather of(long calendarTicks, YearwheelConfig config) {
		return switch (CalendarMath.season(calendarTicks, config.calendar)) {
			case SPRING -> config.weather.spring;
			case SUMMER -> config.weather.summer;
			case AUTUMN -> config.weather.autumn;
			case WINTER -> config.weather.winter;
		};
	}

	public static int dryTicks(long calendarTicks, YearwheelConfig config, RandomSource random) {
		YearwheelConfig.SeasonWeather season = of(calendarTicks, config);
		return ticks(season.minDry, season.maxDry, random);
	}

	public static int rainTicks(long calendarTicks, YearwheelConfig config, RandomSource random) {
		YearwheelConfig.SeasonWeather season = of(calendarTicks, config);
		return ticks(season.minRain, season.maxRain, random);
	}

	public static boolean storm(long calendarTicks, long dayTime, YearwheelConfig config, RandomSource random) {
		double chance = of(calendarTicks, config).stormChance;
		long time = Math.floorMod(dayTime, (long) CalendarMath.DAY_TICKS);

		if (CalendarMath.season(calendarTicks, config.calendar) == Season.SUMMER) {
			boolean evening = time >= 6000 && time < 14000;
			chance = evening ? chance * config.weather.summerEveningStorm : chance / config.weather.summerEveningStorm;
		}

		return random.nextDouble() < chance;
	}

	private static int ticks(double minDays, double maxDays, RandomSource random) {
		return Math.max(1, (int) ((minDays + (maxDays - minDays) * random.nextDouble()) * CalendarMath.DAY_TICKS));
	}
}
