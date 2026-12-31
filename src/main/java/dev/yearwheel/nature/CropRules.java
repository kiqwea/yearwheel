package dev.yearwheel.nature;

import dev.yearwheel.config.YearwheelConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;

/** What a crop likes. Pure decisions, so both sides and the tests use the same ones. */
public final class CropRules {
	private static final YearwheelConfig.Crop FALLBACK = new YearwheelConfig.Crop(5, 12, 24, 0);

	private CropRules() {
	}

	public static boolean isCrop(BlockState state) {
		return state.is(BlockTags.CROPS) || state.is(ModTags.FROST_TENDER);
	}

	public static YearwheelConfig.Crop of(BlockState state, YearwheelConfig config) {
		YearwheelConfig.Crop crop = config.plants.crops.get(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
		return crop != null ? crop : FALLBACK;
	}

	/** How much of the normal growth happens at a temperature; 0 also stops bone meal. */
	public static double growth(YearwheelConfig.Crop crop, double temperature, YearwheelConfig.Plants plants) {
		if (temperature < crop.minGrow) {
			return 0;
		}

		if (temperature < crop.minGrow + plants.halfGrowthWithin || temperature > plants.hotAbove) {
			return 0.5;
		}

		return temperature >= crop.bestFrom && temperature <= crop.bestTo ? plants.bestGrowthFactor : 1;
	}

	/** Chance per random tick to die of frost, or of heat on a dry field. */
	public static double deathChance(YearwheelConfig.Crop crop, double temperature, boolean dry, YearwheelConfig.Plants plants) {
		double missing = crop.diesBelow - temperature;

		if (missing > 0) {
			return plants.frostChance[missing <= 2 ? 0 : missing <= 6 ? 1 : 2];
		}

		return dry && temperature > plants.scorchAbove ? plants.scorchChance : 0;
	}
}
