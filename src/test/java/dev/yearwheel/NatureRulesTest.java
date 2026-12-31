package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.CropRules;
import org.junit.jupiter.api.Test;

class NatureRulesTest {
	private final YearwheelConfig config = new YearwheelConfig();

	private double growth(String crop, double temperature) {
		return CropRules.growth(this.config.plants.crops.get("minecraft:" + crop), temperature, this.config.plants);
	}

	private double death(String crop, double temperature) {
		return CropRules.deathChance(this.config.plants.crops.get("minecraft:" + crop), temperature, false, this.config.plants);
	}

	@Test
	void everySeasonHasItsCrop() {
		// Check 5в of the specification.
		assertTrue(growth("pumpkin_stem", 28) > growth("wheat", 28));
		assertTrue(growth("potatoes", 10) > growth("pumpkin_stem", 10));
		assertTrue(death("pumpkin_stem", -2) > 0);
		assertEquals(0, death("potatoes", -2));
	}

	@Test
	void coldKillsFasterTheColderItIs() {
		assertEquals(0.05, death("wheat", -1));
		assertEquals(0.10, death("wheat", -5));
		assertEquals(0.25, death("wheat", -9));
		assertEquals(0, growth("wheat", 4));
		assertEquals(0.5, growth("wheat", 6));
		assertEquals(1.5, growth("wheat", 18));
		assertEquals(0.5, growth("wheat", 40));
	}
}
