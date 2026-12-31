package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.WaterModel;
import dev.yearwheel.weather.Drought;
import org.junit.jupiter.api.Test;

class WaterModelTest {
	private final YearwheelConfig config = new YearwheelConfig();

	private double minutes(double air, boolean sun, boolean puddle) {
		double loss = WaterModel.loss(air + (sun ? this.config.water.sun : 0), 0, puddle, this.config.water);
		return loss == 0 ? Double.POSITIVE_INFINITY : 1 / loss;
	}

	@Test
	void theTemperatureDecides() {
		System.out.printf("minutes until a block of water is dry: desert summer noon %.0f, spring %.0f, in the shade %.0f, savanna %.0f, plains %.0f, plains in a drought %.0f; puddle on the plains in summer %.0f, spring %.0f%n",
			this.minutes(48, true, false), this.minutes(40, true, false), this.minutes(48, false, false), this.minutes(38, true, false),
			this.minutes(32, true, false), this.minutes(38, true, false), this.minutes(32, true, true), this.minutes(18, true, true));
		assertTrue(this.minutes(48, true, false) < 8, "water stays in the desert sun");
		assertTrue(this.minutes(48, false, false) == Double.POSITIVE_INFINITY, "a roof does not help");
		assertTrue(this.minutes(32, true, false) == Double.POSITIVE_INFINITY, "fields on the plains lose their water every summer");
		assertTrue(this.minutes(38, true, false) < 100, "a drought does nothing to water");
		assertTrue(this.minutes(32, true, true) < 10, "puddles stay in summer");
		assertTrue(this.minutes(5, true, true) == Double.POSITIVE_INFINITY, "puddles dry in the cold");
	}

	@Test
	void bigWaterLastsLonger() {
		assertEquals(1, WaterModel.share(1, 4, this.config.water), 1e-9);
		assertTrue(WaterModel.share(100, 1, this.config.water) < 0.1);
		assertTrue(WaterModel.share(100, 0, this.config.water) < WaterModel.share(100, 2, this.config.water));
	}

	@Test
	void oneSummerInFiveIsDry() {
		int dry = 0;

		for (int salt = 0; salt < 20; salt++) {
			for (int year = 1; year <= 200; year++) {
				dry += Drought.inYear(year, salt, this.config.weather) ? 1 : 0;
			}
		}

		assertEquals(0.2, dry / 4000.0, 0.03);
		this.config.weather.droughtChance = 1;
		long summer = CalendarMath.ticksOf(Season.SUMMER, 7, this.config.calendar);
		assertEquals(1, Drought.at(summer, 1, this.config));
		assertEquals(0, Drought.at(CalendarMath.ticksOf(Season.SPRING, 7, this.config.calendar), 1, this.config));
		assertEquals(0, Drought.at(CalendarMath.ticksOf(Season.AUTUMN, 7, this.config.calendar), 1, this.config));
		int left = Drought.left(summer, 1, this.config);
		assertEquals(0, Drought.at(summer + left + 1, 1, this.config));
		this.config.weather.droughtChance = 0;
		assertEquals(0, Drought.at(summer, 1, this.config));
	}
}
