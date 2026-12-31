package dev.yearwheel.nature;

import dev.yearwheel.config.YearwheelConfig;

/** How fast water dries, as pure formulas. Everything follows from the temperature at its surface. */
public final class WaterModel {
	private WaterModel() {
	}

	/**
	 * Share of a block of water that is lost in a minute, more than 0 only when more dries than damp ground and dew give
	 * back. Evaporation grows with the temperature ever faster. A puddle is shallow: the same heat dries it sooner.
	 *
	 * @param surface temperature of the air above with the sun and all sources of heat
	 * @param wind    strength of the wind at the water, 0 to 1
	 */
	public static double loss(double surface, double wind, boolean puddle, YearwheelConfig.Water config) {
		double evaporates = config.lossAt * Math.exp((surface - config.lossTemperature) / config.lossGrowsWithin) * (1 + config.windDries * wind);
		return Math.max(0, evaporates * (puddle ? config.puddleShallow : 1) - config.damp);
	}

	/**
	 * What a block at the surface of a body of water loses compared with one that is on its own: a big body holds
	 * together, and its edge goes first.
	 *
	 * @param blocks of water at the surface
	 * @param banks  sides of the block without water, 0 to 4
	 */
	public static double share(int blocks, int banks, YearwheelConfig.Water config) {
		return (0.25 + 0.75 * banks / 4) / (1 + (blocks - 1) / config.inertiaBlocks);
	}
}
