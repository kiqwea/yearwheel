package dev.yearwheel.climate;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.config.YearwheelConfig;
import java.util.List;

/** The background temperature of section 4.2 as pure functions: no world, only numbers and the config. */
public final class ClimateModel {
	private ClimateModel() {
	}

	/** What the climate needs to know about a biome. {@code fixed} is null for biomes that follow the year. */
	public record Profile(double base, double seasonality, double dailyAmplitude, Double fixed) {
	}

	/**
	 * @param seasonPosition see {@link CalendarMath#seasonPosition}
	 * @param dayTime        day clock ticks
	 * @param rain           strength of rain or snowfall at this place, 0 to 1
	 * @param storm          strength of the thunderstorm, 0 to 1; in freezing air it is a blizzard
	 * @param depth          natural blocks between the point and the sky
	 */
	public record Point(double seasonPosition, long dayTime, int y, double rain, double storm, int depth) {
	}

	/**
	 * The summands of the result; {@code underground} is what the depth correction added on top of them, and
	 * {@code feltWeather} what is left of the weather after it.
	 */
	public record Temperature(double base, double season, double daily, double height, double weather, double underground, double feltWeather, double total) {
		static Temperature constant(double value) {
			return new Temperature(value, 0, 0, 0, 0, 0, 0, value);
		}
	}

	public static Profile profile(double vanillaTemperature, YearwheelConfig.Climate climate, List<YearwheelConfig.BiomeOverride> overrides) {
		double base = interpolate(climate.biomeBase, vanillaTemperature);
		double seasonality = climate.defaultSeasonality;
		double amplitude = climate.defaultDailyAmplitude;
		Double fixed = null;

		for (YearwheelConfig.BiomeOverride override : overrides) {
			base = override.base != null ? override.base : base;
			seasonality = override.seasonality != null ? override.seasonality : seasonality;
			amplitude = override.dailyAmplitude != null ? override.dailyAmplitude : amplitude;
			fixed = override.fixed != null ? override.fixed : fixed;
		}

		return new Profile(base, seasonality, amplitude, fixed);
	}

	public static Temperature temperature(Profile profile, Point point, YearwheelConfig.Climate climate) {
		return temperature(profile, point, 0, climate);
	}

	/** @param drought degrees on top of the season */
	public static Temperature temperature(Profile profile, Point point, double drought, YearwheelConfig.Climate climate) {
		if (profile.fixed() != null) {
			return Temperature.constant(profile.fixed());
		}

		double season = (seasonOffset(point.seasonPosition(), climate) + drought) * profile.seasonality();
		double daily = profile.dailyAmplitude() * dayWave(point.dayTime(), climate);
		double height = -climate.degreesPerBlockUp * Math.max(0, point.y() - climate.seaLevelLimit);
		double dry = profile.base() + season + daily + height;

		double storm = dry < 0 ? point.storm() : 0;
		double weather = point.rain() * ((1 - storm) * climate.rain + storm * climate.blizzard);
		double open = dry + weather;

		double buried = clamp((double) (point.depth() - climate.undergroundFadeStart) / (climate.undergroundFadeEnd - climate.undergroundFadeStart));
		double total = open + (caveTemperature(point.y(), climate) - open) * buried;
		return new Temperature(profile.base(), season, daily, height, weather, total - open, weather * (1 - buried), total);
	}

	public static double seasonOffset(double seasonPosition, YearwheelConfig.Climate climate) {
		List<double[]> points = climate.seasonOffset;
		double position = ((seasonPosition % 4) + 4) % 4;
		double[] previous = points.getLast();
		double previousX = previous[0] - 4;

		for (double[] point : points) {
			if (position <= point[0]) {
				return lerp(previous[1], point[1], (position - previousX) / (point[0] - previousX));
			}

			previous = point;
			previousX = point[0];
		}

		double[] first = points.getFirst();
		return lerp(previous[1], first[1], (position - previousX) / (first[0] + 4 - previousX));
	}

	/** +1 at the warmest tick, -1 at the coldest, smooth in between even though the two halves differ in length. */
	public static double dayWave(long dayTime, YearwheelConfig.Climate climate) {
		int sinceColdest = (int) Math.floorMod(dayTime - climate.coldestTick, (long) CalendarMath.DAY_TICKS);
		int rise = Math.floorMod(climate.warmestTick - climate.coldestTick, CalendarMath.DAY_TICKS);
		double phase = sinceColdest <= rise
			? (double) sinceColdest / rise
			: 1 - (double) (sinceColdest - rise) / (CalendarMath.DAY_TICKS - rise);
		return -Math.cos(Math.PI * phase);
	}

	private static double caveTemperature(int y, YearwheelConfig.Climate climate) {
		double deep = clamp((double) (climate.deepStartY - y) / (climate.deepStartY - climate.deepEndY));
		return lerp(climate.caveTemperature, climate.deepTemperature, deep);
	}

	/** Linear between the points, flat outside of them. */
	public static double interpolate(List<double[]> points, double x) {
		double[] previous = points.getFirst();

		if (x <= previous[0]) {
			return previous[1];
		}

		for (double[] point : points) {
			if (x <= point[0]) {
				return lerp(previous[1], point[1], (x - previous[0]) / (point[0] - previous[0]));
			}

			previous = point;
		}

		return previous[1];
	}

	private static double lerp(double from, double to, double share) {
		return from + (to - from) * share;
	}

	private static double clamp(double value) {
		return Math.max(0, Math.min(1, value));
	}
}
