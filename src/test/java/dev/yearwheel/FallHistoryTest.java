package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.calendar.CalendarMath;
import dev.yearwheel.calendar.Season;
import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.weather.FallHistory;
import dev.yearwheel.weather.FallHistory.Fall;
import java.util.List;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

class FallHistoryTest {
	private static final long DAY = CalendarMath.DAY_TICKS;

	@Test
	void ticksOfOneFallBecomeOne() {
		FallHistory history = FallHistory.of();

		for (long time = 100; time < 200; time++) {
			history.record(time, time + 1, time >= 150);
		}

		history.record(500, 600, false);
		assertEquals(List.of(new Fall(100, 150, false), new Fall(150, 200, true), new Fall(500, 600, false)), history.between(0, 1000));
		assertEquals(List.of(new Fall(180, 200, true), new Fall(500, 520, false)), history.between(180, 520));
		assertTrue(history.between(200, 500).isEmpty());
	}

	@Test
	void oldFallsAreForgotten() {
		FallHistory history = FallHistory.of(new Fall(0, 1000, false));
		history.record(FallHistory.DAYS * DAY + 2000, FallHistory.DAYS * DAY + 3000, false);
		assertEquals(1, history.between(0, Long.MAX_VALUE).size());
	}

	/** A world that begins in the middle of winter has had about the snowfalls of any winter. */
	@Test
	void imaginedWeatherIsLikeTheRealOne() {
		YearwheelConfig config = new YearwheelConfig();
		long now = CalendarMath.ticksOf(Season.WINTER, 9, config.calendar);
		RandomSource random = RandomSource.create(7);
		double wet = 0;
		int none = 0;

		for (int i = 0; i < 500; i++) {
			List<Fall> falls = FallHistory.imagined(now, config, random).between(now - 8 * DAY, now);
			wet += falls.stream().mapToLong(fall -> fall.to() - fall.from()).sum() / (8.0 * DAY);
			none += falls.isEmpty() ? 1 : 0;
		}

		assertEquals(0.29, wet / 500, 0.05);
		assertEquals(0, none);
	}
}
