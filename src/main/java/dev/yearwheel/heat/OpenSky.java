package dev.yearwheel.heat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Where the open air begins. Seeing the sky is not enough: whoever looks up a chimney from the hearth is still at home. Air
 * in a shaft of up to 2x2 blocks and in the room below it is indoors, however high the shaft is.
 */
final class OpenSky {
	/** The same width as a chimney that draws, see {@link Draught}. */
	private static final int WIDEST = 4;
	private static final int REACH = WIDEST + 1;
	private static final int SIDE = 2 * REACH + 1;
	private static final int UNKNOWN = Integer.MAX_VALUE;
	/** Changes of a column matter this far to the sides. */
	static final int AROUND = WIDEST;

	private final ServerLevel level;
	private final int[] heights = new int[SIDE * SIDE];
	private final boolean[] taken = new boolean[SIDE * SIDE];
	private final int[] cells = new int[WIDEST + 1];

	OpenSky(ServerLevel level) {
		this.level = level;
	}

	/** The highest block of a column that is not in the open air yet, although nothing may be above it. */
	int below(LevelChunk chunk, int x, int z) {
		int top = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
		java.util.Arrays.fill(this.heights, UNKNOWN);
		java.util.Arrays.fill(this.taken, false);
		int middle = REACH * SIDE + REACH;
		this.heights[middle] = top;
		this.taken[middle] = true;
		this.cells[0] = middle;
		int wall = top;

		// Water that rises in the shaft: from which height on does it spread over more columns than a chimney has?
		for (int count = 1; count <= WIDEST; count++) {
			int lowest = UNKNOWN;
			int at = -1;

			for (int i = 0; i < count; i++) {
				for (int side = 0; side < 4; side++) {
					int next = this.cells[i] + (side == 0 ? -1 : side == 1 ? 1 : side == 2 ? -SIDE : SIDE);

					if (this.taken[next]) {
						continue;
					}

					if (this.heights[next] == UNKNOWN) {
						this.heights[next] = this.wall(x + next % SIDE - REACH, z + next / SIDE - REACH);
					}

					if (this.heights[next] < lowest) {
						lowest = this.heights[next];
						at = next;
					}
				}
			}

			this.taken[at] = true;
			this.cells[count] = at;
			wall = Math.max(wall, lowest);

			// Out in the open nearly every column ends here.
			if (count == WIDEST) {
				return wall;
			}
		}

		return wall;
	}

	/** Leaves are no walls: a gap in a forest is not a chimney. */
	private int wall(int x, int z) {
		LevelChunk chunk = this.level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		return chunk == null ? this.level.getMinY() - 1 : chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15);
	}
}
