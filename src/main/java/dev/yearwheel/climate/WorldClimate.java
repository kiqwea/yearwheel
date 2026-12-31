package dev.yearwheel.climate;

import dev.yearwheel.SidedSeason;
import dev.yearwheel.Yearwheel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.FoliageModel;
import dev.yearwheel.weather.Drought;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;

/** Reads what {@link ClimateModel} needs from a world. Works on both sides: the client gets calendar and config synced. */
public final class WorldClimate {
	public static final TagKey<Block> NATURAL_TERRAIN = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "natural_terrain"));

	private static final TagKey<Biome> DRY_LANDS = TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath(Yearwheel.MOD_ID, "dry_lands"));
	private static final int RARE_RAIN_TICKS = CalendarMath.DAY_TICKS * 3 / 2;

	private WorldClimate() {
	}

	/** Background temperature at a block, without the heat of nearby sources. */
	public static ClimateModel.Temperature ambient(Level level, BlockPos pos, long calendarTicks, YearwheelConfig config) {
		YearwheelConfig.Climate climate = config.climate;

		if (level.dimension() == Level.NETHER) {
			return ClimateModel.Temperature.constant(NetherClimate.background(level, pos, climate));
		}

		if (level.dimension() == Level.END) {
			return ClimateModel.Temperature.constant(climate.endTemperature);
		}

		return at(level, pos, calendarTicks, config, depth(level, pos, climate.undergroundFadeEnd));
	}

	/** Temperature of open air at a height: no depth correction. Snow and rain are decided by it at the ground. */
	public static double openAir(Level level, BlockPos pos, long calendarTicks, YearwheelConfig config) {
		if (level.dimension() == Level.NETHER || level.dimension() == Level.END) {
			return ambient(level, pos, calendarTicks, config).total();
		}

		return at(level, pos, calendarTicks, config, 0).total();
	}

	/** Average of the day at a place, without weather and depth. Wild plants and catch-up follow it. */
	public static double dailyMean(Level level, BlockPos pos, long calendarTicks, YearwheelConfig config) {
		ClimateModel.Profile profile = cachedProfile(level.getBiome(pos), config.climate);

		if (profile.fixed() != null) {
			return profile.fixed();
		}

		double season = ClimateModel.seasonOffset(CalendarMath.seasonPosition(calendarTicks, config.calendar), config.climate) + drought(level, calendarTicks, config);
		return profile.base() + season * profile.seasonality() - config.climate.degreesPerBlockUp * Math.max(0, pos.getY() - config.climate.seaLevelLimit);
	}

	/** Degrees a drought adds to the season. */
	private static double drought(Level level, long calendarTicks, YearwheelConfig config) {
		return config.weather.droughtDegrees * Drought.at(calendarTicks, SidedSeason.windSalt(level), config);
	}

	/** Dry lands get a rain now and then in autumn and winter: which days are wet is told by the date. */
	private static boolean rareRain(Holder<Biome> biome, long calendarTicks, YearwheelConfig config) {
		return config.weather.dryLandRain > 0 && CalendarMath.season(calendarTicks, config.calendar).ordinal() >= Season.AUTUMN.ordinal()
			&& biome.is(DRY_LANDS) && FoliageModel.hash((int) (calendarTicks / RARE_RAIN_TICKS), 82, 0) < config.weather.dryLandRain;
	}

	/** Whether rain or snow falls in a biome at this time of the year. */
	public static boolean wet(Holder<Biome> biome, long calendarTicks, YearwheelConfig config) {
		return biome.value().hasPrecipitation() || rareRain(biome, calendarTicks, config);
	}

	private static ClimateModel.Temperature at(Level level, BlockPos pos, long calendarTicks, YearwheelConfig config, int depth) {
		YearwheelConfig.Climate climate = config.climate;
		Holder<Biome> biome = level.getBiome(pos);
		boolean wet = wet(biome, calendarTicks, config);
		ClimateModel.Point point = new ClimateModel.Point(
			CalendarMath.seasonPosition(calendarTicks, config.calendar),
			level.getOverworldClockTime(),
			pos.getY(),
			wet ? level.getRainLevel(1.0F) : 0,
			wet ? level.getThunderLevel(1.0F) : 0,
			depth);
		return ClimateModel.temperature(cachedProfile(biome, climate), point, drought(level, calendarTicks, config), climate);
	}

	/**
	 * {@link #profile} goes through every override, so remember the answer. A client has its own copy of the config, so
	 * in single player both sides keep their answers next to each other.
	 */
	public static ClimateModel.Profile cachedProfile(Holder<Biome> biome, YearwheelConfig.Climate climate) {
		return PROFILES.computeIfAbsent(climate, key -> new ConcurrentHashMap<>()).computeIfAbsent(biome, key -> profile(key, climate));
	}

	/** Tags of biomes change on a reload, and configs with the server. */
	public static void forgetProfiles() {
		PROFILES.clear();
	}

	private static final Map<YearwheelConfig.Climate, Map<Holder<Biome>, ClimateModel.Profile>> PROFILES = new ConcurrentHashMap<>();

	public static ClimateModel.Profile profile(Holder<Biome> biome, YearwheelConfig.Climate climate) {
		List<YearwheelConfig.BiomeOverride> tags = new ArrayList<>();
		List<YearwheelConfig.BiomeOverride> ids = new ArrayList<>();
		String id = biome.unwrapKey().map(key -> key.identifier().toString()).orElse("");

		climate.biomes.forEach((name, override) -> {
			if (name.startsWith("#")) {
				Identifier tag = Identifier.tryParse(name.substring(1));

				if (tag != null && biome.is(TagKey.create(Registries.BIOME, tag))) {
					tags.add(override);
				}
			} else if (name.equals(id)) {
				ids.add(override);
			}
		});
		tags.addAll(ids);
		return ClimateModel.profile(biome.value().getBaseTemperature(), climate, tags);
	}

	/**
	 * Natural blocks in the column above the point, counted no further than {@code enough}. Only terrain counts, so
	 * the roof of a house does not turn it into a cave.
	 */
	public static int depth(Level level, BlockPos pos, int enough) {
		int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, pos.getX(), pos.getZ());
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		int depth = 0;

		for (int y = pos.getY() + 1; y < top && depth < enough; y++) {
			if (level.getBlockState(cursor.set(pos.getX(), y, pos.getZ())).is(NATURAL_TERRAIN)) {
				depth++;
			}
		}

		return depth;
	}
}
