package dev.yearwheel.heat;

import dev.yearwheel.config.YearwheelConfig;

/**
 * One step of smoke on one section, on plain arrays laid out as in {@link HeatKernel}. A value is the thickness of the
 * smoke in a cell from 0 to 1. Only air holds smoke. What rises or mixes is only moved: it is lost to the open sky and
 * very slowly to the room itself.
 */
public final class SmokeKernel {
	/** Hot smoke on its way up a chimney and out of it is packed tighter than the smoke of a room, which is full at 1. */
	static final float DRAWN_FULL = 1.5F;
	/** In the border: the section over there has no smoke and takes no part yet. Nothing goes there or comes from there. */
	static final float ABSENT = -1;
	/** From this thickness on smoke gets out of a draught into the room. */
	private static final float TOO_MUCH = 1.25F;

	private SmokeKernel() {
	}

	/**
	 * Smoke goes up until the cell above is full, so a room fills from the ceiling down. Pairs of cells trade, other
	 * pairs on every step, so that both sides of a border come to the same result.
	 */
	public static void rise(float[] values, byte[] materials, byte[] draught, YearwheelConfig.Smoke smoke, boolean odd) {
		float usual = (float) smoke.rise;
		float drawn = (float) Math.max(smoke.rise, smoke.draught);

		for (int y = odd ? -1 : 0; y < 16; y += 2) {
			for (int z = 0; z < 16; z++) {
				int i = HeatKernel.index(0, y, z);

				for (int end = i + 16; i < end; i++) {
					float low = values[i];

					if (low <= 0 || materials[i] > HeatMaterial.OPEN_AIR || materials[i + HeatKernel.Y] > HeatMaterial.OPEN_AIR
						|| values[i + HeatKernel.Y] < 0) {
						continue;
					}

					float moved = Math.min(low, full(draught[i + HeatKernel.Y], materials[i + HeatKernel.Y]) - values[i + HeatKernel.Y]) * (draught[i] == Draught.UP ? drawn : usual);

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
	 * and chimneys have no wind of their own, and none gets down a chimney into the room below.
	 *
	 * @param x with {@code z} the share that is moved along each axis, from -1 to 1
	 */
	public static void blow(float[] values, byte[] materials, byte[] draught, double x, double z) {
		blow(values, materials, draught, (float) Math.abs(x), x < 0 ? -HeatKernel.X : HeatKernel.X, x < 0);
		blow(values, materials, draught, (float) Math.abs(z), z < 0 ? -HeatKernel.Z : HeatKernel.Z, z < 0);
	}

	/** Goes against the wind, so that every cell gets what its neighbour had before. */
	private static void blow(float[] values, byte[] materials, byte[] draught, float share, int down, boolean forward) {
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

				if (materials[i] == HeatMaterial.OPEN_AIR && draught[i] == Draught.NONE && materials[i + down] <= HeatMaterial.OPEN_AIR && values[i + down] >= 0) {
					value -= share * values[i];
				}

				if (materials[i - down] == HeatMaterial.OPEN_AIR && draught[i - down] == Draught.NONE && values[i - down] >= 0) {
					value += share * values[i - down];
				}

				values[i] = Math.min(full(draught[i], materials[i]), value);
			}
		}
	}

	/** @return the largest change of a cell */
	public static float step(float[] old, float[] next, byte[] materials, byte[] draught, YearwheelConfig.Smoke smoke) {
		float mixing = (float) smoke.mixing;
		float down = (float) smoke.down;
		float push = (float) smoke.draught;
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
						value = t + aside(old, materials, draught, i, i - HeatKernel.X, mixing, push) + aside(old, materials, draught, i, i + HeatKernel.X, mixing, push)
							+ aside(old, materials, draught, i, i - HeatKernel.Z, mixing, push) + aside(old, materials, draught, i, i + HeatKernel.Z, mixing, push)
							+ upright(old, materials, draught, i, i - HeatKernel.Y, down) + upright(old, materials, draught, i, i + HeatKernel.Y, down);
						// Inside a chimney the sky is straight above, and still nothing blows the smoke away.
						value *= material == HeatMaterial.OPEN_AIR && draught[i] == Draught.NONE && !flue(materials, i) ? outdoors : indoors;
						value = value < 0.002F ? 0 : Math.min(full(draught[i], materials[i]), value);
					}

					next[i] = value;
					most = Math.max(most, Math.abs(value - t));
				}
			}
		}

		return most;
	}

	static float full(byte draught, byte material) {
		return draught == Draught.UP || draught >= Draught.ASIDE || material == HeatMaterial.OPEN_AIR ? DRAWN_FULL : 1;
	}

	/** What a cell gets from the one above or below. A draught lets nothing sink. */
	private static float upright(float[] old, byte[] materials, byte[] draught, int cell, int other, float rate) {
		return materials[other] <= HeatMaterial.OPEN_AIR && old[other] >= 0 && draught[cell] == Draught.NONE && draught[other] == Draught.NONE ? rate * (old[other] - old[cell]) : 0;
	}

	/** What a cell gets from one beside it, negative for what it gives. Seen from the other cell it is the same with the other sign. */
	private static float aside(float[] old, byte[] materials, byte[] draught, int cell, int other, float mixing, float push) {
		if (materials[other] > HeatMaterial.OPEN_AIR || old[other] < 0) {
			return 0;
		}

		byte here = draught[cell];
		byte there = draught[other];
		float gap = old[other] - old[cell];

		// In a pipe that goes aside smoke moves on to the next cell and never back.
		if (here >= Draught.ASIDE || there >= Draught.ASIDE) {
			boolean out = here >= Draught.ASIDE && cell + Draught.STEPS[here - Draught.ASIDE] == other;
			boolean in = there >= Draught.ASIDE && other + Draught.STEPS[there - Draught.ASIDE] == cell;

			if (out || in) {
				return (in ? push * Math.max(0, Math.min(old[other], full(here, materials[cell]) - old[cell])) : 0)
					- (out ? push * Math.max(0, Math.min(old[cell], full(there, materials[other]) - old[other])) : 0);
			}

			return 0;
		}

		if (here == there || here > Draught.UP && there > Draught.UP) {
			return mixing * gap;
		}

		if (there > Draught.UP) {
			return push / (there - Draught.OUT) * Math.min(old[other], full(here, materials[cell]) - old[cell]);
		}

		if (here > Draught.UP) {
			return -push / (here - Draught.OUT) * Math.min(old[cell], full(there, materials[other]) - old[other]);
		}

		// Air streams into a draught and none comes out, unless there is more smoke than it can take away.
		float drawn = here == Draught.UP ? old[cell] : old[other];
		float still = here == Draught.UP ? old[other] : old[cell];
		float in = still * Math.max(0, 1 - drawn / DRAWN_FULL) - Math.max(0, drawn - TOO_MUCH);
		return mixing * (here == Draught.UP ? in : -in);
	}

	/** A cell with a wall on all four sides. */
	static boolean flue(byte[] materials, int cell) {
		return materials[cell - HeatKernel.X] > HeatMaterial.OPEN_AIR && materials[cell + HeatKernel.X] > HeatMaterial.OPEN_AIR
			&& materials[cell - HeatKernel.Z] > HeatMaterial.OPEN_AIR && materials[cell + HeatKernel.Z] > HeatMaterial.OPEN_AIR;
	}
}
