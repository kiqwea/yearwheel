package dev.yearwheel.body;

import dev.yearwheel.config.YearwheelConfig;

/** The formulas of section 6.1, without a world. A body is at 0 when comfortable, at -100 or 100 at the extremes. */
public final class BodyModel {
	private BodyModel() {
	}

	/** Where the body is heading in a felt temperature; beyond 100 it only gets there sooner. */
	public static double goal(double felt, YearwheelConfig.Body config) {
		return felt < config.comfortFrom ? (felt - config.comfortFrom) * config.coldSlope
			: felt > config.comfortTo ? (felt - config.comfortTo) * config.hotSlope : 0;
	}

	/** The body after some seconds on the way to a goal. */
	public static double approach(double body, double goal, double seconds, double timeConstant) {
		return Math.clamp(goal + (body - goal) * Math.exp(-seconds / timeConstant), -100, 100);
	}

	/**
	 * Degrees the floor adds to what a player feels. Stone, ice and metal that are colder than comfort pull warmth out of
	 * the feet; wood, earth and wool do not. A floor warmed from below gives some, whatever it is made of.
	 *
	 * @param conducts    1 for metal, the stone share for stone and ice, 0 for everything else
	 * @param temperature of the floor block
	 * @param fromSources how much of that temperature comes from sources of heat
	 */
	public static double floor(double conducts, double temperature, double fromSources, boolean boots, YearwheelConfig.Body config) {
		if (temperature < config.comfortFrom) {
			return -config.coldFloor * conducts * (boots ? config.bootsShare : 1);
		}

		return fromSources >= config.sourceAbove && temperature <= config.comfortTo ? config.warmFloor : 0;
	}

	/**
	 * Degrees the direct sun adds. In the heat anything on the head keeps most of it off, and a leather helmet, worn or
	 * sewn in, does not warm: its {@code helmetWarmth} is taken back.
	 */
	public static double sun(double air, boolean hat, double helmetWarmth, YearwheelConfig.Body config) {
		return hat && air + config.sun > config.comfortTo ? config.sunHat - helmetWarmth : config.sun;
	}

	/**
	 * Degrees the wind adds to what a player feels, mostly less than none. The cold of a blizzard is partly its wind, so
	 * that part is given back to whoever stands behind a wall and never counts twice.
	 *
	 * @param strength of the wind, 0 to 1
	 * @param reached  share of it that gets to the player
	 * @param severe   degrees a bad storm takes on top
	 * @param inAir    degrees the wind of a blizzard has already taken from the air at this place
	 */
	public static double wind(double air, double strength, double reached, double severe, double inAir, YearwheelConfig.Body config) {
		double cold = Math.clamp((config.comfortTo - air) / (config.comfortTo - config.windFullAt), 0, 1);
		return inAir - (Math.max(config.windChill * strength * cold, inAir) + severe * cold) * reached;
	}

	/** Seconds between two hurts: half as long at the end of the scale as at its threshold. */
	public static double hurtSeconds(double warmth, double threshold, double seconds) {
		double beyond = threshold < 100 ? Math.clamp((Math.abs(warmth) - threshold) / (100 - threshold), 0, 1) : 0;
		return seconds * (1 - 0.5 * beyond);
	}

	/** Upward speed per tick that warm air gives elytra. */
	public static double lift(double warmth, YearwheelConfig.Body config) {
		return Math.clamp((warmth - config.liftFrom) / (config.liftFull - config.liftFrom), 0, 1) * config.lift;
	}
}
