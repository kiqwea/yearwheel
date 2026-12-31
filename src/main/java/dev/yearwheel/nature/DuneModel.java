package dev.yearwheel.nature;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.WindModel;
import dev.yearwheel.weather.WindModel.Wind;

/**
 * How high a dune stands in a column, as a pure function of the place and the date. Dunes lie across the prevailing wind
 * of the world, rise gently on the side it comes from, fall off behind the crest, and creep along with it. A chunk that
 * was away finds them where they have got to in the meantime.
 */
public final class DuneModel {
	private static final int PATCH = 5001;
	private static final int BEND = 5002;

	private DuneModel() {
	}

	/** Layers of sand on open and even ground. */
	public static int layers(int x, int z, long ticks, int salt, YearwheelConfig config) {
		YearwheelConfig.Sand sand = config.sand;
		Wind wind = Wind.from(config.wind.from >= 0 ? config.wind.from : WindModel.prevailing(salt), 1);
		double along = x * wind.x() + z * wind.z() - (double) ticks / CalendarMath.DAY_TICKS * sand.duneBlocksPerDay;
		double across = z * wind.x() - x * wind.z();
		double patch = SnowDrifts.noise(along / (sand.duneLength * 2), across / (sand.duneLength * 1.3), PATCH + salt);
		double height = Math.clamp((patch - sand.duneFrom) / (sand.duneFull - sand.duneFrom), 0, 1);

		if (height <= 0) {
			return 0;
		}

		double bend = SnowDrifts.noise(across / sand.duneLength, along / (sand.duneLength * 4), BEND + salt) * sand.duneLength * 0.4;
		double place = (along + bend) / sand.duneLength;
		place -= Math.floor(place);
		double profile = place < sand.duneCrest ? SnowDrifts.smooth(place / sand.duneCrest) : 1 - SnowDrifts.smooth((place - sand.duneCrest) / (1 - sand.duneCrest));
		return (int) Math.round(sand.duneLayers * height * profile);
	}
}
