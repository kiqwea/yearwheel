package dev.yearwheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.HeatKernel;
import dev.yearwheel.heat.HeatMaterial;
import dev.yearwheel.heat.SmokeKernel;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class SmokeKernelTest {
	@Test
	void windMovesSmokeAndLosesNone() {
		for (double[] wind : new double[][]{{0.6, 0}, {-0.6, 0}, {0, 0.6}, {0, -0.6}, {0.4, -0.4}}) {
			float[] smoke = new float[HeatKernel.SIZE];
			byte[] air = new byte[HeatKernel.SIZE];
			Arrays.fill(air, HeatMaterial.OPEN_AIR);
			smoke[HeatKernel.index(8, 5, 8)] = 1;

			for (int step = 0; step < 5; step++) {
				SmokeKernel.blow(smoke, air, wind[0], wind[1]);
			}

			double sum = 0;
			double x = 0;
			double z = 0;

			for (int i = 0; i < 256; i++) {
				float value = smoke[HeatKernel.index(i & 15, 5, i >> 4)];
				sum += value;
				x += value * (i & 15);
				z += value * (i >> 4);
			}

			assertEquals(1, sum, 1e-4);
			assertEquals(8 + 5 * wind[0], x, 1e-3);
			assertEquals(8 + 5 * wind[1], z, 1e-3);
		}
	}

	@Test
	void roomsHaveNoWind() {
		float[] smoke = new float[HeatKernel.SIZE];
		byte[] air = new byte[HeatKernel.SIZE];
		Arrays.fill(air, HeatMaterial.AIR);
		smoke[HeatKernel.index(8, 5, 8)] = 1;
		SmokeKernel.blow(smoke, air, 0.6, 0.6);
		assertEquals(1, smoke[HeatKernel.index(8, 5, 8)]);

		// From outside it gets in at an open door, against a wall it stays.
		air[HeatKernel.index(8, 5, 8)] = HeatMaterial.OPEN_AIR;
		SmokeKernel.blow(smoke, air, 0.6, 0);
		assertEquals(0.6, smoke[HeatKernel.index(9, 5, 8)], 1e-6);
		air[HeatKernel.index(9, 5, 8)] = HeatMaterial.STONE;
		float before = smoke[HeatKernel.index(8, 5, 8)];
		SmokeKernel.blow(smoke, air, 0.6, 0);
		assertEquals(before, smoke[HeatKernel.index(8, 5, 8)]);
		assertTrue(new YearwheelConfig().wind.smoke <= 1);
	}
}
