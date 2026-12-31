package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.climate.ClimateModel;
import dev.yearwheel.config.ConfigIO;
import dev.yearwheel.config.YearwheelConfig;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The control points of sections 4.2, 4.8 and 4.9 of the spec. */
class ClimateModelTest {
	private static final YearwheelConfig.Climate CLIMATE = new YearwheelConfig().climate;
	private static final double PLAINS = 0.8;

	@Test
	void plainsOverTheYear() {
		// End of each range of the tables in 4.8: day of the year, temperature by day and by night.
		double[][] rows = {
			{0, 3, -5}, {3, 13, 5}, {8, 20, 12}, {12, 26, 18},
			{16, 30, 22}, {18, 32, 24}, {22, 28, 20},
			{24, 27, 19}, {28, 20, 12}, {32, 12, 4}, {36, 4, -4},
			{39, 1, -7}, {42, -2, -10}, {48, 3, -5}};

		for (double[] row : rows) {
			assertEquals(row[1], at(plains(), row[0], CLIMATE.warmestTick), 1.0, "day temperature on day " + row[0]);
			assertEquals(row[2], at(plains(), row[0], CLIMATE.coldestTick), 1.0, "night temperature on day " + row[0]);
		}
	}

	@Test
	void seasonOffsetIsSmoothAcrossTheNewYear() {
		assertEquals(-15, ClimateModel.seasonOffset(0, CLIMATE), 1e-9);
		assertEquals(-15, ClimateModel.seasonOffset(4, CLIMATE), 1e-9);
		assertEquals(-17.5, ClimateModel.seasonOffset(3.75, CLIMATE), 1e-9);
	}

	@Test
	void desertSummerAndWinter() {
		ClimateModel.Profile desert = profile(2.0, "minecraft:desert");
		assertEquals(48, at(desert, 18, CLIMATE.warmestTick), 1.0);
		assertEquals(28, at(desert, 42, CLIMATE.warmestTick), 1.0);
		assertEquals(8, at(desert, 42, CLIMATE.coldestTick), 1.0);
	}

	@Test
	void otherBiomes() {
		// Taiga is 8 degrees colder than plains all year.
		assertEquals(at(plains(), 18, 8000) - 8, at(profile(0.25), 18, 8000), 1e-9);
		// Snowy biomes barely thaw in midsummer and freeze in winter.
		ClimateModel.Profile snowy = profile(0.0, "minecraft:snowy_plains");
		assertEquals(4, at(snowy, 18, CLIMATE.warmestTick), 1.0);
		assertTrue(at(snowy, 42, CLIMATE.warmestTick) < -10);

		for (ClimateModel.Profile jungle : List.of(profile(0.95, "#minecraft:is_jungle"), profile(0.8, "minecraft:mangrove_swamp"))) {
			for (int day = 0; day < 48; day++) {
				for (long time : new long[]{CLIMATE.warmestTick, CLIMATE.coldestTick}) {
					double degrees = at(jungle, day, time);
					assertTrue(degrees >= 24 && degrees <= 32, "jungle on day " + day + " at " + time + ": " + degrees);
				}
			}
		}

		assertEquals(-8, at(profile(0.0, "minecraft:ice_caves"), 18, 8000), 1e-9);
	}

	@Test
	void heightAndWeather() {
		ClimateModel.Temperature low = ClimateModel.temperature(plains(), new ClimateModel.Point(1.5, 8000, 80, 0, 0, 0), CLIMATE);
		ClimateModel.Temperature high = ClimateModel.temperature(plains(), new ClimateModel.Point(1.5, 8000, 180, 0, 0, 0), CLIMATE);
		assertEquals(low.total() - 8, high.total(), 1e-9);

		ClimateModel.Temperature rain = ClimateModel.temperature(plains(), new ClimateModel.Point(1.5, 8000, 80, 1, 0, 0), CLIMATE);
		assertEquals(low.total() - 3, rain.total(), 1e-9);

		// A summer thunderstorm is rain, a winter one a blizzard.
		assertEquals(-3, ClimateModel.temperature(plains(), new ClimateModel.Point(1.5, 8000, 80, 1, 1, 0), CLIMATE).weather(), 1e-9);
		assertEquals(-8, ClimateModel.temperature(plains(), new ClimateModel.Point(3.5, 22000, 80, 1, 1, 0), CLIMATE).weather(), 1e-9);
	}

	@Test
	void underground() {
		for (double season : new double[]{1.5, 3.5}) {
			assertEquals(12, ClimateModel.temperature(plains(), new ClimateModel.Point(season, 8000, 45, 0, 0, 10), CLIMATE).total(), 1e-9);
		}

		double open = at(plains(), 42, 8000);
		assertEquals(open, ClimateModel.temperature(plains(), new ClimateModel.Point(3.5, 8000, 63, 0, 0, 3), CLIMATE).total(), 1e-9);
		double half = ClimateModel.temperature(plains(), new ClimateModel.Point(3.5, 8000, 63, 0, 0, 6), CLIMATE).total();
		assertTrue(half > open && half < 12);
		assertEquals(20, ClimateModel.temperature(plains(), new ClimateModel.Point(3.5, 8000, -64, 0, 0, 10), CLIMATE).total(), 1e-9);
	}

	@Test
	void configSurvivesItsOwnFile() {
		YearwheelConfig config = new YearwheelConfig();
		String json = ConfigIO.toJson(config);
		assertEquals(json, ConfigIO.toJson(ConfigIO.parse(json)));
		// A file with only one key keeps every other default.
		assertEquals(30, ConfigIO.parse("{\"calendar\":{\"seasonLengthDays\":30}}").calendar.seasonLengthDays);
		assertEquals(-3, ConfigIO.parse("{\"calendar\":{\"seasonLengthDays\":30}}").climate.rain);
	}

	@Test
	void everyNumberFollowsTheUnitOfThePlayer() {
		YearwheelConfig.Hud hud = new YearwheelConfig().hud;
		assertEquals("-10°C", hud.degrees(-10));
		hud.fahrenheit = true;
		assertEquals("14°F", hud.degrees(-10));
		assertEquals("212", hud.number(100));
	}

	private static ClimateModel.Profile plains() {
		return profile(PLAINS);
	}

	private static ClimateModel.Profile profile(double vanilla, String... biomes) {
		List<YearwheelConfig.BiomeOverride> overrides = List.of(biomes).stream().map(CLIMATE.biomes::get).toList();
		return ClimateModel.profile(vanilla, CLIMATE, overrides);
	}

	private static double at(ClimateModel.Profile profile, double day, long dayTime) {
		return ClimateModel.temperature(profile, new ClimateModel.Point(day / 12, dayTime, 63, 0, 0, 0), CLIMATE).total();
	}
}
