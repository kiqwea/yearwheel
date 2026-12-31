package dev.yearwheel.body;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * What is saved with a player; death starts over.
 *
 * @param warmth body warmth from -100 to 100
 * @param wet    seconds until the clothes are dry
 * @param meal   seconds a hot meal still warms
 */
public record BodyState(double warmth, double wet, double meal) {
	public static final BodyState RESTED = new BodyState(0, 0, 0);
	public static final Codec<BodyState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
		Codec.DOUBLE.fieldOf("warmth").forGetter(BodyState::warmth),
		Codec.DOUBLE.fieldOf("wet").forGetter(BodyState::wet),
		Codec.DOUBLE.fieldOf("meal").forGetter(BodyState::meal)
	).apply(instance, BodyState::new));

	public BodyState withWarmth(double value) {
		return new BodyState(Math.clamp(value, -100, 100), this.wet, this.meal);
	}
}
