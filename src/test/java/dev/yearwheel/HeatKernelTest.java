package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.HeatKernel;
import dev.yearwheel.heat.HeatMaterial;
import dev.yearwheel.heat.HeatRates;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

class HeatKernelTest {
	private final YearwheelConfig.Heat config = new YearwheelConfig().heat;
	private final HeatKernel.Rates rates = HeatRates.of(this.config);

	@Test
	void nothingGetsHotterThanItsSource() {
		Random random = new Random(1);
		byte[] materials = new byte[HeatKernel.SIZE];
		float[] now = new float[HeatKernel.SIZE];
		float[] next = new float[HeatKernel.SIZE];

		for (int i = 0; i < materials.length; i++) {
			materials[i] = (byte) random.nextInt(HeatMaterial.FIRST_SOURCE);

			if (random.nextInt(50) == 0) {
				materials[i] = HeatMaterial.LAVA;
				now[i] = 1000;
			}
		}

		for (int step = 0; step < 2000; step++) {
			HeatKernel.rise(now, materials, this.rates, (step & 1) == 1);
			HeatKernel.step(now, next, materials, this.rates);
			float[] swap = now;
			now = next;
			next = swap;
		}

		for (float value : now) {
			assertTrue(value > -0.001 && value <= 1000, "out of range: " + value);
		}
	}

	@Test
	void aBlockOfCopperIsStable() {
		byte[] materials = new byte[HeatKernel.SIZE];
		Arrays.fill(materials, HeatMaterial.COPPER);
		float[] now = new float[HeatKernel.SIZE];
		float[] next = new float[HeatKernel.SIZE];
		now[HeatKernel.index(8, 8, 8)] = 500;

		for (int step = 0; step < 500; step++) {
			HeatKernel.step(now, next, materials, this.rates);
			float[] swap = now;
			now = next;
			next = swap;
		}

		for (float value : now) {
			assertTrue(value > -0.001 && value < 500, "out of range: " + value);
		}
	}

	@Test
	void airTurnsWarmAtTheTopFirst() {
		byte[] materials = new byte[HeatKernel.SIZE];
		float[] values = new float[HeatKernel.SIZE];

		for (int y = 0; y < 4; y++) {
			values[HeatKernel.index(5, y, 5)] = 20;
		}

		for (int step = 0; step < 2000; step++) {
			HeatKernel.rise(values, materials, this.rates, (step & 1) == 1);
		}

		float sum = 0;

		for (int y = -1; y <= 16; y++) {
			float value = values[HeatKernel.index(5, y, 5)];
			sum += value;
			assertTrue(y == 16 || values[HeatKernel.index(5, y + 1, 5)] >= value - 0.01, "colder above " + y);
		}

		assertEquals(80, sum, 0.01, "heat got lost on the way up");
	}
}
