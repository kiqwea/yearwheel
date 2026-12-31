package dev.yearwheel.climate;

import dev.yearwheel.config.YearwheelConfig;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The climate of the Nether: every land has its own temperature, and lava warms the air in front of it. The heat model
 * does not run there, for with seas of lava it would have the whole dimension to compute. Heat of lava follows the air
 * for a few steps instead, so a wall keeps it off.
 */
public final class NetherClimate {
	/** Lands blend into each other over about this many blocks. */
	private static final int BLEND = 6;

	private NetherClimate() {
	}

	/** Without lava, the same on both sides. */
	public static double background(Level level, BlockPos pos, YearwheelConfig.Climate config) {
		double sum = 2 * of(level.getBiome(pos), config);

		for (Direction side : Direction.Plane.HORIZONTAL) {
			sum += of(level.getBiome(pos.relative(side, BLEND)), config);
		}

		return sum / 6;
	}

	private static double of(Holder<Biome> biome, YearwheelConfig.Climate config) {
		String id = biome.unwrapKey().map(key -> key.identifier().toString()).orElse("");
		return config.netherBiomes.getOrDefault(id, config.netherElsewhere);
	}

	/** Degrees lava adds to the air of a place, by the steps the air takes from there to the nearest lava. */
	public static double lava(Level level, BlockPos start, YearwheelConfig.Climate config) {
		int reach = reach(config);
		LongOpenHashSet seen = new LongOpenHashSet();
		LongArrayFIFOQueue now = new LongArrayFIFOQueue();
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		seen.add(start.asLong());
		now.enqueue(start.asLong());

		for (int way = 1; way <= reach && !now.isEmpty(); way++) {
			for (int left = now.size(); left > 0; left--) {
				long at = now.dequeueLong();

				for (Direction side : Direction.values()) {
					long next = BlockPos.offset(at, side);

					if (!seen.add(next) || !level.isLoaded(cursor.set(next))) {
						continue;
					}

					BlockState state = level.getBlockState(cursor);

					if (state.getFluidState().is(FluidTags.LAVA)) {
						return ClimateModel.interpolate(config.netherLava, way);
					}

					if (open(level, cursor, state)) {
						now.enqueue(next);
					}
				}
			}
		}

		return 0;
	}

	/** The same for every cell of a box at once, in the order x, then z, then y. */
	public static double[] lava(Level level, BlockPos corner, int width, int height, YearwheelConfig.Climate config) {
		int reach = reach(config);
		int side = width + 2 * reach;
		int tall = height + 2 * reach;
		byte[] steps = new byte[side * side * tall];
		boolean[] air = new boolean[steps.length];
		int[] queue = new int[steps.length];
		int end = 0;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

		for (int i = 0; i < steps.length; i++) {
			cursor.set(corner.getX() - reach + i % side, corner.getY() - reach + i / (side * side), corner.getZ() - reach + i / side % side);

			if (!level.isLoaded(cursor)) {
				continue;
			}

			BlockState state = level.getBlockState(cursor);
			air[i] = open(level, cursor, state);

			if (state.getFluidState().is(FluidTags.LAVA)) {
				steps[i] = 1;
				queue[end++] = i;
			}
		}

		// Counted from 1, so that 0 stays for what no lava reaches.
		for (int at = 0; at < end; at++) {
			int i = queue[at];

			if (steps[i] > reach) {
				break;
			}

			int x = i % side;
			int z = i / side % side;
			int y = i / (side * side);
			int[] next = {x > 0 ? i - 1 : -1, x + 1 < side ? i + 1 : -1, z > 0 ? i - side : -1, z + 1 < side ? i + side : -1,
				y > 0 ? i - side * side : -1, y + 1 < tall ? i + side * side : -1};

			for (int to : next) {
				if (to >= 0 && air[to] && steps[to] == 0) {
					steps[to] = (byte) (steps[i] + 1);
					queue[end++] = to;
				}
			}
		}

		double[] result = new double[width * width * height];

		for (int i = 0; i < result.length; i++) {
			int inside = i % width + reach + (i / width % width + reach) * side + (i / (width * width) + reach) * side * side;
			result[i] = steps[inside] < 2 ? 0 : ClimateModel.interpolate(config.netherLava, steps[inside] - 1);
		}

		return result;
	}

	private static int reach(YearwheelConfig.Climate config) {
		return (int) Math.ceil(config.netherLava.getLast()[0]);
	}

	private static boolean open(Level level, BlockPos pos, BlockState state) {
		return state.getFluidState().isEmpty() && !state.isCollisionShapeFullBlock(level, pos);
	}
}
