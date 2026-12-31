package dev.yearwheel.heat;

import dev.yearwheel.config.YearwheelConfig;

/**
 * One step of smoke on one section, on plain arrays laid out as in {@link HeatKernel}. A value is the thickness of the
 * smoke in a cell from 0 to 1. Only air holds smoke. What rises or mixes is only moved: it is lost to the open sky and
 * very slowly to the room itself.
 */
public final class SmokeKernel {
	private SmokeKernel() {
	}

	/**
	 * Smoke goes up until the cell above is full, so a room fills from the ceiling down. Pairs of cells trade, other
	 * pairs on every step, so that both sides of a border come to the same result.
	 */
	public static void rise(float[] values, byte[] materials, YearwheelConfig.Smoke smoke, boolean odd) {
		float share = (float) smoke.rise;

		for (int y = odd ? -1 : 0; y < 16; y += 2) {
			for (int z = 0; z < 16; z++) {
				int i = HeatKernel.index(0, y, z);

				for (int end = i + 16; i < end; i++) {
					float low = values[i];

					if (low <= 0 || materials[i] > HeatMaterial.OPEN_AIR || materials[i + HeatKernel.Y] > HeatMaterial.OPEN_AIR) {
						continue;
					}

					float moved = Math.min(low, 1 - values[i + HeatKernel.Y]) * share;

					if (moved > 0) {
						values[i] -= moved;
						values[i + HeatKernel.Y] += moved;
					}
				}
			}
		}
	}

	/**
	 * Wind takes smoke from cells under the open sky to the next one down the wind, also in through an open door. Rooms
	 * and chimneys have no wind of their own.
	 *
	 * @param x with {@code z} the share that is moved along each axis, from -1 to 1
	 */
	public static void blow(float[] values, byte[] materials, double x, double z) {
		blow(values, materials, (float) Math.abs(x), x < 0 ? -HeatKernel.X : HeatKernel.X, x < 0);
		blow(values, materials, (float) Math.abs(z), z < 0 ? -HeatKernel.Z : HeatKernel.Z, z < 0);
	}

	/** Goes against the wind, so that every cell gets what its neighbour had before. */
	private static void blow(float[] values, byte[] materials, float share, int down, boolean forward) {
		if (share <= 0) {
			return;
		}

		for (int y = 0; y < 16; y++) {
			for (int n = 0; n < 256; n++) {
				int column = forward ? n : 255 - n;
				int i = HeatKernel.index(column & 15, y, column >> 4);

				if (materials[i] > HeatMaterial.OPEN_AIR) {
					continue;
				}

				float value = values[i];

				if (materials[i] == HeatMaterial.OPEN_AIR && materials[i + down] <= HeatMaterial.OPEN_AIR) {
					value -= share * values[i];
				}

				if (materials[i - down] == HeatMaterial.OPEN_AIR) {
					value += share * values[i - down];
				}

				values[i] = Math.min(1, value);
			}
		}
	}

	/** @return the largest change of a cell */
	public static float step(float[] old, float[] next, byte[] materials, YearwheelConfig.Smoke smoke) {
		float mixing = (float) smoke.mixing;
		float down = (float) smoke.down;
		float indoors = (float) (1 - smoke.loss);
		float outdoors = (float) (1 - smoke.openLoss);
		float most = 0;

		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				int i = HeatKernel.index(0, y, z);

				for (int end = i + 16; i < end; i++) {
					byte material = materials[i];
					float t = old[i];
					float value = 0;

					if (material <= HeatMaterial.OPEN_AIR) {
						value = t + flow(old, materials, i, i - HeatKernel.X, mixing) + flow(old, materials, i, i + HeatKernel.X, mixing)
							+ flow(old, materials, i, i - HeatKernel.Z, mixing) + flow(old, materials, i, i + HeatKernel.Z, mixing)
							+ flow(old, materials, i, i - HeatKernel.Y, down) + flow(old, materials, i, i + HeatKernel.Y, down);
						// Inside a chimney the sky is straight above, and still nothing blows the smoke away.
						value *= material == HeatMaterial.OPEN_AIR && !flue(materials, i) ? outdoors : indoors;
						value = value < 0.002F ? 0 : Math.min(1, value);
					}

					next[i] = value;
					most = Math.max(most, Math.abs(value - t));
				}
			}
		}

		return most;
	}

	private static float flow(float[] old, byte[] materials, int from, int other, float rate) {
		return materials[other] <= HeatMaterial.OPEN_AIR ? rate * (old[other] - old[from]) : 0;
	}

	/** A cell with a wall on all four sides. */
	static boolean flue(byte[] materials, int cell) {
		return materials[cell - HeatKernel.X] > HeatMaterial.OPEN_AIR && materials[cell + HeatKernel.X] > HeatMaterial.OPEN_AIR
			&& materials[cell - HeatKernel.Z] > HeatMaterial.OPEN_AIR && materials[cell + HeatKernel.Z] > HeatMaterial.OPEN_AIR;
	}
}
