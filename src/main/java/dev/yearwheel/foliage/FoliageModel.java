package dev.yearwheel.foliage;

import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.config.YearwheelConfig;
import java.util.List;

/**
 * The yearly cycle of leaves and grass as pure functions. Leaves follow the calendar, only earlier or later depending on
 * how cold the place is; grass follows the average temperature of the place.
 */
public final class FoliageModel {
	private static final double MIDSUMMER = 1.5;
	private static final double MIDWINTER = 3.5;
	private static final double FADE = 0.4;

	private FoliageModel() {
	}

	/** What foliage needs to know about a place; blends between biomes. */
	public record Place(double base, double seasonality) {
	}

	/** Average temperature of the day at a height, without weather. */
	public static double meanTemperature(double seasonOffset, Place place, int y, YearwheelConfig.Climate climate) {
		return place.base() + seasonOffset * place.seasonality() - cooling(y, climate);
	}

	/**
	 * Moment of the year as seen by a tree. Cold places turn yellow earlier and green later, so mountains start autumn
	 * at the top and spring at the bottom. Every tree also gets its own small shift from {@code noise} (-1 to 1).
	 */
	public static double treePosition(double seasonPosition, Place place, int y, double noise, YearwheelConfig config) {
		YearwheelConfig.Visuals visuals = config.visuals;
		double colder = visuals.referenceBase - place.base() + cooling(y, config.climate);
		double shift = clamp(colder * visuals.seasonShiftPerDegree, -visuals.maxSeasonShift, visuals.maxSeasonShift) + noise * visuals.treeShift;
		boolean falling = seasonPosition > MIDSUMMER && seasonPosition < MIDWINTER;
		double sinceSummer = wrap(seasonPosition - MIDSUMMER);
		double distance = Math.min(Math.min(sinceSummer, 4 - sinceSummer), Math.abs(wrap(seasonPosition - MIDWINTER + 2) - 2));
		// No shift in the middle of summer and winter, otherwise the year would jump where the direction flips.
		double weight = Math.min(1, distance / FADE);
		return wrap(seasonPosition + (falling ? shift : -shift) * weight);
	}

	/** Whether a place has a real autumn: 0 in hot and evenly warm biomes, where trees stay green and no mist rises, 1 elsewhere. */
	public static double leafCycle(Place place, YearwheelConfig.Visuals visuals) {
		return clamp((place.seasonality() - 0.2) / 0.3, 0, 1) * ClimateModel.interpolate(visuals.autumnByBase, place.base());
	}

	/** Share of leaves that are gone. */
	public static double bareness(double treePosition, YearwheelConfig.Visuals visuals) {
		return ClimateModel.interpolate(visuals.bareness, treePosition);
	}

	/** Share of the ground under a tree that is covered by fallen leaves. */
	public static double litter(double treePosition, YearwheelConfig.Visuals visuals) {
		return ClimateModel.interpolate(visuals.leafLitter, treePosition);
	}

	/** How strongly leaves are falling, 0 to 1. */
	public static double leafFall(double treePosition, YearwheelConfig.Visuals visuals) {
		return ClimateModel.interpolate(visuals.leafFall, treePosition);
	}

	/** Color at a point of a curve, laid over {@code natural}. The colors wrap around when {@code period} is positive. */
	public static int color(List<YearwheelConfig.ColorPoint> points, double x, double period, int natural, double share) {
		YearwheelConfig.ColorPoint from = points.getFirst();
		YearwheelConfig.ColorPoint to = points.getLast();
		double t = 0;

		if (x < from.at || x >= to.at) {
			if (period > 0) {
				double gap = from.at + period - to.at;
				t = 1 - (x >= to.at ? x - to.at : x + period - to.at) / gap;
			} else {
				t = x < from.at ? 0 : 1;
			}
		} else {
			for (int i = 1; i < points.size(); i++) {
				to = points.get(i);

				if (x < to.at) {
					from = points.get(i - 1);
					t = (x - from.at) / (to.at - from.at);
					break;
				}
			}
		}

		int a = mix(natural, from.rgb(), from.strength * share);
		int b = mix(natural, to.rgb(), to.strength * share);
		return mix(a, b, t);
	}

	public static int mix(int from, int to, double share) {
		return 0xFF000000
			| channel(from, to, 16, share) << 16
			| channel(from, to, 8, share) << 8
			| channel(from, to, 0, share);
	}

	/** Smooth noise from -1 to 1 with hills about as wide as a tree crown. */
	public static double treeNoise(int x, int z) {
		double scale = 1 / 7.0;
		double fx = x * scale;
		double fz = z * scale;
		int cx = (int) Math.floor(fx);
		int cz = (int) Math.floor(fz);
		double tx = smooth(fx - cx);
		double tz = smooth(fz - cz);
		double north = hash(cx, 0, cz) * (1 - tx) + hash(cx + 1, 0, cz) * tx;
		double south = hash(cx, 0, cz + 1) * (1 - tx) + hash(cx + 1, 0, cz + 1) * tx;
		return (north * (1 - tz) + south * tz) * 2 - 1;
	}

	/** Evenly spread value in [0, 1) that belongs to a block. */
	public static double hash(int x, int y, int z) {
		long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
		h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
	}

	private static double cooling(int y, YearwheelConfig.Climate climate) {
		return climate.degreesPerBlockUp * Math.max(0, y - climate.seaLevelLimit);
	}

	private static int channel(int from, int to, int shift, double share) {
		int a = from >> shift & 255;
		int b = to >> shift & 255;
		return (int) Math.round(a + (b - a) * share);
	}

	private static double smooth(double t) {
		return t * t * (3 - 2 * t);
	}

	private static double wrap(double position) {
		return (position % 4 + 4) % 4;
	}

	private static double clamp(double value, double min, double max) {
		return Math.max(min, Math.min(max, value));
	}
}
