package dev.yearwheel.mobs;

import dev.yearwheel.config.YearwheelConfig;

/** What cold and heat do to an animal over some time, without a world. */
public final class FrostRules {
	/**
	 * @param exposure ticks spent beyond the threshold in one go
	 * @param lost     health the cold has taken and warmth can give back
	 */
	public record Step(int exposure, double damage, double heal, double lost) {
	}

	private FrostRules() {
	}

	/** @param coldBelow the threshold of this animal */
	public static boolean suffering(double temperature, double coldBelow, double hotAbove) {
		return temperature < coldBelow || temperature > hotAbove;
	}

	public static Step step(int exposure, double lost, double temperature, double coldBelow, double hotAbove, int ticks, double maxHealth,
		YearwheelConfig.Mobs config) {
		if (suffering(temperature, coldBelow, hotAbove)) {
			int next = exposure + ticks;
			int grace = (int) Math.round(config.graceSeconds * 20);
			int interval = (int) Math.round(config.hurtSeconds * 20);
			int hurts = losses(next, grace, interval) - losses(exposure, grace, interval);
			double damage = hurts * config.hurtShare * maxHealth;
			return new Step(next, damage, 0, lost + damage);
		}

		double heal = temperature > config.healAbove ? Math.min(lost, config.healPerMinute * maxHealth * ticks / 1200) : 0;
		return new Step(0, 0, heal, lost - heal);
	}

	/** How often an exposure of this length has hurt: first after the grace and one interval. */
	private static int losses(int exposure, int grace, int interval) {
		return Math.max(0, (exposure - grace) / interval);
	}
}
