package dev.yearwheel.weather;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.HeatField;
import dev.yearwheel.heat.HeatMaterial;
import dev.yearwheel.nature.SandDrifts;
import dev.yearwheel.weather.WindModel.Wind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/** The wind of {@link WindModel} in a world, the same on both sides, and what stands in its way. */
public final class Winds {
	private static final String[] SIDES = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};
	/** The wind comes around a narrow thing: besides straight ahead it is followed this far to both sides, in radians. */
	private static final double[] RAYS = {0, 0.35, -0.35};
	/** Walls higher than this give no more shade. */
	private static final int HIGHEST = 6;

	private Winds() {
	}

	/** Over open land near the sea level. */
	public static Wind at(Level level) {
		long ticks = SidedSeason.ticks(level);

		if (ticks < 0 || level.dimension() == Level.NETHER || level.dimension() == Level.END) {
			return Wind.CALM;
		}

		double rain = level.getRainLevel(1);
		// The thunder level already has the rain in it.
		return WindModel.at(ticks, SidedSeason.windSalt(level), rain, level.getThunderLevel(1), SidedSeason.config(level));
	}

	/** At a height: it blows harder on mountains. Nothing in its way is counted, see {@link #reaches}. */
	public static Wind at(Level level, BlockPos pos) {
		Wind wind = at(level);
		YearwheelConfig config = SidedSeason.config(level);
		return wind.withStrength(wind.strength() * (1 + config.wind.perBlockUp * Math.max(0, pos.getY() - config.climate.seaLevelLimit)));
	}

	/** How bad the storm of a moment is, from 0 for a usual one to 1. */
	public static double severity(Level level, long ticks) {
		return WindModel.severity(ticks, SidedSeason.windSalt(level), SidedSeason.config(level).weather);
	}

	/** How bad the storm that rages right now is, 0 in any other weather. */
	public static double severity(Level level) {
		return level.getThunderLevel(1) <= 0 ? 0 : level.getThunderLevel(1) * severity(level, SidedSeason.ticks(level));
	}

	/** Strength of a sandstorm at a place, 0 to 1: a storm over sand that brings no rain. */
	public static double sandstorm(Level level, BlockPos pos) {
		YearwheelConfig config = SidedSeason.config(level);
		double storm = level.getThunderLevel(1);

		if (storm <= 0 || !config.weather.sandstorms || !config.wind.enabled || at(level).strength() <= 0) {
			return 0;
		}

		Holder<Biome> biome = level.getBiome(pos);
		return biome.is(SandDrifts.SANDY) && !WorldClimate.wet(biome, SidedSeason.ticks(level), config) ? storm : 0;
	}

	/** The wind of a storm at some moment, also one that is over. */
	public static Wind ofStorm(Level level, long ticks) {
		return WindModel.at(ticks, SidedSeason.windSalt(level), 1, 1, SidedSeason.config(level));
	}

	/**
	 * Share of the wind that gets to a place under the open sky, from 0 to 1. A wall keeps it off, the higher the
	 * further behind it, and with {@code trees} a forest does as well. Roofs are not looked at.
	 */
	public static double reaches(Level level, BlockPos pos, Wind wind, boolean trees) {
		YearwheelConfig.Wind config = SidedSeason.config(level).wind;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		double kept = 0;

		for (double turn : RAYS) {
			double x = wind.x() * Math.cos(turn) - wind.z() * Math.sin(turn);
			double z = wind.x() * Math.sin(turn) + wind.z() * Math.cos(turn);
			double wall = 0;
			double crowns = 0;

			for (int way = 1; way <= config.shadeReach; way++) {
				cursor.set((int) Math.floor(pos.getX() + 0.5 - x * way), pos.getY(), (int) Math.floor(pos.getZ() + 0.5 - z * way));

				if (!level.isLoaded(cursor)) {
					break;
				}

				int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, cursor.getX(), cursor.getZ());

				if (top <= pos.getY()) {
					continue;
				}

				int rise = 0;

				while (rise < HIGHEST && blocks(level, cursor)) {
					rise++;
					cursor.move(0, 1, 0);
				}

				if (rise > 0) {
					wall = Math.max(wall, 1 - (way - 1) / (rise * config.shadePerBlock));
				} else if (trees && level.getBlockState(cursor.setY(top - 1)).is(BlockTags.LEAVES)) {
					crowns += config.shadePerCrown;
				}
			}

			kept += Math.max(wall, Math.min(config.forestShade, crowns));
		}

		return 1 - kept / RAYS.length;
	}

	/** The same things that keep warm air in: not fences, leaves or open doors. */
	private static boolean blocks(Level level, BlockPos pos) {
		return !HeatMaterial.isAir(HeatField.material(level.getBlockState(pos)));
	}

	/** Where it comes from and how strong it is, in words. */
	public static MutableComponent describe(Wind wind) {
		double strength = wind.strength();

		if (strength < 0.1) {
			return Component.translatable("yearwheel.wind.calm");
		}

		String name = strength < 0.3 ? "light" : strength < 0.55 ? "fresh" : strength < 0.85 ? "strong" : "storm";
		return Component.translatable("yearwheel.wind", Component.translatable("yearwheel.wind.from." + side(wind)),
			Component.translatable("yearwheel.wind." + name));
	}

	static String side(Wind wind) {
		return SIDES[(int) Math.round(wind.from() / 45) % 8];
	}
}
