package dev.yearwheel.client.season;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.client.heat.WarmGround;
import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.climate.WorldClimate;
import dev.yearwheel.client.ClientSeason;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.Drought;
import dev.yearwheel.foliage.DeciduousLeaves;
import dev.yearwheel.foliage.FoliageModel;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One step of the seasonal picture. Immutable, because chunk builder threads read it while the calendar moves on.
 */
final class SeasonView {
	/** Range of the climate packed into a color: the game blends biome colors for us, also with Sodium. */
	private static final double MIN_BASE = -40;
	private static final double BASE_RANGE = 100;
	private static final double SEASONALITY_RANGE = 2;

	final YearwheelConfig config;
	final double position;
	private final double seasonOffset;
	private final Map<Biome, Integer> climates = new IdentityHashMap<>();

	SeasonView(ClientLevel level, long calendarTicks, YearwheelConfig config) {
		this.config = config;
		this.position = CalendarMath.seasonPosition(calendarTicks, config.calendar);
		this.seasonOffset = offset(calendarTicks, config);
		level.registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(biome -> {
			ClimateModel.Profile profile = WorldClimate.profile(biome, config.climate);
			boolean savanna = biome.is(BiomeTags.IS_SAVANNA);
			this.climates.put(biome.value(), pack(profile, savanna));
		});
	}

	/** Same date as another view, to the eye. */
	private SeasonView(SeasonView other, long calendarTicks) {
		this.config = other.config;
		this.position = CalendarMath.seasonPosition(calendarTicks, this.config.calendar);
		this.seasonOffset = offset(calendarTicks, this.config);
		this.climates.putAll(other.climates);
	}

	SeasonView at(long calendarTicks) {
		return new SeasonView(this, calendarTicks);
	}

	/** A drought shows in the grass as the heat it is. */
	private static double offset(long calendarTicks, YearwheelConfig config) {
		return ClimateModel.seasonOffset(CalendarMath.seasonPosition(calendarTicks, config.calendar), config.climate)
			+ config.weather.droughtDegrees * Drought.at(calendarTicks, ClientSeason.windSalt(), config);
	}

	int climate(Biome biome) {
		return this.climates.getOrDefault(biome, -1);
	}

	private static int pack(ClimateModel.Profile profile, boolean savanna) {
		double base = profile.fixed() != null ? profile.fixed() : profile.base();
		double seasonality = profile.fixed() != null ? 0 : profile.seasonality();
		int red = (int) Math.round(Math.clamp((base - MIN_BASE) / BASE_RANGE, 0, 1) * 255);
		int green = (int) Math.round(Math.clamp(seasonality / SEASONALITY_RANGE, 0, 1) * 255);
		return 0xFF000000 | red << 16 | green << 8 | (savanna ? 255 : 0);
	}

	static FoliageModel.Place place(int climate) {
		return new FoliageModel.Place(
			(climate >> 16 & 255) / 255.0 * BASE_RANGE + MIN_BASE,
			(climate >> 8 & 255) / 255.0 * SEASONALITY_RANGE);
	}

	double meanTemperature(FoliageModel.Place place, int y) {
		return FoliageModel.meanTemperature(this.seasonOffset, place, y, this.config.climate);
	}

	int grass(int natural, int climate, BlockPos pos) {
		YearwheelConfig.Visuals visuals = this.config.visuals;
		FoliageModel.Place place = place(climate);
		double temperature = this.meanTemperature(place, pos.getY()) + Math.max(0, visuals.coldAdaptedBelow - place.base());

		if (place.base() >= visuals.scorchBelowBase) {
			temperature = Math.min(temperature, visuals.scorchBelowBase);
		}

		// Grass by a fire or over a warm cellar stays green; heat of sources never scorches it.
		int warmth = WarmGround.at(pos);

		if (warmth > 0 && temperature < visuals.greenestGrass) {
			temperature = Math.min(visuals.greenestGrass, temperature + warmth);
		}

		// Patches a few blocks wide turn a little earlier than others.
		temperature += FoliageModel.treeNoise(pos.getX(), pos.getZ());
		int color = FoliageModel.color(visuals.grassColors, temperature, 0, natural, 1);
		double savanna = (climate & 255) / 255.0;
		return savanna == 0 ? color : FoliageModel.color(visuals.savannaGrassColors, this.position, 4, color, savanna);
	}

	double treePosition(FoliageModel.Place place, BlockPos pos) {
		return FoliageModel.treePosition(this.position, place, pos.getY(), FoliageModel.treeNoise(pos.getX(), pos.getZ()), this.config);
	}

	int leaves(BlockState state, int natural, int climate, BlockPos pos) {
		FoliageModel.Place place = place(climate);
		double share = FoliageModel.leafCycle(place, this.config.visuals);

		if (share == 0) {
			return natural;
		}

		Map<String, List<YearwheelConfig.ColorPoint>> colors = this.config.visuals.leafColors;
		List<YearwheelConfig.ColorPoint> points = colors.getOrDefault(DeciduousLeaves.SPECIES.get(state.getBlock()), colors.get("oak"));
		return FoliageModel.color(points, this.treePosition(place, pos), 4, natural, share);
	}

	boolean bare(int climate, BlockPos pos) {
		FoliageModel.Place place = place(climate);

		if (FoliageModel.leafCycle(place, this.config.visuals) < 0.5) {
			return false;
		}

		double bareness = FoliageModel.bareness(this.treePosition(place, pos), this.config.visuals);
		return bareness > 0 && FoliageModel.hash(pos.getX(), pos.getY(), pos.getZ()) < bareness;
	}

	/** 0 to 1; zero for trees that keep their leaves. */
	double leafFall(int climate, BlockPos pos) {
		FoliageModel.Place place = place(climate);
		return FoliageModel.leafCycle(place, this.config.visuals) < 0.5 ? 0 : FoliageModel.leafFall(this.treePosition(place, pos), this.config.visuals);
	}

	double spruceFrost(int climate, BlockPos pos) {
		return ClimateModel.interpolate(this.config.visuals.spruceFrost, this.meanTemperature(place(climate), pos.getY()));
	}
}
