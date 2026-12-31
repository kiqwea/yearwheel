package dev.yearwheel.nature;

import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.FoliageModel;

/**
 * How deep a blizzard can leave the snow in a column, as a pure function of the place and the year. Drifts lie in
 * patches with slopes, in other places every winter, so several blizzards of one winter do not cover the whole land.
 */
public final class SnowDrifts {
	/** The most two cells of snow hold. */
	public static final int DEEPEST = 16;

	private SnowDrifts() {
	}

	/** Layers of fresh snow away from drifts: some columns get one more. */
	public static int even(int x, int z, YearwheelConfig.Snow config) {
		return Math.max(config.maxGroundLayers, config.stormLayers + (FoliageModel.hash(x, 23, z) < 0.5 ? 1 : 0));
	}

	/** Layers where nothing keeps a drift from forming. */
	public static int deep(int x, int z, long year, YearwheelConfig.Snow config) {
		int even = even(x, z, config);
		double height = (noise(x / config.driftSize, z / config.driftSize, 2000 + (int) (year % 1000)) - config.driftFrom) / (config.driftFull - config.driftFrom);
		return height <= 0 ? even : Math.max(even, (int) Math.round(even + (config.driftLayers - even) * Math.min(1, height)));
	}

	/**
	 * Layers of snow or sand in front of an obstacle.
	 *
	 * @param rise  layers it is high
	 * @param over  layers the heap may be higher than that
	 * @param most  layers in front of a high one
	 * @param share of a full heap, for its width and the angle of the wind
	 * @param way   blocks to it, 1 for right beside it
	 * @param slope layers less with every block
	 */
	public static int heap(int rise, int over, int most, double share, int way, int slope) {
		return Math.max(0, (int) Math.round(Math.min(most, rise + over) * share) - slope * (way - 1));
	}

	/** Layers behind a wall that lets this share of the wind through. */
	public static int lee(int even, double reached, YearwheelConfig.Snow config) {
		return config.leeLayers >= even ? even : (int) Math.round(config.leeLayers + (even - config.leeLayers) * Math.clamp(reached, 0, 1));
	}

	/** Smooth noise from 0 to 1 with bumps of about 1. */
	static double noise(double atX, double atZ, int salt) {
		int cellX = (int) Math.floor(atX);
		int cellZ = (int) Math.floor(atZ);
		double shareX = smooth(atX - cellX);
		double shareZ = smooth(atZ - cellZ);
		double north = lerp(shareX, FoliageModel.hash(cellX, salt, cellZ), FoliageModel.hash(cellX + 1, salt, cellZ));
		double south = lerp(shareX, FoliageModel.hash(cellX, salt, cellZ + 1), FoliageModel.hash(cellX + 1, salt, cellZ + 1));
		return lerp(shareZ, north, south);
	}

	static double smooth(double share) {
		return share * share * (3 - 2 * share);
	}

	private static double lerp(double share, double from, double to) {
		return from + (to - from) * share;
	}
}
