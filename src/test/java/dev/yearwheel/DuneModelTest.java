package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.nature.DuneModel;
import org.junit.jupiter.api.Test;

class DuneModelTest {
	private final YearwheelConfig config = new YearwheelConfig();

	@Test
	void dunesHaveAGentleAndASteepSide() {
		int size = 600;
		int high = 0;
		int any = 0;
		int steepest = 0;
		int rising = 0;
		int falling = 0;
		int highest = 0;
		// From the west: the wind goes towards positive x.
		this.config.wind.from = 270;

		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				int here = DuneModel.layers(x, z, 0, 3, this.config);
				int next = DuneModel.layers(x + 1, z, 0, 3, this.config);
				any += here > 0 ? 1 : 0;
				high += here >= 12 ? 1 : 0;
				highest = Math.max(highest, here);
				steepest = Math.max(steepest, Math.max(Math.abs(next - here), Math.abs(DuneModel.layers(x, z + 1, 0, 3, this.config) - here)));
				rising += next > here ? 1 : 0;
				falling += next < here ? 1 : 0;
			}
		}

		double all = size * size;
		System.out.printf("dunes: %.2f of the desert, %.2f over a block and a half, highest %d, steepest step %d, columns rising %d, falling %d%n",
			any / all, high / all, highest, steepest, rising, falling);
		assertTrue(any / all > 0.3 && any / all < 0.8 && highest >= 22 && highest <= 24);
		assertTrue(steepest <= 5, "nobody can walk up a step of " + steepest);
		assertTrue(rising > falling * 1.3, "both sides are alike");
	}

	@Test
	void dunesCreepDownTheWind() {
		this.config.wind.from = 270;

		for (int x = 0; x < 200; x++) {
			assertEquals(DuneModel.layers(x, 40, 0, 3, this.config), DuneModel.layers(x + 5, 40, 5 * 24000L, 3, this.config));
		}
	}
}
