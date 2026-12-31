package dev.yearwheel.heat;

/**
 * One step of heat on one section, on plain arrays. Values are degrees above the background, so a place without sources
 * is zero everywhere. A section carries a border of one cell copied from its neighbours: 18 cells a side, y first.
 *
 * <p>Every new value is a weighted mean of old ones, so no number of steps can make anything hotter than its source.
 */
public final class HeatKernel {
	public static final int SIDE = 18;
	public static final int SIZE = SIDE * SIDE * SIDE;
	public static final int X = 1;
	public static final int Z = SIDE;
	public static final int Y = SIDE * SIDE;
	public static final int[] NEIGHBOURS = {-Y, Y, -Z, Z, -X, X};

	/** Numbers of the config, prepared for the loop. The first index of {@code exchange} is shifted by {@link #SHIFT}. */
	public record Rates(float[] exchange, float[] loss, float airDown, float lift, float liftShare, float liftLimit, boolean[] fast) {
	}

	static final int SHIFT = 5;

	private HeatKernel() {
	}

	public static int index(int x, int y, int z) {
		return (y + 1) * Y + (z + 1) * Z + x + 1;
	}

	/**
	 * Warm air rises until the air above is warmer by a few degrees, so it is warm under a ceiling and cool at the floor.
	 * That lead shrinks to nothing at {@code liftLimit}: a high shaft must not become an oven. Cells trade in pairs, other
	 * pairs on every step, and pairs across a border come out the same in both sections.
	 *
	 * @param odd alternates from step to step
	 */
	public static void rise(float[] values, byte[] materials, Rates rates, boolean odd) {
		for (int y = odd ? -1 : 0; y < 16; y += 2) {
			for (int z = 0; z < 16; z++) {
				int i = index(0, y, z);

				for (int end = i + 16; i < end; i++) {
					float low = values[i];
					float high = values[i + Y];

					if (low == 0 && high == 0 || materials[i] > HeatMaterial.OPEN_AIR || materials[i + Y] > HeatMaterial.OPEN_AIR) {
						continue;
					}

					if (low > 0 && high < rates.liftLimit) {
						low += Math.min(rates.lift, low * rates.liftShare) * Math.min(1, 2 - 2 * high / rates.liftLimit);
					}

					if (low > high) {
						float moved = (low - high) * 0.5F;
						values[i] -= moved;
						values[i + Y] += moved;
					}
				}
			}
		}
	}

	/** @return the largest change of a cell */
	public static float step(float[] old, float[] next, byte[] materials, Rates rates) {
		float[] exchange = rates.exchange;
		float[] loss = rates.loss;
		float airDown = rates.airDown;
		float most = 0;

		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				int i = index(0, y, z);

				for (int end = i + 16; i < end; i++) {
					int material = materials[i];
					float t = old[i];

					// Sources keep the temperature they were given.
					if (material >= HeatMaterial.FIRST_SOURCE) {
						next[i] = t;
						continue;
					}

					int row = material << SHIFT;
					int below = materials[i - Y];
					int above = materials[i + Y];
					boolean air = material <= HeatMaterial.OPEN_AIR;
					float flow = exchange[row | materials[i - X]] * (old[i - X] - t)
						+ exchange[row | materials[i + X]] * (old[i + X] - t)
						+ exchange[row | materials[i - Z]] * (old[i - Z] - t)
						+ exchange[row | materials[i + Z]] * (old[i + Z] - t)
						+ (air && below <= HeatMaterial.OPEN_AIR ? airDown : exchange[row | below]) * (old[i - Y] - t)
						+ (air && above <= HeatMaterial.OPEN_AIR ? airDown : exchange[row | above]) * (old[i + Y] - t);

					// Copper passes on more than a mean allows when there is copper on all sides.
					if (rates.fast[material]) {
						flow /= Math.max(1, exchange[row | materials[i - X]] + exchange[row | materials[i + X]] + exchange[row | materials[i - Z]]
							+ exchange[row | materials[i + Z]] + exchange[row | below] + exchange[row | above]);
					}

					float value = (t + flow) * loss[material];
					next[i] = value;
					most = Math.max(most, Math.abs(value - t));
				}
			}
		}

		return most;
	}
}
