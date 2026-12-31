package dev.yearwheel.weather;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.FoliageModel;

/**
 * Where the wind blows and how hard, as pure functions of the date: both sides work out the same wind without telling
 * each other, and so does a chunk that has to make up for a blizzard nobody saw. Every world has a direction its wind
 * mostly comes from, {@code salt} stands for the world.
 */
public final class WindModel {
	private static final int TURN = 71;
	private static final int GUST = 72;
	private static final int PREVAILING = 73;
	private static final int SEVERITY = 74;
	/** In how many days bad storms come and go. */
	private static final double SEVERITY_DAYS = 1.5;

	private WindModel() {
	}

	/**
	 * @param x        with {@code z} the way the wind blows, of length 1
	 * @param strength from 0 for still air to 1 for a storm
	 */
	public record Wind(double x, double z, double strength) {
		public static final Wind CALM = new Wind(-1, 0, 0);

		/** @param from compass degrees it comes from: 0 is north, 90 east */
		public static Wind from(double from, double strength) {
			double angle = Math.toRadians(from);
			return new Wind(-Math.sin(angle), Math.cos(angle), strength);
		}

		/** Compass degrees it comes from, 0 to 360. */
		public double from() {
			return (Math.toDegrees(Math.atan2(-this.x, this.z)) + 360) % 360;
		}

		public Wind withStrength(double strength) {
			return new Wind(this.x, this.z, Math.clamp(strength, 0, 1));
		}
	}

	/**
	 * How much of the push of the wind a boat gets, by its speed in blocks per tick. One that lies still stays where it is,
	 * so nobody drifts off while fishing.
	 */
	public static double onBoat(double speed) {
		return Math.min(1, speed / 0.15);
	}

	/**
	 * @param rain  strength of the rain or snowfall of the world, 0 to 1
	 * @param storm strength of its thunderstorm, 0 to 1
	 */
	public static Wind at(long ticks, int salt, double rain, double storm, YearwheelConfig config) {
		return config.wind.enabled ? Wind.from(from(ticks, salt, config.wind), strength(ticks, salt, rain, storm, config)) : Wind.CALM;
	}

	/** Swings around the prevailing direction and never jumps. */
	static double from(long ticks, int salt, YearwheelConfig.Wind config) {
		return config.from >= 0 ? config.from
			: prevailing(salt) + config.swing * (2 * noise(ticks, config.turnDays, salt, TURN) - 1);
	}

	/** Compass degrees the wind of a world comes from on average. */
	public static double prevailing(int salt) {
		return 360 * FoliageModel.hash(salt, PREVAILING, 0);
	}

	static double strength(long ticks, int salt, double rain, double storm, YearwheelConfig config) {
		double season = ClimateModel.interpolate(config.wind.bySeason, CalendarMath.seasonPosition(ticks, config.calendar));
		double strength = Math.min(1, season * (0.3 + 1.4 * noise(ticks, config.wind.gustDays, salt, GUST)) + rain * config.wind.rainAdds);
		return Math.clamp(strength + (1 - strength) * storm, 0, 1);
	}

	/** How bad a storm at this moment is, or would be: 0 for a usual one, 1 for the worst. */
	public static double severity(long ticks, int salt, YearwheelConfig.Weather config) {
		return config.severeStorms ? Math.clamp((noise(ticks, SEVERITY_DAYS, salt, SEVERITY) - config.severeFrom) / (config.severeFull - config.severeFrom), 0, 1) : 0;
	}

	/** Smooth noise over time from 0 to 1. */
	private static double noise(long ticks, double days, int salt, int kind) {
		double at = ticks / (days * CalendarMath.DAY_TICKS);
		int cell = (int) Math.floor(at);
		double share = at - cell;
		share = share * share * (3 - 2 * share);
		return FoliageModel.hash(cell, kind, salt) * (1 - share) + FoliageModel.hash(cell + 1, kind, salt) * share;
	}
}
