package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.body.BodyModel;
import dev.yearwheel.config.YearwheelConfig;
import org.junit.jupiter.api.Test;

class BodyModelTest {
	private final YearwheelConfig.Body config = new YearwheelConfig.Body();

	/** Scenario 7, harsher than in the specification: a midwinter night on the plains is about -10 degrees. */
	@Test
	void withoutClothesTheColdHurtsWithinHalfAMinute() {
		int night = secondsToHurt(-10);
		int blizzard = secondsToHurt(-18);
		int day = secondsToHurt(-2);
		assertTrue(night > 20 && night < 35, "night: " + night + " s");
		assertTrue(blizzard > 10 && blizzard < 20, "blizzard: " + blizzard + " s");
		assertTrue(day > 80 && day < 130, "day: " + day + " s");
	}

	private int secondsToHurt(double felt) {
		double goal = BodyModel.goal(felt, this.config);
		double warmth = 0;
		int seconds = 0;

		while (Math.abs(warmth) < this.config.freezing && seconds < 3600) {
			warmth = BodyModel.approach(warmth, goal, 1, goal < 0 ? this.config.coldSeconds : this.config.hotSeconds);
			seconds++;
		}

		return seconds;
	}

	@Test
	void fullLeatherKeepsThatNightHarmless() {
		double leather = this.config.helmet + this.config.chestplate + this.config.leggings + this.config.boots;
		assertEquals(0, BodyModel.goal(-10 + leather, this.config), 1e-9);
	}

	@Test
	void aHatHelpsInTheHeat() {
		// A desert noon of 48 degrees.
		double bare = 48 + BodyModel.sun(48, false, 0, this.config);
		double hat = 48 + BodyModel.sun(48, true, 0, this.config);
		assertTrue(hat < bare, hat + " / " + bare);
		assertEquals(hat, 48 + this.config.helmet + BodyModel.sun(48, true, this.config.helmet, this.config), 1e-9);
		assertTrue(secondsToHurt(bare) < secondsToHurt(hat) && secondsToHurt(hat) < 180, secondsToHurt(bare) + " / " + secondsToHurt(hat));
		// In winter the sun still counts in full and leather still warms.
		assertEquals(this.config.sun, BodyModel.sun(-5, true, this.config.helmet, this.config), 1e-9);
	}

	@Test
	void theDeeperTheColdTheOftenerItHurts() {
		assertEquals(4, BodyModel.hurtSeconds(-70, 70, 4), 1e-9);
		assertEquals(2, BodyModel.hurtSeconds(-100, 70, 4), 1e-9);
	}

	@Test
	void coldStoneAndMetalChillBareFeet() {
		double metal = BodyModel.floor(1, -5, 0, false, this.config);
		double stone = BodyModel.floor(this.config.coldStoneShare, -5, 0, false, this.config);
		assertTrue(metal < stone && stone < 0, metal + " / " + stone);
		assertEquals(0, BodyModel.floor(0, -5, 0, false, this.config), 1e-9);
		assertEquals(stone * this.config.bootsShare, BodyModel.floor(this.config.coldStoneShare, -5, 0, true, this.config), 1e-9);
		assertEquals(0, BodyModel.floor(1, 20, 0, false, this.config), 1e-9);
		assertEquals(this.config.warmFloor, BodyModel.floor(this.config.coldStoneShare, 20, 12, false, this.config), 1e-9);
	}

	@Test
	void comfortAndExtremes() {
		assertEquals(0, BodyModel.goal(10, this.config), 1e-9);
		assertEquals(0, BodyModel.goal(30, this.config), 1e-9);
		assertEquals(-60, BodyModel.goal(0, this.config), 1e-9);
		assertEquals(72, BodyModel.goal(48, this.config), 1e-9);
		assertEquals(-100, BodyModel.approach(0, BodyModel.goal(-60, this.config), 1000, 30), 1e-9);
		assertEquals(100, BodyModel.approach(0, BodyModel.goal(100, this.config), 1000, 60), 1e-9);
	}

	@Test
	void liftGrowsWithTheWarmthBelow() {
		assertEquals(0, BodyModel.lift(3, this.config), 1e-9);
		assertTrue(BodyModel.lift(20, this.config) > 0);
		assertEquals(this.config.lift, BodyModel.lift(200, this.config), 1e-9);
	}
}
