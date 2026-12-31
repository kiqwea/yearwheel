package dev.yearwheel.nature;

import dev.yearwheel.config.YearwheelConfig;
import dev.yearwheel.heat.Temperatures;
import dev.yearwheel.weather.Precipitation;
import dev.yearwheel.weather.WindModel.Wind;
import dev.yearwheel.weather.Winds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * What a storm does to the land, for snow and sand alike: it heaps them up before anything that stands in its way, be
 * it a wall, a rock, a fence or a step in the ground. Chunks near players get their share on the regular visit.
 */
public final class StormDrifts {
	/** How far from an obstacle the heap in front of it begins to rise. */
	static final int REACH = 6;
	/** Layers of an obstacle that count: nothing is heaped up higher than two blocks and a bit. */
	private static final int HIGHEST = 24;
	/** A wind that blows along a wall rather than at it piles nothing up there. */
	private static final double SLANTING = 0.35;
	/** Columns of a chunk that may change at one visit. Every change has to be lit, saved and sent. */
	private static final int CHANGES = 64;

	private StormDrifts() {
	}

	/** A visit of a chunk near a player. All chunks around it have to be loaded. */
	public static void visit(ServerLevel level, LevelChunk chunk, double minutes, YearwheelConfig config) {
		if (level.getGameRules().get(GameRules.RANDOM_TICK_SPEED) <= 0) {
			return;
		}

		if (level.getThunderLevel(1) < 0.5 || !config.wind.enabled) {
			SandDrifts.settle(level, chunk, minutes * config.sand.heapFade, config);
			return;
		}

		RandomSource random = level.getRandom();
		double severity = Winds.severity(level);
		boolean snows = SeasonSnow.piles(level);
		int from = random.nextInt(256);
		int changes = 0;

		for (int i = 0; i < 256 && changes < CHANGES; i++) {
			int column = from + i & 255;
			int x = column & 15;
			int z = column >> 4;
			BlockPos pos = new BlockPos(chunk.getPos().getMinBlockX() + x, chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1, chunk.getPos().getMinBlockZ() + z);
			Wind wind = Winds.at(level, pos);

			if (Winds.sandstorm(level, pos) > 0) {
				int layers = config.sand.enabled ? round(random, minutes * config.sand.heapSpeed * (1 + severity)) : 0;
				changes += layers > 0 && SandDrifts.blow(level, pos, wind, severity, layers, config) ? 1 : 0;
			} else if (snows) {
				int layers = round(random, minutes * config.snow.bankSpeed * (1 + severity));
				changes += layers > 0 && snow(level, pos, wind, severity, layers, config) ? 1 : 0;
			}
		}
	}

	static int round(RandomSource random, double layers) {
		return (int) (layers + random.nextDouble());
	}

	/** Snow driven along the ground, on top of what falls from the sky. */
	private static boolean snow(ServerLevel level, BlockPos pos, Wind wind, double severity, int layers, YearwheelConfig config) {
		int present = SeasonSnow.depth(level, pos);

		// The cheap look first: most columns have nothing in front of them.
		if (SeasonSnow.bank(level, pos, wind, severity, config) <= Math.max(present, config.snow.maxGroundLayers)
			|| Precipitation.at(level, pos) != Biome.Precipitation.SNOW || Temperatures.underSnow(level, pos) > 0) {
			return false;
		}

		int most = SeasonSnow.storm(level, pos, wind, severity, config).most();

		if (most <= present) {
			return false;
		}

		SeasonSnow.set(level, pos, Math.min(most, present + layers));
		return true;
	}

	/**
	 * Layers a wind heaps up in a column of open ground.
	 *
	 * @param most  layers right in front of a high wall
	 * @param over  layers a heap may get higher than what it leans on
	 * @param slope layers it is lower with every block away from it
	 */
	static int bank(ServerLevel level, BlockPos pos, Wind wind, int most, int over, int slope) {
		return Math.max(bank(level, pos, wind.x(), 0, most, over, slope), bank(level, pos, 0, wind.z(), most, over, slope));
	}

	/** For the part of the wind along one axis. */
	private static int bank(ServerLevel level, BlockPos pos, double x, double z, int most, int over, int slope) {
		double part = Math.abs(x + z);

		if (part < SLANTING) {
			return 0;
		}

		int stepX = (int) Math.signum(x);
		int stepZ = (int) Math.signum(z);

		for (int way = 1; way <= REACH; way++) {
			int atX = pos.getX() + stepX * way;
			int atZ = pos.getZ() + stepZ * way;
			int rise = rise(level, atX, pos.getY(), atZ);

			if (rise > 0) {
				double ends = ends(beside(level, atX, pos.getY(), atZ, stepZ, stepX), beside(level, atX, pos.getY(), atZ, -stepZ, -stepX));
				return SnowDrifts.heap(rise, over, most, Math.min(1, part * 1.4) * ends, way, slope);
			}
		}

		return 0;
	}

	/** The wind slips around the ends of a wall, so a heap falls off towards them, and a post gets half of one. */
	private static double ends(int one, int other) {
		return one + other == 0 ? 0.5 : 0.6 + 0.2 * Math.min(one, other);
	}

	/** Blocks an obstacle goes on for to one side, no more than two. */
	private static int beside(ServerLevel level, int x, int y, int z, int stepX, int stepZ) {
		return rise(level, x + stepX, y, z + stepZ) == 0 ? 0 : rise(level, x + 2 * stepX, y, z + 2 * stepZ) == 0 ? 1 : 2;
	}

	/** Layers by which a column stands in the way of a wind at this height. Leaves, snow, blown sand and doors do not. */
	static int rise(ServerLevel level, int x, int y, int z) {
		if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) <= y) {
			return 0;
		}

		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos(x, y, z);
		int layers = 0;

		while (layers < HIGHEST) {
			BlockState state = level.getBlockState(cursor);

			if (state.isAir() || state.is(Blocks.SNOW) || state.getBlock() instanceof SandLayerBlock || state.is(BlockTags.LEAVES) || state.is(BlockTags.DOORS)) {
				break;
			}

			VoxelShape shape = state.getCollisionShape(level, cursor);

			if (shape.isEmpty()) {
				break;
			}

			int part = (int) Math.min(8, shape.max(Direction.Axis.Y) * 8);
			layers += part;

			if (part < 8) {
				break;
			}

			cursor.move(0, 1, 0);
		}

		return layers;
	}

	/** Whether anything at least so high stands within reach, on whatever side. */
	static boolean near(ServerLevel level, BlockPos pos, int layers) {
		for (Direction side : Direction.Plane.HORIZONTAL) {
			for (int way = 1; way <= REACH; way++) {
				if (rise(level, pos.getX() + side.getStepX() * way, pos.getY(), pos.getZ() + side.getStepZ() * way) >= layers) {
					return true;
				}
			}
		}

		return false;
	}
}
