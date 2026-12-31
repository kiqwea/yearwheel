package dev.yearwheel.weather;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * Rain or snow is decided by the temperature at the ground of a column, the same way on both sides. Heat of sources does
 * not count: a client does not know it everywhere, and what falls comes from far above the chimney.
 */
public final class Precipitation {
	private Precipitation() {
	}

	/** Null where the mod has no say and the game decides: other dimensions, or no calendar. */
	public static Biome.@Nullable Precipitation at(Level level, BlockPos pos) {
		if (level.dimension() == Level.NETHER || level.dimension() == Level.END) {
			return null;
		}

		long ticks = SidedSeason.ticks(level);
		YearwheelConfig config = SidedSeason.config(level);

		if (ticks < 0 || !config.weather.enabled) {
			return null;
		}

		Holder<Biome> biome = level.getBiome(pos);

		if (!WorldClimate.wet(biome, ticks, config)) {
			return Biome.Precipitation.NONE;
		}

		BlockPos ground = new BlockPos(pos.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()), pos.getZ());
		return WorldClimate.openAir(level, ground, ticks, config) < config.snow.snowBelow ? Biome.Precipitation.SNOW : Biome.Precipitation.RAIN;
	}
}
