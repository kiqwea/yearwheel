package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.config.ConfigIO;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.foliage.FoliageModel;
import org.junit.jupiter.api.Test;

/** Sections 4.8, 4.9 and 9 of the spec: when leaves turn, fall and come back. */
class FoliageModelTest {
	private static final YearwheelConfig CONFIG = new YearwheelConfig();
	private static final FoliageModel.Place PLAINS = new FoliageModel.Place(14, 1);
	private static final int GREEN = 0xFF59AE30;

	private static double tree(double position, int y) {
		return FoliageModel.treePosition(position, PLAINS, y, 0, CONFIG);
	}

	@Test
	void leavesOverTheYear() {
		assertEquals(0, FoliageModel.bareness(tree(1.5, 70), CONFIG.visuals), "midsummer");
		assertEquals(0, FoliageModel.bareness(tree(2.5, 70), CONFIG.visuals), "golden autumn");
		assertEquals(1, FoliageModel.bareness(tree(3.0, 70), CONFIG.visuals), "start of winter");
		assertEquals(1, FoliageModel.bareness(tree(3.5, 70), CONFIG.visuals), "midwinter");
		assertEquals(0, FoliageModel.bareness(tree(0.7, 70), CONFIG.visuals), "late spring");
	}

	@Test
	void autumnStartsHighAndSpringLow() {
		assertTrue(tree(2.2, 160) > tree(2.2, 70), "autumn is ahead on a mountain");
		assertTrue(tree(0.5, 160) < tree(0.5, 70), "spring is late on a mountain");
	}

	@Test
	void theYearOfATreeHasNoJumps() {
		for (int y : new int[]{64, 120, 250}) {
			for (double noise = -1; noise <= 1; noise += 0.5) {
				double previous = FoliageModel.treePosition(0, PLAINS, y, noise, CONFIG);

				for (double position = 0.001; position < 4; position += 0.001) {
					double now = FoliageModel.treePosition(position, PLAINS, y, noise, CONFIG);
					double step = ((now - previous) % 4 + 6) % 4 - 2;
					assertTrue(Math.abs(step) < 0.01, "jump at " + position + ", height " + y + ": " + previous + " to " + now);
					previous = now;
				}
			}
		}
	}

	@Test
	void colorsAreContinuousAcrossTheNewYear() {
		CONFIG.visuals.leafColors.forEach((species, points) -> {
			int last = FoliageModel.color(points, 3.999, 4, GREEN, 1);
			int first = FoliageModel.color(points, 0, 4, GREEN, 1);

			for (int shift = 0; shift < 24; shift += 8) {
				assertEquals(last >> shift & 255, first >> shift & 255, 2, species);
			}
		});
	}

	@Test
	void colorKeepsTheNaturalOneWithoutStrength() {
		assertEquals(GREEN, FoliageModel.color(CONFIG.visuals.grassColors, 20, 0, GREEN, 1));
		assertEquals(GREEN, FoliageModel.color(CONFIG.visuals.leafColors.get("oak"), 2.6, 4, GREEN, 0));
	}

	@Test
	void litterIsGoneInSpring() {
		assertTrue(FoliageModel.litter(tree(2.8, 70), CONFIG.visuals) > 0.7);
		assertEquals(0, FoliageModel.litter(tree(0.3, 70), CONFIG.visuals));
	}

	@Test
	void hotBiomesHaveNoAutumn() {
		assertEquals(1, FoliageModel.leafCycle(PLAINS, CONFIG.visuals), "plains");
		assertEquals(1, FoliageModel.leafCycle(new FoliageModel.Place(-8, 0.6), CONFIG.visuals), "snowy plains");
		assertEquals(0, FoliageModel.leafCycle(new FoliageModel.Place(30, 0.6), CONFIG.visuals), "savanna and desert");
		assertEquals(0, FoliageModel.leafCycle(new FoliageModel.Place(26, 0.15), CONFIG.visuals), "jungle");
	}

	@Test
	void hashIsEven() {
		int low = 0;

		for (int i = 0; i < 40000; i++) {
			low += FoliageModel.hash(i % 200, 64, i / 200) < 0.25 ? 1 : 0;
		}

		assertEquals(10000, low, 500);
	}

	@Test
	void configSurvivesTheNetwork() {
		YearwheelConfig copy = ConfigIO.parse(ConfigIO.toJson(CONFIG));
		assertEquals(CONFIG.visuals.leafColors.get("birch").getFirst().rgb(), copy.visuals.leafColors.get("birch").getFirst().rgb());
		assertTrue(ConfigIO.toJson(CONFIG).length() < 32000, "config is close to the size limit of a packet string");
	}
}
