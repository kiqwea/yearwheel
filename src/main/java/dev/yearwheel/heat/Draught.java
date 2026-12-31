package dev.yearwheel.heat;

import java.util.Arrays;

/**
 * Where chimneys draw. Hot smoke in a shaft that is open at the top pulls up the air below it, so the shaft and a few
 * blocks under its mouth carry smoke upwards and let none out to the sides. A shaft with something on top does not draw.
 */
final class Draught {
	static final byte NONE = 0;
	static final byte UP = 1;
	/** On top of a shaft and under a lid: smoke is pushed out to the sides. The number of open sides is added to this. */
	static final byte OUT = 1;

	/** A shaft is at most this many blocks of air across: 1x1 or 2x2. */
	private static final int WIDEST = 4;
	/** How far up a shaft is followed, and how many blocks are searched for the open air at its end. */
	private static final int HIGHEST = 128;
	private static final int SEARCHED = 48;
	private static final int MARGIN = 6;
	private static final int WIDTH = 16 + 2 * MARGIN;
	private static final int HEIGHT = 40;

	/** The blocks of a world, in world coordinates. */
	interface Blocks {
		boolean air(int x, int y, int z);

		/** Air with nothing above but the sky. */
		boolean open(int x, int y, int z);
	}

	private final Blocks blocks;
	private final int[] cells = new int[3 * SEARCHED];
	/** Blocks around the section that have been looked at: every one is asked for several times. */
	private final byte[] known = new byte[WIDTH * WIDTH * HEIGHT];
	private int minX;
	private int minY;
	private int minZ;

	Draught(Blocks blocks) {
		this.blocks = blocks;
	}

	/** Fills in the draught of a section and of the cells around it, laid out as in {@link HeatKernel}. Says whether there is any. */
	boolean find(byte[] draught, int sectionX, int sectionY, int sectionZ, int reach) {
		Arrays.fill(draught, NONE);
		Arrays.fill(this.known, (byte) 0);
		this.minX = (sectionX << 4) - MARGIN;
		this.minY = (sectionY << 4) - 2;
		this.minZ = (sectionZ << 4) - MARGIN;
		boolean any = false;

		for (int z = -1; z <= 16; z++) {
			for (int x = -1; x <= 16; x++) {
				boolean border = x < 0 || x > 15 || z < 0 || z > 15;

				// Corners touch nothing.
				if ((x < 0 || x > 15) && (z < 0 || z > 15)) {
					continue;
				}

				any |= this.column(draught, x, z, sectionX << 4, sectionY << 4, sectionZ << 4, reach, border);
			}
		}

		return any;
	}

	private boolean column(byte[] draught, int cellX, int cellZ, int fromX, int fromY, int fromZ, int reach, boolean border) {
		int x = fromX + cellX;
		int z = fromZ + cellZ;
		boolean any = false;
		boolean inShaft = false;
		boolean draws = false;
		int left = 0;

		for (int y = 16 + reach; y >= -1; y--) {
			byte kind = NONE;

			if (!this.air(x, fromY + y, z)) {
				inShaft = false;
				left = 0;
			} else if (this.shaft(x, fromY + y, z)) {
				if (!inShaft) {
					draws = this.leadsOut(x, fromY + y, z);
					inShaft = true;
				}

				kind = !draws ? NONE : this.air(x, fromY + y + 1, z) ? UP : (byte) (OUT + this.sides(x, fromY + y, z));
				left = draws ? reach : 0;
			} else {
				inShaft = false;

				if (left > 0) {
					left--;
					kind = UP;
				} else if (!this.air(x, fromY + y + 1, z) && this.shaft(x, fromY + y - 1, z) && this.leadsOut(x, fromY + y - 1, z)) {
					kind = (byte) (OUT + this.sides(x, fromY + y, z));
				}
			}

			boolean inside = y >= 0 && y <= 15;

			if (kind != NONE && y <= 16 && (inside || !border)) {
				draught[HeatKernel.index(cellX, y, cellZ)] = kind;
				any = true;
			}
		}

		return any;
	}

	private boolean air(int x, int y, int z) {
		int atX = x - this.minX;
		int atY = y - this.minY;
		int atZ = z - this.minZ;

		if (atX < 0 || atX >= WIDTH || atY < 0 || atY >= HEIGHT || atZ < 0 || atZ >= WIDTH) {
			return this.blocks.air(x, y, z);
		}

		int at = (atY * WIDTH + atZ) * WIDTH + atX;

		if (this.known[at] == 0) {
			this.known[at] = (byte) (this.blocks.air(x, y, z) ? 1 : 2);
		}

		return this.known[at] == 1;
	}

	private int sides(int x, int y, int z) {
		return (this.air(x - 1, y, z) ? 1 : 0) + (this.air(x + 1, y, z) ? 1 : 0)
			+ (this.air(x, y, z - 1) ? 1 : 0) + (this.air(x, y, z + 1) ? 1 : 0);
	}

	/** Air with walls all around it, not more of it than a chimney has. */
	private boolean shaft(int x, int y, int z) {
		if (!this.air(x, y, z)) {
			return false;
		}

		int count = 1;
		this.cells[0] = x;
		this.cells[1] = z;

		for (int i = 0; i < count; i++) {
			for (int side = 0; side < 4; side++) {
				int toX = this.cells[2 * i] + (side == 0 ? -1 : side == 1 ? 1 : 0);
				int toZ = this.cells[2 * i + 1] + (side == 2 ? -1 : side == 3 ? 1 : 0);
				boolean known = false;

				for (int other = 0; other < count; other++) {
					known |= this.cells[2 * other] == toX && this.cells[2 * other + 1] == toZ;
				}

				if (known || !this.air(toX, y, toZ)) {
					continue;
				}

				if (count == WIDEST) {
					return false;
				}

				this.cells[2 * count] = toX;
				this.cells[2 * count + 1] = toZ;
				count++;
			}
		}

		return true;
	}

	/** Whether a shaft ends in the open, straight above, through holes under a lid or after a bend. */
	private boolean leadsOut(int x, int y, int z) {
		int top = y;

		while (!this.blocks.open(x, top, z)) {
			top++;

			if (top - y > HIGHEST) {
				return false;
			}

			if (!this.air(x, top, z)) {
				return this.open(x, top - 1, z);
			}

			if (!this.shaft(x, top, z)) {
				return this.open(x, top, z);
			}
		}

		return true;
	}

	/** Smoke looks for its way up or to the sides, never down. */
	private boolean open(int x, int y, int z) {
		int count = 1;
		this.cells[0] = x;
		this.cells[1] = y;
		this.cells[2] = z;

		for (int i = 0; i < count; i++) {
			int atX = this.cells[3 * i];
			int atY = this.cells[3 * i + 1];
			int atZ = this.cells[3 * i + 2];

			if (this.blocks.open(atX, atY, atZ)) {
				return true;
			}

			for (int side = 0; side < 5 && count < SEARCHED; side++) {
				int toX = atX + (side == 1 ? -1 : side == 2 ? 1 : 0);
				int toY = atY + (side == 0 ? 1 : 0);
				int toZ = atZ + (side == 3 ? -1 : side == 4 ? 1 : 0);
				boolean known = false;

				for (int other = 0; other < count; other++) {
					known |= this.cells[3 * other] == toX && this.cells[3 * other + 1] == toY && this.cells[3 * other + 2] == toZ;
				}

				if (!known && this.air(toX, toY, toZ)) {
					this.cells[3 * count] = toX;
					this.cells[3 * count + 1] = toY;
					this.cells[3 * count + 2] = toZ;
					count++;
				}
			}
		}

		return false;
	}
}
