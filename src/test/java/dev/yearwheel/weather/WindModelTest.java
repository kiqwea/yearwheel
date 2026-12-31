package dev.yearwheel.weather;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.body.BodyModel;
import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.SnowDrifts;
import dev.yearwheel.weather.WindModel.Wind;
import org.junit.jupiter.api.Test;

class WindModelTest {
	private final YearwheelConfig config = new YearwheelConfig();

	@Test
	void turnsAndFreshensWithoutJumps() {
		long year = CalendarMath.yearTicks(this.config.calendar);

		for (int salt : new int[]{0, 1, 777, 65535}) {
			Wind before = WindModel.at(0, salt, 0, 0, this.config);
			boolean[] sides = new boolean[8];
			double sum = 0;
			double most = 0;
			int count = 0;

			for (long ticks = 20; ticks < 3 * year; ticks += 20, count++) {
				Wind now = WindModel.at(ticks, salt, 0, 0, this.config);
				assertEquals(1, Math.hypot(now.x(), now.z()), 1e-9);
				assertTrue(now.x() * before.x() + now.z() * before.z() > 0.9999, "the wind jumped to another side at " + ticks);
				assertTrue(Math.abs(now.strength() - before.strength()) < 0.01, "the strength jumped at " + ticks);
				sides[(int) Math.round(now.from() / 45) % 8] = true;
				sum += now.strength();
				most = Math.max(most, now.strength());
				before = now;
			}

			int seen = 0;

			for (boolean side : sides) {
				seen += side ? 1 : 0;
			}

			System.out.printf("wind of world %d: from %.0f, average %.2f, most %.2f, sides %d%n", salt, WindModel.prevailing(salt), sum / count, most, seen);
			assertTrue(sum / count > 0.2 && sum / count < 0.5 && most < 0.85, "fair weather is as windy as a storm");
			assertTrue(seen >= 5, "it always blows from the same side");
		}
	}

	@Test
	void stormsAreTheStrongest() {
		assertEquals(1, WindModel.at(123456, 5, 1, 1, this.config).strength(), 1e-9);
		assertTrue(WindModel.at(123456, 5, 1, 0, this.config).strength() > WindModel.at(123456, 5, 0, 0, this.config).strength());
		this.config.wind.enabled = false;
		assertEquals(0, WindModel.at(123456, 5, 1, 1, this.config).strength());
	}

	@Test
	void compassPointsWhereItComesFrom() {
		// North is towards negative z, east towards positive x.
		Wind north = Wind.from(0, 1);
		Wind east = Wind.from(90, 1);
		assertEquals(1, north.z(), 1e-9);
		assertEquals(-1, east.x(), 1e-9);

		for (int from = 0; from < 360; from += 15) {
			assertEquals(from, Wind.from(from, 1).from(), 1e-6);
		}

		assertEquals("n", Winds.side(Wind.from(350, 1)));
		assertEquals("sw", Winds.side(Wind.from(225, 1)));
		this.config.wind.from = 90;
		assertEquals(90, WindModel.at(999, 3, 0, 0, this.config).from(), 1e-9);
	}

	@Test
	void banksRiseTowardsTheWall() {
		assertEquals(14, SnowDrifts.heap(24, 3, 14, 1, 1, 3));
		assertEquals(11, SnowDrifts.heap(24, 3, 14, 1, 2, 3));
		assertEquals(8, SnowDrifts.heap(8, 0, 14, 1, 1, 3), "a step of one block is filled up and not buried");
		assertEquals(0, SnowDrifts.heap(8, 0, 14, 0.5, 4, 3));
		assertEquals(2, SnowDrifts.lee(6, 0, this.config.snow));
		assertEquals(6, SnowDrifts.lee(6, 1, this.config.snow));
	}

	/** The numbers of the game for a boat on water: friction 0.9, 0.04 from the paddles. */
	private double boat(double paddles, double push) {
		double speed = 0;

		for (int tick = 0; tick < 400; tick++) {
			speed = speed * 0.9 + paddles;
			speed += push * WindModel.onBoat(Math.abs(speed));
		}

		return speed * 20;
	}

	@Test
	void boatsGetHelpedAndHindered() {
		double most = this.config.wind.boat;
		double still = this.boat(0.04, 0);
		System.out.printf("boat, blocks per second: no wind %.1f, with a storm %.1f, against it %.1f; usual wind %.1f and %.1f%n",
			still, this.boat(0.04, most), this.boat(0.04, -most), this.boat(0.04, most * 0.35), this.boat(0.04, -most * 0.35));
		assertTrue(this.boat(0.04, most) > still * 1.2 && this.boat(0.04, -most) < still * 0.8);
		assertTrue(this.boat(0.04, -most) > still * 0.5, "a storm stops a boat");
		assertEquals(0, this.boat(0, most), 1e-9);
	}

	/** Level gliding by the formulas of the game, looking along the wind. */
	private double glide(double push, double pitch) {
		double speed = 1;
		double fall = 0;
		double lean = Math.toRadians(pitch);
		double lift = Math.cos(lean) * Math.cos(lean);

		for (int tick = 0; tick < 1200; tick++) {
			fall += 0.08 * (-1 + lift * 0.75);

			if (fall < 0) {
				double convert = fall * -0.1 * lift;
				speed += convert;
				fall += convert;
			}

			speed = speed * 0.99 + push;
			fall *= 0.98;
		}

		return speed * 20;
	}

	@Test
	void glidersGetHelpedAndHindered() {
		double most = this.config.wind.elytra;
		double still = this.glide(0, 0);
		System.out.printf("elytra, blocks per second: no wind %.1f, with a storm %.1f, against it %.1f%n", still, this.glide(most, 0), this.glide(-most, 0));
		assertTrue(this.glide(most, 0) > still * 1.1 && this.glide(-most, 0) < still * 0.9);
		assertTrue(this.glide(-most, 0) > 0, "a storm stops a glider");
	}

	@Test
	void windChillsByTheTemperature() {
		YearwheelConfig.Body body = this.config.body;
		assertEquals(0, BodyModel.wind(35, 1, 1, 0, 0, body), 1e-9);
		assertEquals(-5, BodyModel.wind(-15, 1, 1, 0, 0, body), 1e-9);
		assertEquals(0, BodyModel.wind(-15, 1, 0, 0, 0, body), 1e-9);
		assertTrue(BodyModel.wind(0, 0.4, 1, 0, 0, body) < 0 && BodyModel.wind(0, 0.4, 1, 0, 0, body) > -2.5);
		// The 5 degrees of a blizzard are its wind: the same in the open, given back behind a wall.
		assertEquals(0, BodyModel.wind(-18, 1, 1, 0, 5, body), 1e-9);
		assertEquals(5, BodyModel.wind(-18, 1, 0, 0, 5, body), 1e-9);
		assertEquals(-3, BodyModel.wind(-18, 1, 1, 3, 5, body), 1e-9);
	}

	@Test
	void someStormsAreWorse() {
		long year = CalendarMath.yearTicks(this.config.calendar);
		int bad = 0;
		int count = 0;

		for (int salt = 0; salt < 5; salt++) {
			for (long ticks = 0; ticks < 5 * year; ticks += 2000, count++) {
				bad += WindModel.severity(ticks, salt, this.config.weather) > 0.3 ? 1 : 0;
			}
		}

		System.out.printf("share of time in which a storm would be a bad one: %.2f%n", (double) bad / count);
		assertTrue(bad > count * 0.15 && bad < count * 0.4);
		this.config.weather.severeStorms = false;
		assertEquals(0, WindModel.severity(12345, 1, this.config.weather));
	}
}
