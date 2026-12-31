package dev.yearwheel.calendar;

import dev.yearwheel.config.YearwheelConfig;

/** Pure functions over calendar ticks: one day is {@value #DAY_TICKS} ticks, tick 0 is the start of spring of year 1. */
public final class CalendarMath {
	public static final int DAY_TICKS = 24000;

	private CalendarMath() {
	}

	public static long yearTicks(YearwheelConfig.Calendar calendar) {
		return 4L * calendar.seasonLengthDays * DAY_TICKS;
	}

	public static Season season(long ticks, YearwheelConfig.Calendar calendar) {
		return Season.values()[(int) (Math.floorMod(ticks / DAY_TICKS, 4L * calendar.seasonLengthDays) / calendar.seasonLengthDays)];
	}

	/** Day inside the season, starting at 1. */
	public static int day(long ticks, YearwheelConfig.Calendar calendar) {
		return (int) Math.floorMod(ticks / DAY_TICKS, (long) calendar.seasonLengthDays) + 1;
	}

	/** Year number, starting at 1. */
	public static long year(long ticks, YearwheelConfig.Calendar calendar) {
		return Math.floorDiv(ticks, yearTicks(calendar)) + 1;
	}

	/** Position in the year in seasons: 0 is the start of spring, 1.5 midsummer, 3.5 midwinter. */
	public static double seasonPosition(long ticks, YearwheelConfig.Calendar calendar) {
		return (double) Math.floorMod(ticks, yearTicks(calendar)) / ((long) calendar.seasonLengthDays * DAY_TICKS);
	}

	/** Calendar ticks of a day of the first year. */
	public static long ticksOf(Season season, int day, YearwheelConfig.Calendar calendar) {
		return ((long) season.ordinal() * calendar.seasonLengthDays + day - 1) * DAY_TICKS;
	}

	/** Real minutes of daylight: follows a sine over the year, longest at midsummer. */
	public static double dayMinutes(double seasonPosition, YearwheelConfig.DayLength length) {
		double mean = (length.midsummerDayMinutes + length.midwinterDayMinutes) / 2;
		double swing = (length.midsummerDayMinutes - length.midwinterDayMinutes) / 2;
		return mean + swing * Math.cos(2 * Math.PI * (seasonPosition - 1.5) / 4);
	}

	/**
	 * Speed of the day clock. Ticks 0 to 12000 of the clock are the light half, the rest is night; the whole day always
	 * takes 20 real minutes, so a half that should last m minutes runs at 10 / m.
	 */
	public static float clockRate(long calendarTicks, long clockTicks, YearwheelConfig config) {
		// Whole days, so the speed changes once a day and not every tick.
		long day = Math.floorDiv(calendarTicks, DAY_TICKS) * DAY_TICKS;
		double minutes = dayMinutes(seasonPosition(day, config.calendar), config.dayLength);
		boolean light = Math.floorMod(clockTicks, (long) DAY_TICKS) < DAY_TICKS / 2;
		return (float) (10 / (light ? minutes : 20 - minutes));
	}

	/**
	 * How far the calendar moves when the day clock goes from {@code before} to {@code now}. Jumps back and jumps of
	 * more than a day come from commands and do not move the season.
	 */
	public static long advance(long before, long now) {
		long delta = now - before;
		return delta > 0 && delta <= DAY_TICKS ? delta : 0;
	}
}
