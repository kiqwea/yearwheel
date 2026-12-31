package dev.yearwheel.weather;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.FoliageModel;
import net.minecraft.world.level.Level;

/** One summer in a few brings no rain and is hotter than the others. The year and the world decide it, both sides know. */
public final class Drought {
	private static final int SALT = 81;
	/** Seasons from the start of spring: it sets in, is at its height, and ends with the first days of autumn. */
	private static final double BEGINS = 1;
	private static final double FULL = 1.25;
	private static final double FADES = 1.9;
	private static final double ENDS = 2.1;

	private Drought() {
	}

	public static boolean inYear(long year, int salt, YearwheelConfig.Weather config) {
		return FoliageModel.hash((int) year, SALT, salt) < config.droughtChance;
	}

	/** Strength at a moment, 0 to 1. */
	public static double at(long ticks, int salt, YearwheelConfig config) {
		if (config.weather.droughtChance <= 0 || ticks < 0) {
			return 0;
		}

		double position = CalendarMath.seasonPosition(ticks, config.calendar);

		if (position <= BEGINS || position >= ENDS || !inYear(CalendarMath.year(ticks, config.calendar), salt, config.weather)) {
			return 0;
		}

		return Math.min(1, Math.min((position - BEGINS) / (FULL - BEGINS), (ENDS - position) / (ENDS - FADES)));
	}

	public static double at(Level level) {
		return at(SidedSeason.ticks(level), SidedSeason.windSalt(level), SidedSeason.config(level));
	}

	/** Ticks until a drought of this summer is over, 0 without one. */
	public static int left(long ticks, int salt, YearwheelConfig config) {
		if (at(ticks, salt, config) <= 0) {
			return 0;
		}

		return (int) ((ENDS - CalendarMath.seasonPosition(ticks, config.calendar)) * config.calendar.seasonLengthDays * CalendarMath.DAY_TICKS);
	}
}
