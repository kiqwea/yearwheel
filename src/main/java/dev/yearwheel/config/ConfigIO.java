package dev.yearwheel.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ConfigIO {
	private static final Logger LOGGER = LoggerFactory.getLogger("yearwheel");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static final Gson COMPACT = new Gson();

	/** These hold entries somebody may have added or taken out: they are kept or replaced as a whole. */
	private static final Set<String> LISTS_BY_NAME = Set.of("biomes", "crops", "leafColors");

	private ConfigIO() {
	}

	/** Reads the file, writing the defaults first if there is none. A broken file is reported and left untouched. */
	public static YearwheelConfig load(Path file) {
		try {
			if (!Files.exists(file)) {
				YearwheelConfig defaults = new YearwheelConfig();
				Files.createDirectories(file.getParent());
				Files.writeString(file, GSON.toJson(defaults), StandardCharsets.UTF_8);
				return defaults;
			}

			String json = Files.readString(file, StandardCharsets.UTF_8);
			String updated = update(json);
			YearwheelConfig config;

			try {
				config = parse(updated);
			} catch (JsonParseException | IllegalArgumentException e) {
				return parseWhatIsRight(file, updated, e);
			}

			// Version 1 wrote down every number. With the new ones added its owner can find and change them.
			if (!updated.equals(json)) {
				try {
					Files.writeString(file.resolveSibling(file.getFileName() + ".v1"), json, StandardCharsets.UTF_8);
					Files.writeString(file, GSON.toJson(config), StandardCharsets.UTF_8);
				} catch (IOException e) {
					// What it says still counts, even if nobody may write to it.
					LOGGER.warn("Cannot add the new settings to {}", file, e);
				}
			}

			return config;
		} catch (IOException | JsonParseException | IllegalArgumentException e) {
			LOGGER.error("Cannot use {}, running with the default config", file, e);
			return new YearwheelConfig();
		}
	}

	/** One wrong number must not throw away the rest: the sections without a mistake count, the others get their defaults. */
	private static YearwheelConfig parseWhatIsRight(Path file, String json, RuntimeException reason) {
		// Not even JSON: nothing in it can be told apart.
		if (!(JsonParser.parseString(json) instanceof JsonObject root)) {
			throw reason;
		}

		JsonObject right = new JsonObject();

		for (String name : root.keySet()) {
			right.add(name, root.get(name));

			try {
				parse(right.toString());
			} catch (JsonParseException | IllegalArgumentException e) {
				right.remove(name);
				LOGGER.error("Cannot use \"{}\" of {}, running with the defaults there: {}", name, file, e.getMessage());
			}
		}

		return parse(right.toString());
	}

	/**
	 * Version 1 wrote all its numbers into the file. Those nobody has touched are taken out, so that they get the defaults
	 * of today; what somebody has set stays.
	 */
	static String update(String json) throws IOException {
		if (!(JsonParser.parseString(json) instanceof JsonObject root) || root.has("version")) {
			return json;
		}

		try (InputStream defaults = ConfigIO.class.getResourceAsStream("/yearwheel-defaults-1.json")) {
			if (defaults != null) {
				forgetUntouched(root, JsonParser.parseString(new String(defaults.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject());
			}
		}

		root.addProperty("version", 2);
		return GSON.toJson(root);
	}

	private static void forgetUntouched(JsonObject own, JsonObject defaults) {
		for (String name : defaults.keySet()) {
			if (defaults.get(name).equals(own.get(name))) {
				own.remove(name);
			} else if (!LISTS_BY_NAME.contains(name) && own.get(name) instanceof JsonObject inside && defaults.get(name) instanceof JsonObject before) {
				forgetUntouched(inside, before);
			}
		}
	}

	public static YearwheelConfig parse(String json) {
		YearwheelConfig config = GSON.fromJson(json, YearwheelConfig.class);

		if (config == null) {
			throw new IllegalArgumentException("empty config");
		}

		validate(config);
		return config;
	}

	/** For the network: without line breaks. */
	public static String toJson(YearwheelConfig config) {
		return COMPACT.toJson(config);
	}

	private static void validate(YearwheelConfig config) {
		require(config.calendar != null && config.dayLength != null && config.climate != null, "a section is null");
		require(config.calendar.seasonLengthDays >= 1, "seasonLengthDays must be positive");
		require(config.calendar.startSeason >= 0 && config.calendar.startSeason < 4, "startSeason must be 0..3");
		require(config.calendar.startDay >= 1 && config.calendar.startDay <= config.calendar.seasonLengthDays, "startDay is outside the season");
		require(minutes(config.dayLength.midsummerDayMinutes) && minutes(config.dayLength.midwinterDayMinutes), "day minutes must be between 1 and 19");
		curve(config.climate.biomeBase, "biomeBase");
		curve(config.climate.seasonOffset, "seasonOffset");
		require(config.climate.seasonOffset.getFirst()[0] >= 0 && config.climate.seasonOffset.getLast()[0] < 4, "seasonOffset positions must be in [0, 4)");
		require(config.climate.warmestTick != config.climate.coldestTick, "warmestTick equals coldestTick");
		require(config.climate.undergroundFadeEnd > config.climate.undergroundFadeStart, "underground fade is empty");
		require(config.climate.deepEndY < config.climate.deepStartY, "deepEndY must be below deepStartY");
		require(config.climate.biomes != null && !config.climate.biomes.containsValue(null), "biomes has a null entry");
		validate(config.visuals);
		require(config.weather != null && config.snow != null && config.ice != null && config.plants != null, "a section is null");

		for (YearwheelConfig.SeasonWeather season : new YearwheelConfig.SeasonWeather[]{
			config.weather.spring, config.weather.summer, config.weather.autumn, config.weather.winter}) {
			require(season != null && season.minDry > 0 && season.maxDry >= season.minDry && season.minRain > 0 && season.maxRain >= season.minRain,
				"weather needs 0 < min <= max");
		}

		require(config.roofs != null && config.roofs.layers >= 1 && config.roofs.layers <= 8 && config.roofs.supportReach >= 0 && config.roofs.supportReach <= 16
			&& config.roofs.warningMinSeconds >= 0 && config.roofs.warningMaxSeconds >= config.roofs.warningMinSeconds && config.roofs.breaksPerMinute >= 1,
			"roofs needs layers of 1..8, supportReach of 0..16, 0 <= warningMin <= warningMax and breaksPerMinute of at least 1");
		require(config.snow.secondsPerLayer > 0 && config.snow.secondsPerMelt > 0 && config.snow.meltDoublesAt > 0, "snow times must be positive");
		require(config.snow.maxGroundLayers >= 0 && config.snow.maxGroundLayers <= 8 && config.snow.maxRoofLayers >= 0 && config.snow.maxRoofLayers <= 8,
			"snow layers must be 0..8");
		require(config.snow.stormLayers >= 0 && config.snow.stormLayers <= 7 && config.snow.driftLayers >= 0 && config.snow.driftLayers <= 16,
			"stormLayers must be 0..7 and driftLayers 0..16");
		require(config.snow.bankLayers >= 0 && config.snow.bankLayers <= 16 && config.snow.bankSlope >= 1
			&& config.snow.severeBankLayers >= 0 && config.snow.severeBankLayers <= 16 && config.snow.bankOver >= 0 && config.snow.bankSpeed >= 0 && config.snow.leeLayers >= 0 && config.snow.leeLayers <= 8,
			"bankLayers and severeBankLayers must be 0..16, bankSlope at least 1, leeLayers 0..8, bankOver and bankSpeed not negative");
		require(config.wind != null && config.wind.turnDays > 0 && config.wind.gustDays > 0 && config.wind.from < 360, "wind needs positive turnDays and gustDays and from below 360");
		curve(config.wind.bySeason, "wind.bySeason");
		require(config.wind.shadeReach >= 0 && config.wind.shadeReach <= 32 && config.wind.shadePerBlock > 0 && config.wind.shadePerCrown >= 0
			&& config.wind.forestShade >= 0 && config.wind.forestShade <= 1, "wind needs shadeReach of 0..32, a positive shadePerBlock and forestShade of 0..1");
		require(config.wind.smoke >= 0 && config.wind.smoke <= 1 && config.wind.elytra >= 0 && config.wind.elytra <= 0.05 && config.wind.boat >= 0 && config.wind.boat <= 0.04,
			"wind needs smoke of 0..1, elytra of 0..0.05 and boat of 0..0.04");
		require(config.sand != null && config.sand.duneLayers >= 0 && config.sand.duneLayers <= 32 && config.sand.duneLength >= 16 && config.sand.duneCrest > 0
			&& config.sand.duneCrest < 1 && config.sand.duneFull > config.sand.duneFrom && config.sand.heapLayers >= 0 && config.sand.heapLayers <= 24
			&& config.sand.severeHeapLayers >= 0 && config.sand.severeHeapLayers <= 24 && config.sand.heapSlope >= 1 && config.sand.streakLayers >= 0 && config.sand.streakLayers <= 8
			&& config.sand.heapSpeed >= 0 && config.sand.heapFade >= 0,
			"sand needs duneLayers of 0..32, duneLength of at least 16, duneCrest between 0 and 1, duneFull above duneFrom, heapLayers and severeHeapLayers of 0..24, heapSlope of at least 1, streakLayers of 0..8 and no negative heapSpeed or heapFade");
		require(config.weather.severeFull > config.weather.severeFrom && config.weather.severeSnow >= 1 && config.weather.severeChill >= 0, "weather needs severeFull above severeFrom, severeSnow of at least 1 and no negative severeChill");
		require(config.water != null && config.water.lossGrowsWithin > 0 && config.water.inertiaBlocks > 0 && config.water.lakeBlocks >= 0 && config.water.lakeBlocks <= 4000
			&& config.water.puddleBlocks >= 0 && config.water.puddleBlocks <= 64 && config.water.puddleMinutes > 0 && config.water.refillMinutes > 0,
			"water needs positive lossGrowsWithin, inertiaBlocks, puddleMinutes and refillMinutes, lakeBlocks of 0..4000 and puddleBlocks of 0..64");
		require(config.weather.droughtChance >= 0 && config.weather.droughtChance <= 1 && config.weather.droughtFire >= 0 && config.weather.dryLandRain >= 0,
			"weather needs droughtChance of 0..1 and no negative droughtFire or dryLandRain");
		require(config.snow.driftSize >= 1 && config.snow.driftFull > config.snow.driftFrom, "driftSize must be at least 1 and driftFull above driftFrom");
		require(config.snow.looseSink >= 0 && config.snow.looseSink <= 7 && config.snow.looseSinkBoots >= 0 && config.snow.looseSinkBoots <= 7
			&& config.snow.looseSlow >= 0 && config.snow.looseSlow < 1 && config.snow.looseSlowBoots >= 0 && config.snow.looseSlowBoots < 1,
			"loose snow needs sinks of 0..7 and slows from 0 to below 1");
		require(config.snow.treadLeast >= 0 && config.snow.treadLeast <= 8, "treadLeast must be 0..8");
		require(config.ice.secondsPerMelt > 0 && config.ice.meltDoublesAt > 0 && config.ice.packedLasts > 0 && config.ice.blueLasts > 0, "ice times must be positive");
		require(config.ice.magmaSpread >= 0 && config.ice.magmaSpread <= 4 && config.ice.thinFromShore >= 0 && config.ice.thinFromShore <= 8,
			"magmaSpread must be 0..4 and thinFromShore 0..8");
		require(config.plants.crops != null && !config.plants.crops.containsValue(null), "crops has a null entry");
		require(config.plants.frostChance != null && config.plants.frostChance.length == 3, "frostChance needs three values");
		validate(config.heat);
		require(config.body != null && config.hud != null && config.hud.position != null, "a section is null");
		require(config.body.coldSeconds > 0 && config.body.hotSeconds > 0 && config.body.sourceSpeed >= 1 && config.body.drySeconds > 0 && config.body.soakSeconds > 0,
			"body times must be positive");
		require(config.body.windChill >= 0 && config.body.windFullAt < config.body.comfortTo, "windChill must not be negative and windFullAt below comfortTo");
		require(config.body.comfortTo >= config.body.comfortFrom, "comfort is empty");
		require(config.mobs != null && config.mobs.hurtSeconds >= 1 && config.mobs.graceSeconds >= 0 && config.mobs.hurtShare >= 0 && config.mobs.hurtShare <= 1,
			"mobs needs hurtSeconds of at least 1 and hurtShare of 0..1");
		require(config.mobs.eggSlow >= 1 && config.mobs.herdBirthDays > 0, "mobs needs eggSlow of at least 1 and herdBirthDays above 0");
		require(config.climate.netherBiomes != null && !config.climate.netherBiomes.containsValue(null), "netherBiomes has a null entry");
		curve(config.climate.netherLava, "netherLava");
		require(config.climate.netherLava.getLast()[0] >= 1 && config.climate.netherLava.getLast()[0] <= 8, "netherLava must end between 1 and 8 blocks");
		require(config.body.netherHurtSeconds >= 0.25 && config.body.netherLeast >= 0, "netherHurtSeconds must be at least 0.25 and netherLeast not negative");
		require(config.body.freezingHurtSeconds >= 0.25 && config.body.scorchingHurtSeconds >= 0.25, "hurt intervals must be at least 0.25 seconds");
		require(config.body.liftReach >= 0 && config.body.liftReach <= 64 && config.body.liftFull > config.body.liftFrom, "lift needs liftReach of 0..64 and liftFull above liftFrom");
	}

	private static void validate(YearwheelConfig.Heat heat) {
		require(heat != null, "heat is null");
		require(heat.stepTicks >= 1 && heat.radiusChunks >= 0 && heat.radiusChunks <= 8 && heat.radiusSections >= 0 && heat.radiusSections <= 8,
			"heat needs stepTicks of at least 1 and radii of 0..8");
		require(heat.budgetMs > 0 && heat.hardLimitMs >= heat.budgetMs, "heat needs 0 < budgetMs <= hardLimitMs");
		for (double copper : new double[]{heat.copper, heat.exposedCopper, heat.weatheredCopper, heat.oxidizedCopper}) {
			require(copper >= 0 && copper <= 1, "copper, exposedCopper, weatheredCopper and oxidizedCopper must be 0..1");
		}

		require(heat.waterMixing >= 0 && heat.waterMixing <= 0.16 && heat.poolToAir >= 0 && heat.poolToAir <= 0.16 && heat.poolCapacity >= 1,
			"waterMixing and poolToAir must be 0..0.16 and poolCapacity at least 1");

		// Six neighbours together must not take more than there is, or the field would swing out of control.
		for (double rate : new double[]{heat.metal, heat.stone, heat.water, heat.earth, heat.glass, heat.wood, heat.insulator, heat.airToSolid}) {
			require(rate >= 0 && rate <= 0.16, "conductivities must be 0..0.16");
		}

		require(heat.airMixing >= 0 && heat.airDown >= 0 && heat.airMixing * 4 + heat.airDown * 2 <= 1, "airMixing and airDown are too high");
		require(heat.contact >= 0 && heat.contact <= 1, "contact must be 0..1");

		for (double loss : new double[]{heat.airLoss, heat.openAirLoss, heat.waterLoss, heat.solidLoss}) {
			require(loss >= 0 && loss <= 1, "losses must be 0..1");
		}

		for (YearwheelConfig.HeatSource source : new YearwheelConfig.HeatSource[]{
			heat.lava, heat.fire, heat.campfire, heat.furnace, heat.magma, heat.spring, heat.portal, heat.ice, heat.packedIce, heat.blueIce}) {
			require(source != null && source.toAir >= 0 && source.toAir <= 1 && source.toSolid >= 0 && source.toSolid <= 0.16,
				"heat sources need toAir of 0..1 and toSolid of 0..0.16");
		}

		require(heat.windReach >= 1 && heat.windReach <= 16 && heat.bodyHeat >= 0 && heat.bodyHeatMost >= 0, "windReach must be 1..16 and bodyHeat not negative");
		curve(heat.torchlight, "torchlight");
		curve(heat.candlelight, "candlelight");
		curve(heat.firelight, "firelight");
		require(Math.max(heat.candlelight.getLast()[0], Math.max(heat.torchlight.getLast()[0], heat.firelight.getLast()[0])) <= 16, "torchlight, candlelight and firelight reach 16 blocks at most");
		require(heat.liftLimit > 0 && heat.glowFull > heat.glowAbove, "liftLimit must be positive and glowFull above glowAbove");

		YearwheelConfig.Smoke smoke = heat.smoke;
		require(smoke != null, "smoke is null");
		require(smoke.rise >= 0 && smoke.rise <= 1 && smoke.mixing >= 0 && smoke.down >= 0 && smoke.mixing * 4 + smoke.down * 2 <= 1,
			"smoke needs rise of 0..1 and 4 mixing + 2 down of at most 1");
		require(smoke.draught >= 0 && smoke.draught <= 1 && smoke.draughtReach >= 0 && smoke.draughtReach <= 16, "draught must be 0..1 and draughtReach 0..16");
		require(smoke.loss >= 0 && smoke.loss <= 1 && smoke.openLoss >= 0 && smoke.openLoss <= 1 && smoke.pipeRate >= 0 && smoke.pipeRate <= 0.25,
			"smoke losses must be 0..1 and pipeRate 0..0.25");
		require(smoke.furnace >= 0 && smoke.haze > 0 && smoke.hazeReach >= 1 && smoke.hazeReach <= 16, "haze must be positive and hazeReach 1..16");
		require(smoke.campfire >= 0 && smoke.fire >= 0 && smoke.damage >= 0 && smoke.harmSeconds >= 0 && smoke.hurtSeconds >= 0.5,
			"smoke amounts must not be negative and hurtSeconds at least 0.5");
	}

	private static void validate(YearwheelConfig.Visuals visuals) {
		require(visuals != null && visuals.atmosphere != null && visuals.sounds != null, "a section of visuals is null");
		require(visuals.stepTicks >= 1 && visuals.redrawSectionsPerTick >= 1, "stepTicks and redrawSectionsPerTick must be positive");
		require(visuals.leafLitterRadiusChunks >= 0 && visuals.leafLitterRadiusChunks <= 32, "leafLitterRadiusChunks must be 0..32");
		require(visuals.leafLitterCoverage > 0 && visuals.leafLitterCoverage <= 1, "leafLitterCoverage must be in (0, 1]");
		require(visuals.breathSeconds >= 0.5, "breathSeconds must be at least 0.5");
		curve(visuals.autumnByBase, "autumnByBase");
		curve(visuals.bareness, "bareness");
		curve(visuals.leafFall, "leafFall");
		curve(visuals.leafLitter, "leafLitter");
		curve(visuals.spruceFrost, "spruceFrost");
		colors(visuals.grassColors, "grassColors");
		colors(visuals.savannaGrassColors, "savannaGrassColors");
		require(visuals.leafColors != null && visuals.leafColors.containsKey("oak"), "leafColors needs an entry for oak");
		visuals.leafColors.forEach((species, points) -> colors(points, "leafColors." + species));

		YearwheelConfig.Atmosphere air = visuals.atmosphere;
		require(air.springMistDistance > 0 && air.autumnMistDistance > 0 && air.winterHazeDistance > 0 && air.heatHazeDistance > 0,
			"springMistDistance, autumnMistDistance, winterHazeDistance and heatHazeDistance must be positive");
		curve(air.winterSky, "winterSky");
		curve(air.summerSky, "summerSky");
		curve(air.autumnSky, "autumnSky");
		curve(air.springMist, "springMist");
		curve(air.autumnMist, "autumnMist");
		curve(air.morning, "morning");
		curve(air.lowMistByDay, "lowMistByDay");
		curve(air.lowMistByHeight, "lowMistByHeight");

		for (String color : new String[]{air.winterSkyColor, air.winterFogColor, air.summerSkyColor, air.heatFogColor, air.autumnSkyColor,
			air.autumnFogColor, air.springFogColor, air.sandstormColor, air.coldNightLight}) {
			YearwheelConfig.rgb(color);
		}
	}

	private static void colors(List<YearwheelConfig.ColorPoint> points, String name) {
		require(points != null && !points.isEmpty(), name + " is empty");
		double previous = Double.NEGATIVE_INFINITY;

		for (YearwheelConfig.ColorPoint point : points) {
			require(point != null && point.at > previous && point.strength >= 0 && point.strength <= 1, name + " needs growing positions and strengths from 0 to 1");
			point.rgb();
			previous = point.at;
		}
	}

	private static boolean minutes(double value) {
		return value >= 1 && value <= 19;
	}

	private static void curve(List<double[]> points, String name) {
		require(points != null && !points.isEmpty(), name + " is empty");
		double previous = Double.NEGATIVE_INFINITY;

		for (double[] point : points) {
			require(point != null && point.length == 2 && point[0] > previous, name + " must be [x, y] pairs with growing x");
			previous = point[0];
		}
	}

	private static void require(boolean condition, String message) {
		if (!condition) {
			throw new IllegalArgumentException(message);
		}
	}
}
