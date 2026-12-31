package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.config.YearwheelConfig;
import org.junit.jupiter.api.Test;

class CalendarMathTest {
	private static final YearwheelConfig CONFIG = new YearwheelConfig();

	@Test
	void dates() {
		long ticks = CalendarMath.ticksOf(Season.SPRING, 4, CONFIG.calendar);
		assertEquals(Season.SPRING, CalendarMath.season(ticks, CONFIG.calendar));
		assertEquals(4, CalendarMath.day(ticks, CONFIG.calendar));
		assertEquals(1, CalendarMath.year(ticks, CONFIG.calendar));

		long nextYear = CalendarMath.yearTicks(CONFIG.calendar) + CalendarMath.ticksOf(Season.WINTER, 12, CONFIG.calendar) + 23999;
		assertEquals(Season.WINTER, CalendarMath.season(nextYear, CONFIG.calendar));
		assertEquals(12, CalendarMath.day(nextYear, CONFIG.calendar));
		assertEquals(2, CalendarMath.year(nextYear, CONFIG.calendar));
		assertEquals(Season.SPRING, CalendarMath.season(nextYear + 1, CONFIG.calendar));
	}

	@Test
	void jumpsOfTheClock() {
		assertEquals(1, CalendarMath.advance(100, 101));
		assertEquals(24000, CalendarMath.advance(100, 24100));
		assertEquals(0, CalendarMath.advance(100, 24101));
		assertEquals(0, CalendarMath.advance(5000, 100));
		assertEquals(0, CalendarMath.advance(100, 100));
	}

	@Test
	void lengthOfTheDay() {
		assertEquals(10, CalendarMath.dayMinutes(0.5, CONFIG.dayLength), 1e-9);
		assertEquals(13, CalendarMath.dayMinutes(1.5, CONFIG.dayLength), 1e-9);
		assertEquals(10, CalendarMath.dayMinutes(2.5, CONFIG.dayLength), 1e-9);
		assertEquals(7, CalendarMath.dayMinutes(3.5, CONFIG.dayLength), 1e-9);

		for (Season season : Season.values()) {
			long ticks = CalendarMath.ticksOf(season, 7, CONFIG.calendar);
			double light = 12000 / CalendarMath.clockRate(ticks, 6000, CONFIG);
			double dark = 12000 / CalendarMath.clockRate(ticks, 18000, CONFIG);
			// Twenty minutes of real ticks in all, whatever the split.
			assertEquals(24000, light + dark, 1.0, season.id());
		}

		long midsummer = CalendarMath.ticksOf(Season.SUMMER, 7, CONFIG.calendar);
		assertEquals(13 * 1200, 12000 / CalendarMath.clockRate(midsummer, 6000, CONFIG), 1.0);
		assertEquals(7 * 1200, 12000 / CalendarMath.clockRate(midsummer, 18000, CONFIG), 1.0);
	}
}
