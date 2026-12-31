package dev.yearwheel.mobs;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.yearwheel.Yearwheel;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;

/**
 * What the mod remembers about one mob.
 *
 * @param exposure ticks of cold or heat in one go
 * @param lost     health the cold has taken
 * @param home     somebody has fed, bred, named or led it: it has no herd to protect it
 * @param mealYear calendar year index of {@code meals}
 * @param meals    autumn meals of that year
 */
public record AnimalState(int exposure, double lost, boolean home, long mealYear, int meals) {
	public static final AnimalState NONE = new AnimalState(0, 0, false, 0, 0);
	private static final Codec<AnimalState> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.INT.optionalFieldOf("exposure", 0).forGetter(AnimalState::exposure),
		Codec.DOUBLE.optionalFieldOf("lost", 0.0).forGetter(AnimalState::lost),
		Codec.BOOL.optionalFieldOf("home", false).forGetter(AnimalState::home),
		Codec.LONG.optionalFieldOf("meal_year", 0L).forGetter(AnimalState::mealYear),
		Codec.INT.optionalFieldOf("meals", 0).forGetter(AnimalState::meals)
	).apply(i, AnimalState::new));
	public static final AttachmentType<AnimalState> TYPE = AttachmentRegistry.createPersistent(
		Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "animal"), CODEC);

	/** Before a world opens, see {@link dev.yearwheel.nature.ChunkRecords#register}. */
	public static void register() {
	}

	public AnimalState cold(int exposure, double lost) {
		return new AnimalState(exposure, lost, this.home, this.mealYear, this.meals);
	}

	public AnimalState atHome() {
		return new AnimalState(this.exposure, this.lost, true, this.mealYear, this.meals);
	}

	public AnimalState fed(long year) {
		return new AnimalState(this.exposure, this.lost, true, year, this.mealYear == year ? this.meals + 1 : 1);
	}

	public int mealsIn(long year) {
		return this.mealYear == year ? this.meals : 0;
	}
}
