package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.SnowDrifts;
import org.junit.jupiter.api.Test;

class SnowDriftsTest {
	private final YearwheelConfig.Snow config = new YearwheelConfig().snow;

	@Test
	void driftsArePatchesWithSlopes() {
		int side = 400;
		int drifts = 0;
		int deepest = 0;
		int steepest = 0;

		for (int x = 0; x < side; x++) {
			for (int z = 0; z < side; z++) {
				int deep = SnowDrifts.deep(x, z, 1, this.config);
				assertTrue(deep >= 6, "less than after an even snowfall: " + deep);
				drifts += deep > 8 ? 1 : 0;
				deepest = Math.max(deepest, deep);
				steepest = Math.max(steepest, Math.abs(deep - SnowDrifts.deep(x + 1, z, 1, this.config)));
			}
		}

		double share = (double) drifts / (side * side);
		System.out.printf("drifts: %.3f of the land, deepest %d, steepest step %d%n", share, deepest, steepest);
		assertEquals(12, deepest);
		assertTrue(share > 0.03 && share < 0.12, "share of drifts " + share);
		assertTrue(steepest <= 6, "a drift is a wall: " + steepest);
	}

	@Test
	void otherWintersHaveOtherDrifts() {
		int moved = 0;

		for (int x = 0; x < 200; x++) {
			moved += SnowDrifts.deep(x, 0, 1, this.config) != SnowDrifts.deep(x, 0, 2, this.config) ? 1 : 0;
		}

		assertTrue(moved > 5, "drifts stay where they are");
	}
}
